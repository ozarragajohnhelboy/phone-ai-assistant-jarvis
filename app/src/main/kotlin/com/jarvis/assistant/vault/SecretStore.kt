package com.jarvis.assistant.vault

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runtime source of truth is EncryptedSharedPreferences (Android Keystore).
 * A gitignored secrets.properties / OPENAI_API_KEY env can seed an empty store at build time.
 * Never log these values.
 */
@Singleton
class SecretStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs: SharedPreferences? = runCatching {
        val alias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            FILE_NAME,
            alias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrNull()

    fun openAiKey(): String? {
        val value = prefs?.getString(KEY_OPENAI, null)?.trim().orEmpty()
        return value.takeIf { it.length >= MIN_KEY_LENGTH }
    }

    fun hasOpenAiKey(): Boolean = openAiKey() != null

    fun importEmbeddedIfEmpty(embedded: String) {
        if (hasOpenAiKey()) return
        val value = embedded.trim()
        if (value.length < MIN_KEY_LENGTH) return
        prefs?.edit()?.putString(KEY_OPENAI, value)?.apply()
    }

    private companion object {
        const val FILE_NAME = "jarvis_secrets"
        const val KEY_OPENAI = "openai_api_key"
        const val MIN_KEY_LENGTH = 20
    }
}
