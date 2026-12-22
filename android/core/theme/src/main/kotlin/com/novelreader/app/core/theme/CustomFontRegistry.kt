package com.novelreader.app.core.theme

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

/**
 * Metadata for a user-imported `.ttf` / `.otf` / `.ttc` font stored on local disk.
 * Aligns with the zero-bundled-CJK-font strategy: APK stays lightweight using system defaults
 * (`Typeface.SANS_SERIF` / `Typeface.SERIF` / `Typeface.MONOSPACE`), while users and `.qtheme`
 * archives can register local fonts on demand.
 */
@Serializable
data class ImportedFont(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val postScriptName: String,
    val filename: String,
    val fileSizeBytes: Long = 0L
)

enum class SystemFontFallback {
    SANS_SERIF,
    SERIF,
    MONOSPACE
}

sealed interface ResolvedFontDescriptor {
    data class CustomFile(val font: ImportedFont, val file: File) : ResolvedFontDescriptor
    data class System(val fallback: SystemFontFallback) : ResolvedFontDescriptor
}

/**
 * Thread-safe registry for user-imported `.ttf`/`.otf`/`.ttc` fonts.
 * Pure JVM/File implementation (no Android Context required) with magic-byte validation,
 * size caps (`25 MB` per font), and graceful fallback to system Serif/Sans when missing.
 */
class CustomFontRegistry(
    val directory: File
) {
    private val lock = Any()
    private val manifestFile = File(directory, "fonts_manifest.json")
    private val allowedExtensions = setOf("ttf", "otf", "ttc")
    private val maxFontBytes = 25L * 1024L * 1024L

    init {
        if (!directory.exists()) directory.mkdirs()
    }

    fun listFonts(): List<ImportedFont> = synchronized(lock) {
        loadManifestLocked().filter { File(directory, it.filename).isFile }
    }

    fun findByPostScriptName(name: String?): ImportedFont? {
        val target = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return listFonts().firstOrNull {
            it.postScriptName.equals(target, ignoreCase = true) ||
                it.displayName.equals(target, ignoreCase = true)
        }
    }

    fun fileFor(font: ImportedFont): File? {
        val candidate = File(directory, font.filename).canonicalFile
        val base = directory.canonicalFile
        if (!candidate.path.startsWith(base.path + File.separator)) return null
        return candidate.takeIf { it.isFile }
    }

    /**
     * Imports a `.ttf`/`.otf`/`.ttc` font file into the registry directory after validating
     * extension, size limit (25 MB), and OpenType/TrueType magic header.
     */
    fun importFont(sourceFile: File, displayNameOverride: String? = null): ImportedFont = synchronized(lock) {
        require(sourceFile.isFile) { "字体文件不存在: ${sourceFile.name}" }
        val ext = sourceFile.extension.lowercase()
        require(ext in allowedExtensions) { "仅支持 .ttf / .otf / .ttc 字体文件" }
        val size = sourceFile.length()
        require(size in 12..maxFontBytes) { "字体文件体积超出限制（最大 25 MB）" }

        val header = ByteArray(4)
        sourceFile.inputStream().use { input ->
            val read = input.read(header)
            require(read == 4 && isValidFontMagic(header)) { "无效的字体文件头（仅支持 TrueType / OpenType / TTC）" }
        }

        if (!directory.exists()) directory.mkdirs()
        val baseName = (displayNameOverride ?: sourceFile.nameWithoutExtension)
            .trim()
            .ifEmpty { "CustomFont" }
        val safeStem = baseName.replace(Regex("""[^A-Za-z0-9\u4E00-\u9FFF._-]"""), "_").take(64)
        val storedFilename = "${safeStem}_${UUID.randomUUID().toString().take(8)}.$ext"
        val dest = File(directory, storedFilename)
        sourceFile.copyTo(dest, overwrite = true)

        val imported = ImportedFont(
            displayName = baseName,
            postScriptName = baseName.replace(" ", "-"),
            filename = storedFilename,
            fileSizeBytes = size
        )
        val updated = loadManifestLocked().filterNot { it.filename == storedFilename } + imported
        saveManifestLocked(updated)
        imported
    }

    fun deleteFont(id: String): Boolean = synchronized(lock) {
        val current = loadManifestLocked()
        val target = current.firstOrNull { it.id == id } ?: return false
        File(directory, target.filename).delete()
        saveManifestLocked(current.filterNot { it.id == id })
        true
    }

    /**
     * Resolves a [ThemeTypographyPreset] or [ReaderFontFamily] to either a registered custom font
     * file or a safe Android system fallback (`SERIF` for Songti/Kaiti, `SANS_SERIF` for System/PingFang).
     */
    fun resolveFont(
        family: ReaderFontFamily,
        customPostScriptName: String? = null
    ): ResolvedFontDescriptor {
        if (!customPostScriptName.isNullOrBlank()) {
            val match = findByPostScriptName(customPostScriptName)
            val file = match?.let(::fileFor)
            if (match != null && file != null) {
                return ResolvedFontDescriptor.CustomFile(match, file)
            }
        }
        // Match user-imported font by semantic Chinese family keyword if available
        val familyHint = when (family) {
            ReaderFontFamily.SONGTI -> listOf("song", "宋", "serif", "mincho")
            ReaderFontFamily.KAITI -> listOf("kai", "楷")
            ReaderFontFamily.PINGFANG, ReaderFontFamily.SYSTEM -> emptyList()
        }
        if (familyHint.isNotEmpty()) {
            val hinted = listFonts().firstOrNull { font ->
                val lower = (font.displayName + " " + font.postScriptName).lowercase()
                familyHint.any { it in lower }
            }
            val file = hinted?.let(::fileFor)
            if (hinted != null && file != null) {
                return ResolvedFontDescriptor.CustomFile(hinted, file)
            }
        }
        val fallback = when (family) {
            ReaderFontFamily.SONGTI, ReaderFontFamily.KAITI -> SystemFontFallback.SERIF
            ReaderFontFamily.SYSTEM, ReaderFontFamily.PINGFANG -> SystemFontFallback.SANS_SERIF
        }
        return ResolvedFontDescriptor.System(fallback)
    }

    private fun loadManifestLocked(): List<ImportedFont> {
        if (!manifestFile.isFile) return emptyList()
        return runCatching {
            ThemePackJson.decodeFromString(ListSerializer(ImportedFont.serializer()), manifestFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun saveManifestLocked(items: List<ImportedFont>) {
        if (!directory.exists()) directory.mkdirs()
        manifestFile.writeText(ThemePackJson.encodeToString(ListSerializer(ImportedFont.serializer()), items))
    }

    companion object {
        internal fun isValidFontMagic(header: ByteArray): Boolean {
            if (header.size < 4) return false
            val b0 = header[0].toInt() and 0xFF
            val b1 = header[1].toInt() and 0xFF
            val b2 = header[2].toInt() and 0xFF
            val b3 = header[3].toInt() and 0xFF
            val isTrueType = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00)
            val isTrueTag = (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code)
            val isOpenType = (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code)
            val isTTC = (b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code)
            return isTrueType || isTrueTag || isOpenType || isTTC
        }
    }
}
