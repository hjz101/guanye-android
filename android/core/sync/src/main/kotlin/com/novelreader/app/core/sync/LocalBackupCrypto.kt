package com.novelreader.app.core.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

sealed class LocalBackupException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class PasswordRequired : LocalBackupException("该时光机快照已加密，请输入备份口令")
    class WrongPasswordOrCorrupted(cause: Throwable? = null) : LocalBackupException("口令错误或加密备份已损坏", cause)
    class EncryptionFailed(cause: Throwable? = null) : LocalBackupException("备份加密失败", cause)
    class InvalidArchive(detail: String, cause: Throwable? = null) : LocalBackupException("备份文件格式无效：$detail", cause)
    class ChecksumMismatch(path: String) : LocalBackupException("备份校验失败：$path SHA-256 不匹配")
}

/**
 * 1:1 byte-compatible JVM implementation of iOS `LocalBackupCrypto` (`LocalBackupSnapshotService.swift`).
 *
 * Binary layout of an encrypted `.guanyebackup` envelope:
 * - `[0..7]`    : 8-byte ASCII magic header `"GYBKENC1"` (`47 59 42 4B 45 4E 43 31`)
 * - `[8..23]`   : 16-byte random salt
 * - `[24..35]`  : 12-byte AES-GCM nonce / IV
 * - `[36..L-17]`: AES-256-GCM ciphertext (empty AAD)
 * - `[L-16..L-1]`: 16-byte (128-bit) GCM authentication tag
 *
 * Key derivation (NOT PBKDF2/HKDF):
 * 10,001 iterative SHA-256 rounds on `password.trim()`:
 *   digest_0 = SHA256(UTF8(password.trim()) || salt)
 *   digest_i = SHA256(digest_{i-1} || salt)  for i = 1..10_000
 */
object LocalBackupCrypto {
    val MAGIC_HEADER: ByteArray = "GYBKENC1".toByteArray(Charsets.US_ASCII)
    const val SALT_LENGTH: Int = 16
    const val NONCE_LENGTH: Int = 12
    const val TAG_LENGTH: Int = 16
    const val TAG_BITS: Int = TAG_LENGTH * 8
    const val KDF_LOOP_ITERATIONS: Int = 10_000
    const val MIN_ENVELOPE_BYTES: Int = 8 + SALT_LENGTH + NONCE_LENGTH + TAG_LENGTH

    private val secureRandom = SecureRandom()

    fun isEncryptedEnvelope(data: ByteArray): Boolean {
        if (data.size <= MAGIC_HEADER.size + SALT_LENGTH) return false
        for (i in MAGIC_HEADER.indices) {
            if (data[i] != MAGIC_HEADER[i]) return false
        }
        return true
    }

    /**
     * Exact 10,001-round SHA-256 key derivation matching Apple CryptoKit `LocalBackupCrypto.deriveKey`.
     */
    fun deriveKey(password: String, salt: ByteArray): ByteArray {
        require(salt.size == SALT_LENGTH) { "Salt must be exactly $SALT_LENGTH bytes" }
        val trimmed = password.trim()
        val md = MessageDigest.getInstance("SHA-256")
        md.update(trimmed.toByteArray(Charsets.UTF_8))
        md.update(salt)
        var digest = md.digest()
        repeat(KDF_LOOP_ITERATIONS) {
            md.reset()
            md.update(digest)
            md.update(salt)
            digest = md.digest()
        }
        return digest
    }

