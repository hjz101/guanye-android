package com.novelreader.app.core.sync

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.InvalidKeyException
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class KeystoreRecoveryTest {

    @Test
    fun `AndroidKeystoreCredentialStore recovers from invalidated key and clears corrupted ciphertext`() {
        val prefs = FakeSharedPreferences()
        var brokenKey = true
        var resetCalls = 0
        val realKey: SecretKey = KeyGenerator.getInstance("AES").apply {
            init(256, SecureRandom())
        }.generateKey()

        val cipher = AesGcmCredentialCipher {
            if (brokenKey) throw InvalidKeyException("Simulated KeyPermanentlyInvalidatedException")
            realKey
        }
        val store = AndroidKeystoreCredentialStore.forTestingWithReset(
            prefs = prefs,
            cipher = cipher,
            onResetKeystoreAlias = {
                resetCalls += 1
                brokenKey = false
            }
        )

        store.set(CredentialAccount.WEBDAV_PASSWORD, "s3cr3t-pass")
        assertEquals(1, resetCalls)
        assertEquals("s3cr3t-pass", store.get(CredentialAccount.WEBDAV_PASSWORD))

        // Corrupt stored ciphertext and ensure get() returns null and removes the broken entry
        prefs.edit().putString(CredentialAccount.WEBDAV_PASSWORD.key, "not-valid-base64!!!").apply()
        assertTrue(store.contains(CredentialAccount.WEBDAV_PASSWORD))
        assertNull(store.get(CredentialAccount.WEBDAV_PASSWORD))
        assertFalse(store.contains(CredentialAccount.WEBDAV_PASSWORD))
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) data[key] = value
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = this
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = this
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = this
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = this
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) data.remove(key)
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                data.clear()
                return this
            }
            override fun commit(): Boolean = true
            override fun apply() = Unit
        }
    }
}
