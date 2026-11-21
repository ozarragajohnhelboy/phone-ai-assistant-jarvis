package com.jarvis.assistant.access

import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Turns the screen on and dismisses an insecure keyguard. Never types a PIN.
 */
@Singleton
class ScreenWaker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    private val lock = Any()
    private var pending: CompletableDeferred<Boolean>? = null

    fun complete(ok: Boolean) {
        synchronized(lock) {
            pending?.takeIf { !it.isCompleted }?.complete(ok)
            pending = null
        }
    }

    suspend fun wakeAndDismissInsecure(): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        synchronized(lock) {
            pending?.cancel()
            pending = deferred
        }
        val starter = hub.service ?: run {
            complete(false)
            return false
        }
        val intent = Intent(context, ScreenWakeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        val launched = try {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
            true
        } catch (_: Exception) {
            false
        }
        if (!launched) {
            complete(false)
            return false
        }
        return withTimeoutOrNull(TIMEOUT_MS) { deferred.await() } ?: false
    }

    private companion object {
        const val TIMEOUT_MS = 2_800L
    }
}
