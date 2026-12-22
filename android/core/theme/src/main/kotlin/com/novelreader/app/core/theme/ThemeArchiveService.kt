package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Optional metadata persisted at `bundle.json` inside unified `.qtheme` archives.
 */
@Serializable
data class ThemeArchiveBundleMetadata(
    val formatVersion: Int = 2,
    val builtInSplashID: String? = null,
    val builtInLoaderID: String? = null,
    val builtInAmbientID: String? = null
)

data class ThemeArchiveExportBundle(
    val splashPackageData: ByteArray? = null,
    val builtInSplashID: String? = null,
    val loaderPackageData: ByteArray? = null,
    val builtInLoaderID: String? = null,
    val ambientAudioFile: File? = null,
    val ambientAudioName: String? = null,
    val builtInAmbientID: String? = null,
    val fontFiles: List<File> = emptyList()
) {
    val isEmpty: Boolean
        get() = splashPackageData == null &&
            builtInSplashID == null &&
            loaderPackageData == null &&
            builtInLoaderID == null &&
            ambientAudioFile == null &&
            builtInAmbientID == null &&
            fontFiles.isEmpty()
}

data class ThemeArchiveImportResult(
    val pack: ThemePack,
    val bundleMetadata: ThemeArchiveBundleMetadata? = null,
    val importedFontNames: List<String> = emptyList(),
    val importedFonts: List<ImportedFont> = emptyList(),
    val importedAssetCount: Int = 0
)

class ThemeArchiveSecurityException(message: String) : SecurityException(message)

/**
 * Exports and imports self-contained `.qtheme` ZIP theme packages (`theme.json` + `assets/` +
 * optional `splash/`, `loader/`, `ambient/`, `fonts/`, `bundle.json`) and standalone `.json` manifests.
 *
 * Security boundaries match iOS `ThemeArchiveService.swift` 1:1:
 * - Strict zip-slip path traversal prevention (rejects leading `/`, `\`, `..`, symlink escape, canonical path check)
 * - Entry count cap (`128`), decompressed total byte cap (`80 MB`), and compression ratio bomb guard (`120x` above 256 KB)
 * - Legacy `widgets/` directories inside `.qtheme` archives are intentionally ignored
 */
object ThemeArchiveService {
    const val MAX_ARCHIVE_ENTRIES = 128
    const val MAX_UNCOMPRESSED_BYTES = 80L * 1024L * 1024L
    const val MAX_JSON_BYTES = 16L * 1024L * 1024L
    const val MAX_COMPRESSION_RATIO = 120L
    const val RATIO_CHECK_THRESHOLD_BYTES = 256L * 1024L
    const val MAX_BUNDLED_FONTS = 8
    const val MAX_SINGLE_FONT_BYTES = 25L * 1024L * 1024L

    private val allowedFontExtensions = setOf("ttf", "otf", "ttc")

