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

/** Swipe-dismisses an insecure lock. Never types a PIN, pattern, or password. */
@Singleton
class KeyguardGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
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
        if (km.isKeyguardSecure) return KeyguardPrepare.NeedsUserUnlock
        val access = hub.service ?: return KeyguardPrepare.NeedsAccessibility
        val swiped = access.swipeUp()
        delay(450)
        return when {
            !km.isKeyguardLocked -> KeyguardPrepare.Ready
            swiped -> KeyguardPrepare.Ready
            else -> KeyguardPrepare.SwipeFailed
        }
    }
}
