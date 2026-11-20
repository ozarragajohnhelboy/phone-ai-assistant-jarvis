package com.jarvis.assistant

import android.app.Application
import com.jarvis.assistant.vault.SecretStore
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class JarvisApp : Application() {

    @Inject lateinit var secrets: SecretStore

    override fun onCreate() {
        super.onCreate()
        secrets.importEmbeddedIfEmpty(BuildConfig.OPENAI_API_KEY)
    }
}
