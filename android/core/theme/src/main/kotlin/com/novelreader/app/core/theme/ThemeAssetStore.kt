package com.novelreader.app.core.theme

import java.io.File
import java.util.UUID

/**
 * Directory-confined disk store for theme wallpapers, textures, and custom icons,
 * matching iOS `ThemeAssetStore` security confinement (`canonicalPath` boundary check).
 */
class ThemeAssetStore(
    val directory: File
) {
    private val canonicalBase: String

    init {
        if (!directory.exists()) directory.mkdirs()
        canonicalBase = directory.canonicalFile.path.let { if (it.endsWith(File.separator)) it else it + File.separator }
    }

    /** Returns a confined [File] inside [directory], or `null` if [filename] escapes the directory. */
    fun confinedFile(filename: String): File? {
        val clean = filename.trim()
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean.contains("..")) return null
        val candidate = File(directory, clean).canonicalFile
        return if (candidate.path.startsWith(canonicalBase)) candidate else null
    }

    /** Returns the existing [File] for [filename], or `null` if missing or unsafe. */
    fun fileFor(filename: String): File? = confinedFile(filename)?.takeIf { it.isFile }

    fun readBytes(filename: String): ByteArray? = fileFor(filename)?.readBytes()

    /** Saves raw image/icon bytes with extension detection and returns the stored filename. */
    fun saveRawAssetData(
        data: ByteArray,
        preferredExtension: String? = null,
        isIcon: Boolean = false,
        exactFilename: String? = null
    ): String {
        require(data.isNotEmpty()) { "素材数据为空" }
        require(data.size <= MAX_ASSET_BYTES) { "单个素材体积超过 16 MB 上限" }
        val ext = normalizeExtension(preferredExtension) ?: detectImageExtension(data)
        val filename = if (!exactFilename.isNullOrBlank() && confinedFile(exactFilename) != null) {
            exactFilename.trim()
        } else {
            val prefix = if (isIcon || ext == "png") "icon_" else "bg_"
            "${prefix}${UUID.randomUUID()}.$ext"
        }
        val dest = confinedFile(filename)
            ?: throw SecurityException("素材文件名包含非法路径: $filename")
        if (!directory.exists()) directory.mkdirs()
        dest.writeBytes(data)
        return filename
    }

    fun saveImage(data: ByteArray, preferredExtension: String? = null): String =
        saveRawAssetData(data, preferredExtension = preferredExtension, isIcon = false)

    fun saveIconImage(data: ByteArray, preferredExtension: String? = null): String =
        saveRawAssetData(data, preferredExtension = preferredExtension ?: "png", isIcon = true)

    fun deleteAsset(filename: String): Boolean = confinedFile(filename)?.delete() ?: false

    /** Deletes unreferenced asset files in [directory] not present in [referencedFilenames]. */
    fun pruneOrphans(referencedFilenames: Set<String>): Int {
        val files = directory.listFiles() ?: return 0
        var removed = 0
        for (file in files) {
            if (file.isFile && file.name !in referencedFilenames) {
                if (file.delete()) removed++
            }
        }
        return removed
    }

    companion object {
        const val MAX_ASSET_BYTES = 16 * 1024 * 1024

        private val allowedExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "svg")

        private fun normalizeExtension(raw: String?): String? {
            val cleaned = raw?.trim()?.lowercase()?.removePrefix(".") ?: return null
            return cleaned.takeIf { it in allowedExtensions }
        }

        fun detectImageExtension(data: ByteArray): String {
            if (data.size >= 8 &&
                data[0] == 0x89.toByte() && data[1] == 0x50.toByte() &&
                data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
            ) {
                return "png"
            }
            if (data.size >= 12 &&
                data[0] == 'R'.code.toByte() && data[1] == 'I'.code.toByte() &&
                data[2] == 'F'.code.toByte() && data[3] == 'F'.code.toByte() &&
                data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
                data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte()
            ) {
                return "webp"
            }
            if (data.size >= 6 &&
                data[0] == 'G'.code.toByte() && data[1] == 'I'.code.toByte() && data[2] == 'F'.code.toByte()
            ) {
                return "gif"
            }
            return "jpg"
        }

        /** Quick magic-byte check verifying PNG / JPEG / WebP / GIF without requiring Android BitmapFactory. */
        fun isSupportedRasterImage(data: ByteArray): Boolean {
            if (data.size < 4) return false
            val b0 = data[0].toInt() and 0xFF
            val b1 = data[1].toInt() and 0xFF
            val b2 = data[2].toInt() and 0xFF
            val b3 = data[3].toInt() and 0xFF
            val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
            val isJpg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF
            val isGif = b0 == 'G'.code && b1 == 'I'.code && b2 == 'F'.code
            val isWebp = data.size >= 12 &&
                b0 == 'R'.code && b1 == 'I'.code && b2 == 'F'.code && b3 == 'F'.code &&
                data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
                data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte()
            return isPng || isJpg || isGif || isWebp
        }
    }
}
