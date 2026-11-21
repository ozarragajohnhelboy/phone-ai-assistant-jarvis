package com.jarvis.assistant.device

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.jarvis.assistant.access.AccessibilityHub
import com.jarvis.assistant.platform.FeaturePermissions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class RadioControl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val hub: AccessibilityHub,
) {
    suspend fun wifi(on: Boolean?): String {
        val wifi = context.getSystemService(WifiManager::class.java)
        val enabled = wifi?.isWifiEnabled == true
        if (on == null) return if (enabled) "Wi-Fi is on." else "Wi-Fi is off."
        if (enabled == on) return if (on) "Wi-Fi is already on." else "Wi-Fi is already off."
        openPanel(Settings.Panel.ACTION_WIFI)
        return "Opening Wi-Fi controls. Toggle it there. Android does not let apps switch Wi-Fi directly."
    }

    suspend fun bluetooth(on: Boolean?): String {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return "No Bluetooth on this phone."
        if (Build.VERSION.SDK_INT >= 31 &&
            !FeaturePermissions.granted(context, Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            return "I need Bluetooth permission. Open Jarvis and tap ARM LISTENER to grant it."
        }
        val enabled = try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            return "Bluetooth permission was denied."
        }
        if (on == null) return if (enabled) "Bluetooth is on." else "Bluetooth is off."
        if (enabled == on) return if (on) "Bluetooth is already on." else "Bluetooth is already off."
        @Suppress("DEPRECATION")
        val toggled = try {
            if (on) adapter.enable() else adapter.disable()
        } catch (_: SecurityException) {
            false
        }
        if (toggled) return if (on) "Turning Bluetooth on." else "Turning Bluetooth off."
        openPanel(Settings.ACTION_BLUETOOTH_SETTINGS)
        return "Opening Bluetooth settings. Toggle it there."
    }

    private suspend fun openPanel(action: String) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val starter = hub.service ?: return
        runCatching {
            withContext(Dispatchers.Main) { starter.startActivity(intent) }
        }
    }
}
