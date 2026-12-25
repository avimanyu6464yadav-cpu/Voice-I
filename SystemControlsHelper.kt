package com.example.voicecontrol

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings

object SystemControlsHelper {

    private var torchEnabled = false

    fun adjustVolume(context: Context, up: Boolean): String {
        val audio = context.getSystemService(AudioManager::class.java) ?: return "Audio unavailable"
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (up) "Volume up" else "Volume down"
    }

    fun setBrightness(context: Context, percent: Int): String {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return "Allow Modify System Settings first"
        }
        val clamped = percent.coerceIn(5, 100)
        val value = (clamped / 100f * 255f).toInt()
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
        return "Brightness $clamped percent"
    }

    fun setTorch(context: Context, enable: Boolean): String {
        val cameraManager = context.getSystemService(CameraManager::class.java) ?: return "Torch unavailable"
        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "No flash found"
        return try {
            cameraManager.setTorchMode(cameraId, enable)
            torchEnabled = enable
            if (enable) "Torch on" else "Torch off"
        } catch (_: Exception) {
            "Torch failed"
        }
    }

    fun toggleTorch(context: Context): String = setTorch(context, !torchEnabled)

    fun openWifiSettings(context: Context): String {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        context.startActivity(intent)
        return "Opening Wi-Fi settings"
    }
}