    /**
     * Encrypts [plaintext] into the exact `.guanyebackup` `GYBKENC1` AES-256-GCM envelope.
     * Optional [salt] and [nonce] parameters allow deterministic golden-vector verification in unit tests.
     */
    fun encrypt(
        plaintext: ByteArray,
        password: String,
        salt: ByteArray? = null,
        nonce: ByteArray? = null
    ): ByteArray {
        val trimmed = password.trim()
        if (trimmed.isEmpty()) throw LocalBackupException.PasswordRequired()

        val actualSalt = salt?.also {
            require(it.size == SALT_LENGTH) { "Salt must be $SALT_LENGTH bytes" }
        } ?: ByteArray(SALT_LENGTH).also { secureRandom.nextBytes(it) }

        val actualNonce = nonce?.also {
            require(it.size == NONCE_LENGTH) { "Nonce must be $NONCE_LENGTH bytes" }
        } ?: ByteArray(NONCE_LENGTH).also { secureRandom.nextBytes(it) }

        return try {
            val keyBytes = deriveKey(trimmed, actualSalt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, actualNonce))
            val ciphertextAndTag = cipher.doFinal(plaintext)

            ByteArray(MAGIC_HEADER.size + SALT_LENGTH + NONCE_LENGTH + ciphertextAndTag.size).apply {
                var pos = 0
                System.arraycopy(MAGIC_HEADER, 0, this, pos, MAGIC_HEADER.size)
                pos += MAGIC_HEADER.size
                System.arraycopy(actualSalt, 0, this, pos, SALT_LENGTH)
                pos += SALT_LENGTH
                System.arraycopy(actualNonce, 0, this, pos, NONCE_LENGTH)
                pos += NONCE_LENGTH
                System.arraycopy(ciphertextAndTag, 0, this, pos, ciphertextAndTag.size)
            }
        } catch (e: LocalBackupException) {
            throw e
        } catch (e: Throwable) {
            throw LocalBackupException.EncryptionFailed(e)
        }
    }

    /**
     * Decrypts a `.guanyebackup` envelope. If [envelope] is not an encrypted `GYBKENC1` envelope
     * (i.e. plain unencrypted ZIP), returns [envelope] unchanged — matching iOS `LocalBackupCrypto.decrypt`.
     */
    fun decrypt(envelope: ByteArray, password: String): ByteArray {
        if (!isEncryptedEnvelope(envelope)) {
            return envelope
        }
        val trimmed = password.trim()
        if (trimmed.isEmpty()) {
            throw LocalBackupException.PasswordRequired()
        }
        if (envelope.size < MIN_ENVELOPE_BYTES) {
            throw LocalBackupException.WrongPasswordOrCorrupted()
        }
        val saltStart = MAGIC_HEADER.size
        val nonceStart = saltStart + SALT_LENGTH
        val payloadStart = nonceStart + NONCE_LENGTH

        val salt = envelope.copyOfRange(saltStart, nonceStart)
        val nonce = envelope.copyOfRange(nonceStart, payloadStart)
        val ciphertextAndTag = envelope.copyOfRange(payloadStart, envelope.size)

        return try {
            val keyBytes = deriveKey(trimmed, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.doFinal(ciphertextAndTag)
        } catch (e: AEADBadTagException) {
            throw LocalBackupException.WrongPasswordOrCorrupted(e)
        } catch (e: Throwable) {
            throw LocalBackupException.WrongPasswordOrCorrupted(e)
        }
    }

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.toHexString()
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHexString()
    }

    fun ByteArray.toHexString(): String = buildString(size * 2) {
        for (b in this@toHexString) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Hex string length must be even" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private const val HEX_CHARS = "0123456789abcdef"
}

