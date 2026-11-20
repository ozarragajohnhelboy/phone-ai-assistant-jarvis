package com.jarvis.assistant.access

import javax.inject.Inject
import javax.inject.Singleton

/** Holds the live accessibility service, if the user has enabled it. */
@Singleton
class AccessibilityHub @Inject constructor() {
    @Volatile
    var service: JarvisAccessibilityService? = null
        private set

    fun attach(service: JarvisAccessibilityService) {
        this.service = service
    }

    fun detach(service: JarvisAccessibilityService) {
        if (this.service === service) this.service = null
    }

    fun isConnected(): Boolean = service != null
}
