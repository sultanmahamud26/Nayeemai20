package com.nayeem.aiagent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.nayeem.aiagent.ai.AIProviderType

/**
 * Stores each user's own API keys locally on-device, encrypted via the
 * Android Keystore (EncryptedSharedPreferences). Keys are NEVER sent
 * anywhere except directly to the corresponding AI provider's official API
 * endpoint, and never leave the device otherwise - no backend/server of ours
 * is involved.
 */
class SecureSettings private constructor(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        prefs = EncryptedSharedPreferences.create(
            context,
            "nayeem_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun saveApiKey(provider: AIProviderType, apiKey: String) {
        prefs.edit().putString(keyFor(provider), apiKey).apply()
    }

    fun getApiKey(provider: AIProviderType): String? = prefs.getString(keyFor(provider), null)

    fun clearApiKey(provider: AIProviderType) {
        prefs.edit().remove(keyFor(provider)).apply()
    }

    fun setActiveProvider(provider: AIProviderType) {
        prefs.edit().putString(ACTIVE_PROVIDER_KEY, provider.name).apply()
    }

    fun getActiveProvider(): AIProviderType? =
        prefs.getString(ACTIVE_PROVIDER_KEY, null)?.let {
            try { AIProviderType.valueOf(it) } catch (e: Exception) { null }
        }

    fun setRequireConfirmationForSensitive(enabled: Boolean) {
        prefs.edit().putBoolean(CONFIRM_SENSITIVE_KEY, enabled).apply()
    }

    fun getRequireConfirmationForSensitive(): Boolean =
        prefs.getBoolean(CONFIRM_SENSITIVE_KEY, true) // default ON, safer

    private fun keyFor(provider: AIProviderType) = "api_key_${provider.name}"

    companion object {
        private const val ACTIVE_PROVIDER_KEY = "active_provider"
        private const val CONFIRM_SENSITIVE_KEY = "confirm_sensitive"

        @Volatile private var instance: SecureSettings? = null

        fun getInstance(context: Context): SecureSettings =
            instance ?: synchronized(this) {
                instance ?: SecureSettings(context.applicationContext).also { instance = it }
            }
    }
}
