package com.jarvis.assistant.access

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Transient screen-on trampoline. Does not accept PIN, pattern, or password. */
@AndroidEntryPoint
class ScreenWakeActivity : ComponentActivity() {

    @Inject lateinit var waker: ScreenWaker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isKeyguardLocked) {
            waker.complete(true)
            finish()
            return
        }
        if (km.isKeyguardSecure) {
            waker.complete(false)
            finish()
            return
        }
        km.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    waker.complete(true)
                    finish()
                }

                override fun onDismissCancelled() {
                    waker.complete(false)
                    finish()
                }

                override fun onDismissError() {
                    waker.complete(false)
                    finish()
                }
            },
        )
    }
}
