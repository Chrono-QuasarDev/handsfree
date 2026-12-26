package com.handsfree.data.db

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Generates and protects a 32-byte random SQLCipher passphrase using an AES-256-GCM
 * Android Keystore master key (modeled on Flowpayup).
 *
 * IMPORTANT: Do NOT zero the returned ByteArray before handing it to
 * `SupportOpenHelperFactory`, because Room opens the database lazily and holds a reference to it.
 */
object DatabaseKeyManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "handsfree_db_master_key"
    private const val PREFS_NAME = "handsfree_db_key_prefs"
    private const val KEY_WRAPPED_PASSPHRASE = "wrapped_passphrase"
    private const val KEY_IV = "wrapped_passphrase_iv"
    private const val PASSPHRASE_BYTES = 32
    private const val GCM_TAG_BITS = 128

    fun getOrCreatePassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val wrappedB64 = prefs.getString(KEY_WRAPPED_PASSPHRASE, null)
        val ivB64 = prefs.getString(KEY_IV, null)

        if (!wrappedB64.isNullOrBlank() && !ivB64.isNullOrBlank()) {
            try {
                val masterKey = getOrCreateMasterKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val iv = Base64.decode(ivB64, Base64.NO_WRAP)
                cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                return cipher.doFinal(Base64.decode(wrappedB64, Base64.NO_WRAP))
            } catch (_: Exception) {
                // Keystore entry invalidated or ciphertext corrupted: wipe and recreate below.
                resetKeyAndDatabase(context, HandsfreeDatabase.DB_NAME)
            }
        }

        val passphrase = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        val masterKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val encrypted = cipher.doFinal(passphrase)

        prefs.edit()
            .putString(KEY_WRAPPED_PASSPHRASE, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()

        return passphrase
    }

    fun resetKeyAndDatabase(context: Context, dbName: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(MASTER_KEY_ALIAS)) {
                ks.deleteEntry(MASTER_KEY_ALIAS)
            }
        }
        runCatching { context.deleteDatabase(dbName) }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
