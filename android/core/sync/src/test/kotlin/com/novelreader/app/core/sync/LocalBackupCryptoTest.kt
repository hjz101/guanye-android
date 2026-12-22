package com.novelreader.app.core.sync

import com.novelreader.app.core.sync.LocalBackupCrypto.hexToBytes
import com.novelreader.app.core.sync.LocalBackupCrypto.toHexString
import kotlinx.serialization.Serializable
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalBackupCryptoTest {

    @Serializable
    private data class CryptoGoldenVector(
        val magicAscii: String,
        val magicHex: String,
        val kdfTotalSha256Calls: Int,
        val password: String,
        val passwordWithWhitespace: String,
        val saltHex: String,
        val derivedKeyHex: String,
        val nonceHex: String,
        val plaintextAscii: String,
        val plaintextHex: String,
        val ciphertextHex: String,
        val tagHex: String,
        val envelopeHex: String,
        val envelopeByteLength: Int
    )

    private fun repoRoot(): File {
        val start = File(System.getProperty("user.dir") ?: ".")
        return generateSequence(start.absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "contracts/README.md").isFile }
            ?: error("Could not locate repository root from ${start.absolutePath}")
    }

    private fun loadGoldenVector(): CryptoGoldenVector {
        val file = File(repoRoot(), "contracts/fixtures/guanyebackup-crypto-vector.json")
        assertTrue("Missing golden vector: ${file.absolutePath}", file.isFile)
        return WebDAVBackupJson.decodeFromString(CryptoGoldenVector.serializer(), file.readText(Charsets.UTF_8))
    }

    @Test
    fun `deriveKey matches authentic Apple CryptoKit 10001-round SHA256 vector`() {
        val vector = loadGoldenVector()
        val salt = hexToBytes(vector.saltHex)

        val derived = LocalBackupCrypto.deriveKey(vector.password, salt)
        assertEquals(32, derived.size)
        assertEquals(vector.derivedKeyHex, derived.toHexString())

        // Trimmed whitespace password produces identical key
        val derivedTrimmed = LocalBackupCrypto.deriveKey(vector.passwordWithWhitespace, salt)
        assertEquals(vector.derivedKeyHex, derivedTrimmed.toHexString())
    }

    @Test
    fun `decrypt and deterministic encrypt match Apple CryptoKit envelope byte-for-byte`() {
        val vector = loadGoldenVector()
        val envelope = hexToBytes(vector.envelopeHex)
        val expectedPlaintext = hexToBytes(vector.plaintextHex)

        assertEquals(vector.envelopeByteLength, envelope.size)
        assertTrue(LocalBackupCrypto.isEncryptedEnvelope(envelope))

        val decrypted = LocalBackupCrypto.decrypt(envelope, vector.password)
        assertArrayEquals(expectedPlaintext, decrypted)
        assertEquals(vector.plaintextAscii, decrypted.toString(Charsets.UTF_8))

        val decryptedTrimmed = LocalBackupCrypto.decrypt(envelope, vector.passwordWithWhitespace)
        assertArrayEquals(expectedPlaintext, decryptedTrimmed)

        val reEncrypted = LocalBackupCrypto.encrypt(
            plaintext = expectedPlaintext,
            password = vector.password,
            salt = hexToBytes(vector.saltHex),
            nonce = hexToBytes(vector.nonceHex)
        )
        assertEquals(vector.envelopeHex, reEncrypted.toHexString())
        assertArrayEquals(envelope, reEncrypted)
    }

    @Test
    fun `decrypt rejects wrong password, empty password, and tampered ciphertext`() {
        val vector = loadGoldenVector()
        val envelope = hexToBytes(vector.envelopeHex)

        try {
            LocalBackupCrypto.decrypt(envelope, "wrong-password")
            fail("Expected WrongPasswordOrCorrupted")
        } catch (_: LocalBackupException.WrongPasswordOrCorrupted) {
            // expected
        }

        try {
            LocalBackupCrypto.decrypt(envelope, "   \n  ")
            fail("Expected PasswordRequired")
        } catch (_: LocalBackupException.PasswordRequired) {
            // expected
        }

        val tampered = envelope.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        try {
            LocalBackupCrypto.decrypt(tampered, vector.password)
            fail("Expected WrongPasswordOrCorrupted for tampered auth tag")
        } catch (_: LocalBackupException.WrongPasswordOrCorrupted) {
            // expected
        }
    }

    @Test
    fun `plain unencrypted zip passes through decrypt unchanged`() {
        val plainZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00)
        assertFalse(LocalBackupCrypto.isEncryptedEnvelope(plainZip))
        assertArrayEquals(plainZip, LocalBackupCrypto.decrypt(plainZip, ""))
    }

    @Test
    fun `packSnapshot and unpackAndVerify round-trip encrypted and plain guanyebackup archives`() {
        val modules = mapOf(
            "books_progress.json" to """{"books":[],"bookmarks":[],"reviewMeta":{}}""".toByteArray(Charsets.UTF_8),
            "replace_rules.json" to "[]".toByteArray(Charsets.UTF_8),
            "themes/index.json" to """[{"id":"builtin.pureGlass","name":"原生清朗","baseSkinRaw":"pureGlass"}]""".toByteArray(Charsets.UTF_8)
        )

        val encryptedArchive = LocalBackupArchiveCodec.packSnapshot(
            moduleFiles = modules,
            deviceName = "Android Pixel Test",
            createdAtIso8601 = "2026-12-22T12:00:00Z",
            label = "manual",
            moduleCounts = mapOf("books" to 0, "themes" to 1),
            password = "secret-passphrase"
        )
        assertTrue(LocalBackupCrypto.isEncryptedEnvelope(encryptedArchive))

        val verified = LocalBackupArchiveCodec.unpackAndVerify(encryptedArchive, password = "  secret-passphrase ")
        assertTrue(verified.manifest.isEncrypted)
        assertEquals("manual", verified.manifest.label)
        assertEquals(3, verified.manifest.sha256Checksums.size)
        assertArrayEquals(modules["books_progress.json"], verified.entries["books_progress.json"])
        assertArrayEquals(modules["themes/index.json"], verified.entries["themes/index.json"])

        val plainArchive = LocalBackupArchiveCodec.packSnapshot(
            moduleFiles = modules,
            deviceName = "Android Pixel Test",
            createdAtIso8601 = "2026-12-22T12:00:00Z",
            label = "daily_auto",
            password = null
        )
        assertFalse(LocalBackupCrypto.isEncryptedEnvelope(plainArchive))
        val plainVerified = LocalBackupArchiveCodec.unpackAndVerify(plainArchive, password = null)
        assertFalse(plainVerified.manifest.isEncrypted)
    }

    @Test
    fun `unpackAndVerify rejects zip-slip paths and sha256 tampering`() {
        val maliciousZip = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.txt"))
                zos.write("boom".toByteArray())
                zos.closeEntry()
            }
            bos.toByteArray()
        }
        try {
            LocalBackupArchiveCodec.unpackAndVerify(maliciousZip)
            fail("Expected zip-slip rejection")
        } catch (_: LocalBackupException.InvalidArchive) {
            // expected
        }

        val tamperedChecksumZip = ByteArrayOutputStream().use { bos ->
            ZipOutputStream(bos).use { zos ->
                zos.putNextEntry(ZipEntry("books_progress.json"))
                zos.write("{}".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("manifest.json"))
                zos.write(
                    """{"schemaVersion":1,"deviceName":"t","createdAt":"2026-12-22T00:00:00Z","label":"t","isEncrypted":false,"moduleCounts":{},"sha256Checksums":{"books_progress.json":"deadbeef"}}"""
                        .toByteArray(Charsets.UTF_8)
                )
                zos.closeEntry()
            }
            bos.toByteArray()
        }
        try {
            LocalBackupArchiveCodec.unpackAndVerify(tamperedChecksumZip)
            fail("Expected ChecksumMismatch")
        } catch (_: LocalBackupException.ChecksumMismatch) {
            // expected
        }
    }
}