    /**
     * Exports [pack] and all referenced assets from [assetStore] into a `.qtheme` ZIP archive.
     */
    fun exportArchive(
        pack: ThemePack,
        assetStore: ThemeAssetStore,
        outputFile: File,
        bundle: ThemeArchiveExportBundle = ThemeArchiveExportBundle()
    ): File {
        outputFile.parentFile?.mkdirs()
        val copiedAssets = LinkedHashMap<String, File>()

        val exportPack = pack.remappingAssetFilenames { filename, _ ->
            val src = assetStore.fileFor(filename) ?: return@remappingAssetFilenames null
            val safeName = File(filename).name
            copiedAssets.putIfAbsent(safeName, src)
            safeName
        }.copy(isBuiltIn = false)

        val manifestJson = ThemePack.toJson(exportPack)

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            writeZipEntry(zos, "theme.json", manifestJson.toByteArray(StandardCharsets.UTF_8))

            for ((safeName, srcFile) in copiedAssets) {
                writeZipEntry(zos, "assets/$safeName", srcFile.readBytes())
            }

            bundle.splashPackageData?.takeIf { it.isNotEmpty() }?.let { data ->
                writeZipEntry(zos, "splash/splash.guanyesplash", data)
            }
            bundle.loaderPackageData?.takeIf { it.isNotEmpty() }?.let { data ->
                writeZipEntry(zos, "loader/loader.guanyeloader", data)
            }

            if (bundle.fontFiles.isNotEmpty()) {
                val usedNames = mutableSetOf<String>()
                bundle.fontFiles.take(MAX_BUNDLED_FONTS).forEachIndexed { idx, fontFile ->
                    val ext = fontFile.extension.lowercase()
                    if (ext in allowedFontExtensions && fontFile.isFile) {
                        var candidate = sanitizeArchiveFilename(fontFile.name, "font-${idx + 1}.$ext")
                        if (!usedNames.add(candidate.lowercase())) {
                            candidate = "${idx + 1}_$candidate"
                            usedNames.add(candidate.lowercase())
                        }
                        writeZipEntry(zos, "fonts/$candidate", fontFile.readBytes())
                    }
                }
            }

            bundle.ambientAudioFile?.takeIf { it.isFile }?.let { audio ->
                val ext = audio.extension.lowercase()
                if (ext.isNotEmpty()) {
                    val baseName = sanitizeArchiveFilename(
                        bundle.ambientAudioName ?: audio.nameWithoutExtension,
                        "ambient"
                    )
                    val fileName = if (baseName.lowercase().endsWith(".$ext")) baseName else "$baseName.$ext"
                    writeZipEntry(zos, "ambient/$fileName", audio.readBytes())
                }
            }

            if (!bundle.isEmpty) {
                val meta = ThemeArchiveBundleMetadata(
                    formatVersion = 2,
                    builtInSplashID = if (bundle.splashPackageData == null) bundle.builtInSplashID else null,
                    builtInLoaderID = if (bundle.loaderPackageData == null) bundle.builtInLoaderID else null,
                    builtInAmbientID = if (bundle.ambientAudioFile == null) bundle.builtInAmbientID else null
                )
                val metaBytes = ThemePackJson.encodeToString(ThemeArchiveBundleMetadata.serializer(), meta)
                    .toByteArray(StandardCharsets.UTF_8)
                writeZipEntry(zos, "bundle.json", metaBytes)
            }
        }
        return outputFile
    }

    /**
     * Imports either a `.qtheme` ZIP archive (`theme.json` + `assets/`) or a standalone `.json` manifest.
     */
    fun importArchive(
        archiveFile: File,
        assetStore: ThemeAssetStore,
        fontRegistry: CustomFontRegistry? = null
    ): ThemeArchiveImportResult {
        require(archiveFile.isFile) { "主题包文件不存在: ${archiveFile.name}" }
        val header = ByteArray(4)
        val headerLen = FileInputStream(archiveFile).use { it.read(header) }
        val isZip = headerLen >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()

        if (!isZip) {
            if (archiveFile.length() > MAX_JSON_BYTES) {
                throw IllegalArgumentException("主题 JSON 体积超出 16 MB 限制")
            }
            val rawJson = archiveFile.readText(StandardCharsets.UTF_8)
            val decoded = ThemePack.fromJson(rawJson)
            val sanitized = sanitizeImportedPack(decoded) { _, _ -> null }
            return ThemeArchiveImportResult(pack = sanitized)
        }

        val tempDir = Files.createTempDirectory("qtheme_import_").toFile()
        try {
            safelyExtractArchive(archiveFile, tempDir)

            val manifestFile = findThemeManifest(tempDir)
                ?: throw IllegalArgumentException("主题包缺少 theme.json 清单文件")
            val bundleRoot = manifestFile.parentFile ?: tempDir
            val assetsDir = File(bundleRoot, "assets")

            val decoded = ThemePack.fromJson(manifestFile.readText(StandardCharsets.UTF_8))

            val importedFilenameMap = mutableMapOf<String, String>()
            var importedAssetCount = 0

            fun importAsset(ref: String, isIcon: Boolean): String? {
                val cleanName = File(ref).name
                if (cleanName.isEmpty() || cleanName == "." || cleanName == "..") return null
                val cacheKey = (if (isIcon) "i:" else "w:") + cleanName
                importedFilenameMap[cacheKey]?.let { return it }

                val candidate = File(assetsDir, cleanName)
                if (!isSafeRegularFile(candidate, tempDir)) return null
                val bytes = runCatching { candidate.readBytes() }.getOrNull() ?: return null
                val ext = candidate.extension.lowercase().ifEmpty { null }
                val saved = runCatching {
                    if (isIcon) assetStore.saveIconImage(bytes, ext)
                    else assetStore.saveImage(bytes, ext)
                }.getOrNull() ?: return null
                importedFilenameMap[cacheKey] = saved
                importedAssetCount++
                return saved
            }

            var pack = sanitizeImportedPack(decoded) { filename, slot ->
                importAsset(filename, slot.isIcon)
            }

            val metaFile = File(bundleRoot, "bundle.json")
            val bundleMeta = if (isSafeRegularFile(metaFile, tempDir)) {
                runCatching {
                    ThemePackJson.decodeFromString(ThemeArchiveBundleMetadata.serializer(), metaFile.readText(StandardCharsets.UTF_8))
                }.getOrNull()
            } else null

            val importedFontNames = mutableListOf<String>()
            val importedFonts = mutableListOf<ImportedFont>()
            if (fontRegistry != null) {
                val fontsDir = File(bundleRoot, "fonts")
                val fontFiles = safeFilesIn(fontsDir, tempDir, allowedFontExtensions, MAX_BUNDLED_FONTS)
                var firstImportedPS: String? = null
                for (fontFile in fontFiles) {
                    if (fontFile.length() > MAX_SINGLE_FONT_BYTES) continue
                    runCatching { fontRegistry.importFont(fontFile) }.getOrNull()?.let { imported ->
                        importedFontNames.add(imported.displayName)
                        importedFonts.add(imported)
                        if (firstImportedPS == null) firstImportedPS = imported.postScriptName
                    }
                }
                if (firstImportedPS != null) {
                    val preset = pack.typographyPreset
                    if (preset != null && preset.customFontPostScriptName.isNullOrEmpty()) {
                        pack = pack.copy(typographyPreset = preset.copy(customFontPostScriptName = firstImportedPS))
                    }
                }
            }

            // Legacy `widgets/` directories inside `.qtheme` archives are intentionally ignored
            // to match iOS `ThemeArchiveService.swift` L419-421.

            return ThemeArchiveImportResult(
                pack = pack,
                bundleMetadata = bundleMeta,
                importedFontNames = importedFontNames,
                importedFonts = importedFonts,
                importedAssetCount = importedAssetCount
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /**
     * Stream-extracts a ZIP archive to [destination] while enforcing:
     * - Zip-slip / path traversal checks (no leading `/`, no `\`, no `..`, canonical path containment)
     * - Entry count cap (`MAX_ARCHIVE_ENTRIES`)
     * - Decompressed byte cap (`MAX_UNCOMPRESSED_BYTES`)
     * - Compression ratio bomb check (`MAX_COMPRESSION_RATIO` when entry exceeds 256 KB)
     */
    fun safelyExtractArchive(zipFile: File, destination: File) {
        if (!destination.exists()) destination.mkdirs()
        val destCanonical = destination.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        val destCanonicalExact = destination.canonicalFile.path

        var entryCount = 0
        var totalWritten = 0L
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    throw ThemeArchiveSecurityException("主题包内文件数量超出安全上限 ($MAX_ARCHIVE_ENTRIES)")
                }

                val entryName = entry.name
                if (entryName.startsWith("/") || entryName.contains('\\') || hasParentTraversal(entryName)) {
                    throw ThemeArchiveSecurityException("主题包包含不安全的路径结构: $entryName")
                }

                if (entry.size > MAX_UNCOMPRESSED_BYTES) {
                    throw ThemeArchiveSecurityException("主题包解压体积超出 80 MB 限制")
                }

                val targetFile = File(destination, entryName)
                val resolvedTarget = targetFile.canonicalFile.path
                if (resolvedTarget != destCanonicalExact && !resolvedTarget.startsWith(destCanonical)) {
                    throw ThemeArchiveSecurityException("主题包包含越界路径 (Zip-Slip): $entryName")
                }

                if (entry.isDirectory) {
                    targetFile.mkdirs()
                } else {
                    targetFile.parentFile?.mkdirs()
                    val compressedSize = entry.compressedSize
                    var entryWritten = 0L
                    BufferedOutputStream(FileOutputStream(targetFile)).use { out ->
                        while (true) {
                            val read = zis.read(buffer)
                            if (read <= 0) break
                            entryWritten += read
                            totalWritten += read
                            if (totalWritten > MAX_UNCOMPRESSED_BYTES) {
                                throw ThemeArchiveSecurityException("主题包解压体积超出 80 MB 限制")
                            }
                            if (compressedSize > 0L && entryWritten > RATIO_CHECK_THRESHOLD_BYTES &&
                                (entryWritten / compressedSize) > MAX_COMPRESSION_RATIO
                            ) {
                                throw ThemeArchiveSecurityException("主题包压缩率异常，已拒绝导入")
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun hasParentTraversal(entryName: String): Boolean =
        entryName.split('/').any { it == ".." }

    private fun isSafeRegularFile(candidate: File, extractRoot: File): Boolean {
        if (!candidate.exists() || !candidate.isFile) return false
        if (Files.isSymbolicLink(candidate.toPath())) return false
        val rootPath = extractRoot.canonicalFile.path.let {
            if (it.endsWith(File.separator)) it else it + File.separator
        }
        return candidate.canonicalFile.path.startsWith(rootPath)
    }

    private fun safeFilesIn(
        directory: File,
        extractRoot: File,
        allowedExtensions: Set<String>,
        limit: Int
    ): List<File> {
        if (!directory.isDirectory) return emptyList()
        return directory.listFiles()
            ?.filter { file ->
                !file.name.startsWith(".") &&
                    file.extension.lowercase() in allowedExtensions &&
                    isSafeRegularFile(file, extractRoot)
            }
            ?.sortedBy { it.name.lowercase() }
            ?.take(limit)
            ?: emptyList()
    }

    private fun findThemeManifest(root: File): File? {
        val direct = File(root, "theme.json")
        if (direct.isFile) return direct
        return root.walkTopDown()
            .firstOrNull { it.isFile && it.name.equals("theme.json", ignoreCase = true) }
    }

    private fun sanitizeArchiveFilename(raw: String, fallback: String): String {
        val base = File(raw).name.replace('/', '-').replace(':', '-').trim()
        return if (base.isEmpty() || base == "." || base == "..") fallback else base
    }

    private fun sanitizeImportedPack(
        decoded: ThemePack,
        remapAsset: (String, ThemePack.AssetSlot) -> String?
    ): ThemePack {
        val remapped = decoded.remappingAssetFilenames(pruneEmptyIconOverrides = true, transform = remapAsset)
        val trimmedName = remapped.name.trim()
        return remapped.copy(
            id = UUID.randomUUID().toString(),
            version = ThemePack.SCHEMA_VERSION,
            name = trimmedName.ifEmpty { "导入主题包" },
            tagline = remapped.tagline.ifEmpty { "导入的主题包" },
            isBuiltIn = false
        ).normalized()
    }

    internal fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }
}

/**
 * Exports and imports a deduplicated collection of multiple custom themes (`.qthemeset`),
 * matching iOS `ThemeCollectionArchiveService.swift`.
 */
object ThemeCollectionArchiveService {

    @Serializable
    data class Manifest(
        val formatVersion: Int = 1,
        val exportedAt: String = java.time.Instant.now().toString(),
        val packs: List<ThemePack>
    )

    fun exportCollection(
        packs: List<ThemePack>,
        assetStore: ThemeAssetStore,
        outputFile: File
    ): File {
        require(packs.isNotEmpty()) { "当前没有可导出的自定义主题" }
        outputFile.parentFile?.mkdirs()
        val copiedAssets = LinkedHashMap<String, File>()

        val exportPacks = packs.map { raw ->
            raw.remappingAssetFilenames { filename, _ ->
                val src = assetStore.fileFor(filename) ?: return@remappingAssetFilenames null
                val safeName = File(filename).name
                copiedAssets.putIfAbsent(safeName, src)
                safeName
            }.copy(isBuiltIn = false)
        }

        val manifestJson = ThemePackJson.encodeToString(Manifest.serializer(), Manifest(packs = exportPacks))
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            ThemeArchiveService.writeZipEntry(zos, "themes.json", manifestJson.toByteArray(StandardCharsets.UTF_8))
            for ((safeName, srcFile) in copiedAssets) {
                ThemeArchiveService.writeZipEntry(zos, "assets/$safeName", srcFile.readBytes())
            }
        }
        return outputFile
    }

    fun importCollection(
        archiveFile: File,
        assetStore: ThemeAssetStore
    ): List<ThemePack> {
        val tempDir = Files.createTempDirectory("qthemeset_import_").toFile()
        try {
            ThemeArchiveService.safelyExtractArchive(archiveFile, tempDir)
            val manifestFile = File(tempDir, "themes.json")
            require(manifestFile.isFile) { "合集包缺少 themes.json 清单文件" }
            val manifest = ThemePackJson.decodeFromString(Manifest.serializer(), manifestFile.readText(StandardCharsets.UTF_8))
            val assetsDir = File(tempDir, "assets")
            val importedMap = mutableMapOf<String, String>()

            fun importAsset(ref: String, isIcon: Boolean): String? {
                val cleanName = File(ref).name
                if (cleanName.isEmpty() || cleanName == "." || cleanName == "..") return null
                val cacheKey = (if (isIcon) "i:" else "w:") + cleanName
                importedMap[cacheKey]?.let { return it }
                val candidate = File(assetsDir, cleanName)
                if (!candidate.isFile) return null
                val bytes = runCatching { candidate.readBytes() }.getOrNull() ?: return null
                val ext = candidate.extension.lowercase().ifEmpty { null }
                val saved = runCatching {
                    if (isIcon) assetStore.saveIconImage(bytes, ext) else assetStore.saveImage(bytes, ext)
                }.getOrNull() ?: return null
                importedMap[cacheKey] = saved
                return saved
            }

            return manifest.packs.map { raw ->
                raw.remappingAssetFilenames(pruneEmptyIconOverrides = true) { filename, slot ->
                    importAsset(filename, slot.isIcon)
                }.copy(
                    id = UUID.randomUUID().toString(),
                    version = ThemePack.SCHEMA_VERSION,
                    isBuiltIn = false
                ).normalized()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
