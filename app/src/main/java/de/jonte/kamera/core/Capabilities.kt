package de.jonte.kamera.core

/**
 * What the current camera can do. Filled from Camera2 characteristics on a real device.
 * The defaults are the safe fallback for devices without the needed hardware.
 */
data class DeviceCapabilities(
    val hasCamera: Boolean = true,
    val hasFlash: Boolean = false,
    val supportsRaw: Boolean = false,
    val supportsManualExposure: Boolean = false,
    val supportsManualFocus: Boolean = false,
    val isoRange: IntRange = 100..3200,
    val exposureRangeNs: LongRange = 100_000L..1_000_000_000L,
    val minFocusDistance: Float = 0f,
    val maxZoomRatio: Float = 1f,
)
