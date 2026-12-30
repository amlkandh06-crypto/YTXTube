package com.rawatube.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec






class SecureStore(context: Context, name: String) {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun put(key: String, value: String?) = write(key, value, blocking = false)

    /** Writes and waits for the disk, for sign-out and account-switch paths. */
    fun putBlocking(key: String, value: String?) = write(key, value, blocking = true)

    /**
     * A Keystore that refuses to encrypt used to throw straight out of here and take the
     * caller with it: Account.init() runs at startup, so a broken key meant the app closed
     * on every launch with no way back short of clearing its data. Now a failure deletes the
     * broken alias, forgets the cached key and tries once more; if that also fails the value
     * is dropped and logged, which costs a sign-in instead of the whole app.
     */
    private fun write(key: String, value: String?, blocking: Boolean) {
        if (value == null) {
            if (blocking) prefs.edit().remove(key).commit() else prefs.edit().remove(key).apply()
            return
        }
        val written = seal(key, value, blocking)
        if (written) return
        Log.w(TAG, "could not encrypt $key; resetting the keystore entry and retrying once")
        resetKey()
        if (seal(key, value, blocking)) return
        Log.w(TAG, "gave up writing $key: the keystore is unusable on this device")
    }

    private fun seal(key: String, value: String, blocking: Boolean): Boolean = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(sealed, Base64.NO_WRAP)
        if (blocking) prefs.edit().putString(key, encoded).commit() else prefs.edit().putString(key, encoded).apply()
        true
    }.getOrDefault(false)

    /** Drops the alias so the next write generates a fresh key instead of failing forever. */
    private fun resetKey() {
        cachedKey = null
        runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
        }.onFailure { Log.w(TAG, "could not delete the broken keystore entry", it) }
    }

    fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching {
            val sealed = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, sealed, 0, IV_BYTES))
            String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES), Charsets.UTF_8)
        }.getOrElse {
            // A tag failure usually means the Keystore entry changed under us. Forget the
            // cached key, drop the unreadable value, and (once) replace the alias itself so
            // every later read does not fail the same way.
            cachedKey = null
            prefs.edit().remove(key).apply()
            if (!recovered) {
                recovered = true
                resetKey()
            }
            null
        }
    }

    fun clear() {
        // Drop the cached key too, so a later write resolves the alias again instead of
        // reusing a key that may have been invalidated or rotated.
        cachedKey = null
        prefs.edit().clear().apply()
    }

    // Keystore.load() and getEntry() hit the keystore daemon, which is slow enough to
    // drop frames on the main thread. The key for an alias never changes, so resolve
    // it once and keep it.
    @Volatile private var cachedKey: SecretKey? = null

    /** True once a failed read has already replaced the alias, so it happens at most once. */
    @Volatile private var recovered = false

    private fun secretKey(): SecretKey {
        cachedKey?.let { return it }
        val resolved = resolveSecretKey()
        cachedKey = resolved
        return resolved
    }

    private fun resolveSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val TAG = "SecureStore"
        const val KEYSTORE = "AndroidKeyStore"
        // Legacy keystore alias, kept so existing signed-in sessions survive the rebrand.
    const val ALIAS = "flashtube_account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
