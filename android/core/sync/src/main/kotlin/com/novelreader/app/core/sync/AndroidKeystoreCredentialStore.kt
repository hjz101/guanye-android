package com.novelreader.app.core.sync

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class CredentialAccount(val key: String) {
    WEBDAV_PASSWORD("webdav.appPassword"),
    CUSTOM_API_TOKEN("customApi.bearerToken"),
    OPDS_PASSWORD("opds.password")
}

interface CredentialStore {
    fun get(account: String): String?
    fun set(account: String, secret: String)
    fun remove(account: String)
    fun contains(account: String): Boolean
    fun clearAll()

    fun get(account: CredentialAccount): String? = get(account.key)
    fun set(account: CredentialAccount, secret: String) = set(account.key, secret)
    fun remove(account: CredentialAccount) = remove(account.key)
    fun contains(account: CredentialAccount): Boolean = contains(account.key)
}

/**
 * In-memory credential store for pure JVM unit tests and preview environments.
 */
class InMemoryCredentialStore : CredentialStore {
    private val map = ConcurrentHashMap<String, String>()

    override fun get(account: String): String? = map[account]

    override fun set(account: String, secret: String) {
        if (secret.isEmpty()) {
            map.remove(account)
        } else {
            map[account] = secret
        }
    }

    override fun remove(account: String) {
        map.remove(account)
    }

    override fun contains(account: String): Boolean = map.containsKey(account)

    override fun clearAll() {
        map.clear()
    }
}

/**
 * Reusable AES-256-GCM string codec (`Base64(12B IV || ciphertext || 16B tag)`) decoupled from
 * `AndroidKeyStore` so both on-device Keystore and JVM unit tests exercise identical cryptography.
 */
class AesGcmCredentialCipher(
    private val keyProvider: () -> SecretKey
) {
    fun encrypt(plaintext: String, associatedData: String = ""): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        if (associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        }
        val iv = cipher.iv
        require(iv.size == IV_LENGTH) { "Unexpected GCM IV size: ${iv.size}" }
        val ciphertextAndTag = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(iv.size + ciphertextAndTag.size)
        System.arraycopy(iv, 0, packed, 0, iv.size)
        System.arraycopy(ciphertextAndTag, 0, packed, iv.size, ciphertextAndTag.size)
        return Base64.getEncoder().encodeToString(packed)
    }

    fun decrypt(encodedEnvelope: String, associatedData: String = ""): String {
        val packed = Base64.getDecoder().decode(encodedEnvelope)
        require(packed.size > IV_LENGTH + TAG_LENGTH) { "Encrypted credential payload truncated" }
        val iv = packed.copyOfRange(0, IV_LENGTH)
        val ciphertextAndTag = packed.copyOfRange(IV_LENGTH, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
        if (associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(Charsets.UTF_8))
        }
        return cipher.doFinal(ciphertextAndTag).toString(Charsets.UTF_8)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH = 16
        private const val TAG_BITS = TAG_LENGTH * 8

        /**
         * Creates an ephemeral software AES-256 key cipher for pure JVM tests (no AndroidKeyStore required).
         */
        fun forJvmTesting(): AesGcmCredentialCipher {
            val keyGen = KeyGenerator.getInstance("AES")
            keyGen.init(256, SecureRandom())
            val key = keyGen.generateKey()
            return AesGcmCredentialCipher { key }
        }
    }
}

/**
 * Pure Android Keystore (`AES/GCM/NoPadding`, hardware-backed where available) credential vault
 * with ZERO GMS and ZERO deprecated `androidx.security:security-crypto` dependencies.
 *
 * Stores `Base64(IV || AES-GCM ciphertext || 16B tag)` in private [SharedPreferences],
 * binding each entry's account key as GCM AAD so ciphertexts cannot be swapped across accounts.
 */
class AndroidKeystoreCredentialStore private constructor(
    private val prefs: SharedPreferences,
    private val cipher: AesGcmCredentialCipher,
    private val onResetKeystoreAlias: (() -> Unit)? = null
) : CredentialStore {

    constructor(
        context: Context,
        prefsName: String = DEFAULT_PREFS_NAME,
        keyAlias: String = DEFAULT_KEY_ALIAS
    ) : this(
        prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
        cipher = AesGcmCredentialCipher { getOrCreateKeystoreKey(keyAlias) },
        onResetKeystoreAlias = { deleteKeystoreKey(keyAlias) }
    )

    override fun get(account: String): String? {
        val encoded = prefs.getString(account, null) ?: return null
        return runCatching { cipher.decrypt(encoded, associatedData = account) }
            .onFailure {
                // Remove undecryptable entry (e.g. after OS restore or invalidated Keystore alias)
                prefs.edit().remove(account).apply()
            }
            .getOrNull()
    }

    override fun set(account: String, secret: String) {
        if (secret.isEmpty()) {
            remove(account)
            return
        }
        val encoded = try {
            cipher.encrypt(secret, associatedData = account)
        } catch (err: java.security.GeneralSecurityException) {
            val reset = onResetKeystoreAlias ?: throw err
            reset()
            prefs.edit().clear().apply()
            cipher.encrypt(secret, associatedData = account)
        }
        prefs.edit().putString(account, encoded).apply()
    }

    override fun remove(account: String) {
        prefs.edit().remove(account).apply()
    }

    override fun contains(account: String): Boolean = prefs.contains(account)

    override fun clearAll() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "guanye_keystore_credentials_v1"
        const val DEFAULT_KEY_ALIAS = "com.novelreader.app.credentials.aes256gcm.v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"

        internal fun forTestingWithReset(
            prefs: SharedPreferences,
            cipher: AesGcmCredentialCipher,
            onResetKeystoreAlias: () -> Unit
        ): AndroidKeystoreCredentialStore = AndroidKeystoreCredentialStore(prefs, cipher, onResetKeystoreAlias)

        private fun deleteKeystoreKey(alias: String) {
            runCatching {
                val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (keyStore.containsAlias(alias)) {
                    keyStore.deleteEntry(alias)
                }
            }
        }

        private fun getOrCreateKeystoreKey(alias: String): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }

            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(spec)
            return generator.generateKey()
        }

        internal fun createForTesting(
            prefs: SharedPreferences,
            cipher: AesGcmCredentialCipher = AesGcmCredentialCipher.forJvmTesting()
        ): AndroidKeystoreCredentialStore = AndroidKeystoreCredentialStore(prefs, cipher)
    }
}
