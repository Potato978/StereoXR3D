package com.stereoxr.depth3d.core.model

data class TelemetryState(
    val renderFps: Float = 0f,
    val inferenceTimeMs: Float = 0f,
    val activeDelegateLabel: String = "CPU (Fallback)",
    val activeModelLabel: String = "Heuristic Fallback",
    val thermalStatusLabel: String = "Normal",
    val thermalLevel: Int = 0,
    val isExternalDisplayConnected: Boolean = false,
    val externalDisplayName: String = "None",
    val xrealUsbConnected: Boolean = false,
    val xrealUsbModelName: String = "Not detected",
    val xrealUsbStatus: String = "Hold brightness + on glasses for 3D SBS",
    val detectedFormatLabel: String = "2D → 3D AI",
    val videoAspectLabel: String = "Auto",
    val shizukuAvailable: Boolean = false,
    val isScreenCaptureRunning: Boolean = false,
    val modelDownloadStatus: String = "Idle",
    val modelDownloadProgress: Float = 0f,
    val statusBanner: String? = null
)
