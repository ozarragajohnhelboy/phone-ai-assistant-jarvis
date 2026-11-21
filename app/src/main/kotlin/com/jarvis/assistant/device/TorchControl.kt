package com.jarvis.assistant.device

import android.Manifest
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.jarvis.assistant.platform.FeaturePermissions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TorchControl @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Volatile private var on = false

    fun apply(enable: Boolean): String {
        if (!FeaturePermissions.granted(context, Manifest.permission.CAMERA)) {
            return "I need camera permission for the flashlight. Open Jarvis and tap ARM LISTENER to grant it."
        }
        val cameras = context.getSystemService(CameraManager::class.java)
            ?: return "No camera manager on this phone."
        val id = torchCameraId(cameras) ?: return "This phone has no flashlight."
        return try {
            cameras.setTorchMode(id, enable)
            on = enable
            if (enable) "Flashlight on." else "Flashlight off."
        } catch (_: Exception) {
            "I couldn't switch the flashlight."
        }
    }

    private fun torchCameraId(cameras: CameraManager): String? {
        return cameras.cameraIdList.firstOrNull { id ->
            val chars = cameras.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }
}