@Serializable
data class BackupSnapshotManifest(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val deviceName: String,
    val createdAt: String,
    val label: String,
    val isEncrypted: Boolean,
    val moduleCounts: Map<String, Int> = emptyMap(),
    val sha256Checksums: Map<String, String> = emptyMap()
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

data class VerifiedBackupArchive(
    val manifest: BackupSnapshotManifest,
    val entries: Map<String, ByteArray>
)

/**
 * Packs and verifies `.guanyebackup` ZIP archives (plain or `GYBKENC1` AES-256-GCM encrypted)
 * with SHA-256 manifest verification and zip-slip / zip-bomb protection matching iOS `LocalBackupSnapshotService`.
 */
object LocalBackupArchiveCodec {
    const val FILE_EXTENSION: String = "guanyebackup"
    const val MAX_ROLLING_SNAPSHOTS: Int = 5
    const val MAX_ENTRY_COUNT: Int = 10_000
    const val MAX_SINGLE_FILE_BYTES: Long = 64L * 1024L * 1024L
    const val MAX_TOTAL_BYTES: Long = 256L * 1024L * 1024L

    private val manifestJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = true
    }

    /**
     * Packs [moduleFiles] (relative archive path -> raw bytes) + computed `manifest.json` into a ZIP,
     * optionally encrypting with [password] via [LocalBackupCrypto.encrypt].
     */
    fun packSnapshot(
        moduleFiles: Map<String, ByteArray>,
        deviceName: String,
        createdAtIso8601: String,
        label: String = "manual",
        moduleCounts: Map<String, Int> = emptyMap(),
        password: String? = null
    ): ByteArray {
        val checksums = LinkedHashMap<String, String>()
        for (path in moduleFiles.keys.sorted()) {
            validateRelativeArchivePath(path)
            checksums[path] = LocalBackupCrypto.sha256Hex(moduleFiles.getValue(path))
        }
        val trimmedPassword = password?.trim().orEmpty()
        val manifest = BackupSnapshotManifest(
            schemaVersion = BackupSnapshotManifest.CURRENT_SCHEMA_VERSION,
            deviceName = deviceName,
            createdAt = createdAtIso8601,
            label = label,
            isEncrypted = trimmedPassword.isNotEmpty(),
            moduleCounts = moduleCounts,
            sha256Checksums = checksums
        )
        val allFiles = LinkedHashMap(moduleFiles)
        allFiles["manifest.json"] = manifestJson.encodeToString(BackupSnapshotManifest.serializer(), manifest)
            .toByteArray(Charsets.UTF_8)

        val zipBytes = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                for (path in allFiles.keys.sorted()) {
                    val data = allFiles.getValue(path)
                    val entry = ZipEntry(path)
                    zos.putNextEntry(entry)
                    zos.write(data)
                    zos.closeEntry()
                }
            }
            bos.toByteArray()
        }

        return if (trimmedPassword.isNotEmpty()) {
            LocalBackupCrypto.encrypt(zipBytes, trimmedPassword)
        } else {
            zipBytes
        }
    }

    /**
     * Decrypts (if encrypted), safely extracts in memory with path-traversal and size bounds,
     * parses `manifest.json`, and verifies every SHA-256 checksum recorded in `manifest.sha256Checksums`.
     */
    fun unpackAndVerify(
        archiveBytes: ByteArray,
        password: String? = null
    ): VerifiedBackupArchive {
        val zipBytes = if (LocalBackupCrypto.isEncryptedEnvelope(archiveBytes)) {
            LocalBackupCrypto.decrypt(archiveBytes, password.orEmpty())
        } else {
            archiveBytes
        }

        val extracted = LinkedHashMap<String, ByteArray>()
        var entryCount = 0
        var totalBytes = 0L

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > MAX_ENTRY_COUNT) {
                        throw LocalBackupException.InvalidArchive("归档条目数超过安全上限")
                    }
                    validateRelativeArchivePath(entry.name)
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    val out = ByteArrayOutputStream()
                    var entryBytes = 0L
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        entryBytes += read
                        totalBytes += read
                        if (entryBytes > MAX_SINGLE_FILE_BYTES) {
                            throw LocalBackupException.InvalidArchive("单文件超过 64 MB 安全限制：${entry.name}")
                        }
                        if (totalBytes > MAX_TOTAL_BYTES) {
                            throw LocalBackupException.InvalidArchive("解压总大小超过 256 MB 安全限制")
                        }
                        out.write(buffer, 0, read)
                    }
                    zis.closeEntry()
                    extracted[entry.name] = out.toByteArray()
                }
            }
        } catch (e: LocalBackupException) {
            throw e
        } catch (e: Throwable) {
            throw LocalBackupException.InvalidArchive("无法读取 ZIP 归档", e)
        }

        val manifestRaw = extracted["manifest.json"]
            ?: throw LocalBackupException.InvalidArchive("缺少 manifest.json")
        val manifest = try {
            manifestJson.decodeFromString(BackupSnapshotManifest.serializer(), manifestRaw.toString(Charsets.UTF_8))
        } catch (e: Throwable) {
            throw LocalBackupException.InvalidArchive("损坏的 manifest.json", e)
        }

        for ((relPath, expectedHex) in manifest.sha256Checksums) {
            validateRelativeArchivePath(relPath)
            val data = extracted[relPath]
                ?: throw LocalBackupException.InvalidArchive("校验清单路径缺失：$relPath")
            val actualHex = LocalBackupCrypto.sha256Hex(data)
            if (!actualHex.equals(expectedHex, ignoreCase = true)) {
                throw LocalBackupException.ChecksumMismatch(relPath)
            }
        }

        return VerifiedBackupArchive(manifest = manifest, entries = extracted)
    }

    private fun validateRelativeArchivePath(path: String) {
        if (path.isBlank() || path.startsWith("/") || path.contains("\\")) {
            throw LocalBackupException.InvalidArchive("不安全的归档路径：$path")
        }
        val segments = path.split('/')
        if (segments.any { it == ".." || it == "." }) {
            throw LocalBackupException.InvalidArchive("检测到路径穿越：$path")
        }
    }
}
