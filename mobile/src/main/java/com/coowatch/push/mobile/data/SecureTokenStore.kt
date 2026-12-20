package com.coowatch.push.mobile.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.coowatch.push.core.api.TokenStore

/**
 * Android Keystore-backed [TokenStore] implementation using [EncryptedSharedPreferences]
 * (AES-256-SIV keys + AES-256-GCM values).
 *
 * Fallback note: On rare devices or emulators where the Android Keystore is unavailable or
 * corrupted after backup restore, we fall back to an app-private, backup-excluded
 * `SharedPreferences` file (`coowatch_auth_fallback`) so the app does not crash on launch.
 * Production security relies on `backup_rules.xml` and `data_extraction_rules.xml` excluding
 * both preference files from cloud backup and device-to-device transfer.
 */
class SecureTokenStore(context: Context) : TokenStore {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences by lazy { createPreferences(appContext) }

    override fun getToken(): String? = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun getExpiresAt(): String? = prefs.getString(KEY_EXPIRES_AT, null)?.takeIf { it.isNotBlank() }

    override fun saveToken(token: String, expiresAt: String?) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .apply {
                if (expiresAt.isNullOrBlank()) {
                    remove(KEY_EXPIRES_AT)
                } else {
                    putString(KEY_EXPIRES_AT, expiresAt)
                }
            }
            .apply()
    }

    override fun clear() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    private fun createPreferences(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                ENCRYPTED_PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (t: Throwable) {
            Log.w(
                TAG,
                "EncryptedSharedPreferences unavailable; falling back to private unencrypted prefs",
                t,
            )
            context.getSharedPreferences(FALLBACK_PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    companion object {
        private const val TAG = "SecureTokenStore"
        const val ENCRYPTED_PREFS_NAME = "coowatch_secure_auth"
        const val FALLBACK_PREFS_NAME = "coowatch_auth_fallback"
        private const val KEY_TOKEN = "member_token"
        private const val KEY_EXPIRES_AT = "token_expires_at"
    }
}
