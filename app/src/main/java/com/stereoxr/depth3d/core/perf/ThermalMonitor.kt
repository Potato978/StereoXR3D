package com.stereoxr.depth3d.core.perf

import android.content.Context
import android.os.Build
import android.os.PowerManager

data class ThermalSnapshot(
    val level: Int,
    val label: String
)

class ThermalMonitor(context: Context) {
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    fun currentStatus(): ThermalSnapshot {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || powerManager == null) {
            return ThermalSnapshot(level = 0, label = "Nominal")
        }
        return when (val status = powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> ThermalSnapshot(status, "Nominal")
            PowerManager.THERMAL_STATUS_LIGHT -> ThermalSnapshot(status, "Light")
            PowerManager.THERMAL_STATUS_MODERATE -> ThermalSnapshot(status, "Moderate")
            PowerManager.THERMAL_STATUS_SEVERE -> ThermalSnapshot(status, "Severe")
            PowerManager.THERMAL_STATUS_CRITICAL -> ThermalSnapshot(status, "Critical")
            PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalSnapshot(status, "Emergency")
            PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalSnapshot(status, "Shutdown")
            else -> ThermalSnapshot(status, "Unknown")
        }
    }
}
