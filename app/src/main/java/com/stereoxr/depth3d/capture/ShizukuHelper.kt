package com.stereoxr.depth3d.capture

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/**
 * Optional Shizuku helper used to detect running Shizuku/Sui service and request permission.
 * Gracefully degrades to standard MediaProjection when Shizuku is not installed or stopped.
 */
object ShizukuHelper {

    const val REQUEST_CODE_SHIZUKU = 4102

    fun isShizukuRunning(): Boolean {
        return runCatching {
            Shizuku.pingBinder()
        }.getOrDefault(false)
    }

    fun hasShizukuPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return runCatching {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)
    }

    fun requestPermissionIfNeeded() {
        if (!isShizukuRunning()) return
        runCatching {
            if (!Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED
            ) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        }
    }

    fun statusSummary(): String {
        return when {
            !isShizukuRunning() -> "Shizuku inactive (standard MediaProjection)"
            hasShizukuPermission() -> "Shizuku authorized (enhanced capture ready)"
            else -> "Shizuku running (permission pending)"
        }
    }
}
