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
    val shizukuAvailable: Boolean = false,
    val isScreenCaptureRunning: Boolean = false,
    val modelDownloadStatus: String = "Idle",
    val modelDownloadProgress: Float = 0f,
    val statusBanner: String? = null
)
