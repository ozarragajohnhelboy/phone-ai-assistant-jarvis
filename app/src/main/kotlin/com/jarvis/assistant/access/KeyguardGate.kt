package com.jarvis.assistant.access

import android.app.KeyguardManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay

sealed interface KeyguardPrepare {
    data object Ready : KeyguardPrepare
    data object NeedsUserUnlock : KeyguardPrepare
    data object NeedsAccessibility : KeyguardPrepare
    data object SwipeFailed : KeyguardPrepare
}

/** Wakes an insecure lock. Never types a PIN, pattern, or password. */
@Singleton
class KeyguardGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
    private val waker: ScreenWaker,
) {
    fun isSecurelyLocked(): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked && km.isKeyguardSecure
    }

    fun isLocked(): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked
    }

    suspend fun prepareForControl(): KeyguardPrepare {
        val km = context.getSystemService(KeyguardManager::class.java)
            ?: return KeyguardPrepare.Ready
        if (!km.isKeyguardLocked) return KeyguardPrepare.Ready
        if (hub.service == null) return KeyguardPrepare.NeedsAccessibility
        if (km.isKeyguardSecure) {
            waker.wakeAndDismissInsecure()
            return KeyguardPrepare.NeedsUserUnlock
        }
        waker.wakeAndDismissInsecure()
        delay(350)
        if (!km.isKeyguardLocked) return KeyguardPrepare.Ready
        val swiped = hub.service?.swipeUp() == true
        delay(450)
        return when {
            !km.isKeyguardLocked -> KeyguardPrepare.Ready
            swiped -> KeyguardPrepare.Ready
            else -> KeyguardPrepare.SwipeFailed
        }
    }
}
