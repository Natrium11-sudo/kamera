package de.jonte.kamera.core

import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure math for the Pro sliders: ISO, shutter time and manual focus.
 * Values are always clamped to what the device reports.
 */
object ManualControls {
    private const val ISO_STEPS = 24
    private const val SHUTTER_STEPS = 26

    fun isoSteps(isoRange: IntRange, steps: Int = ISO_STEPS): List<Int> {
        val min = isoRange.first.coerceAtLeast(25)
        val max = isoRange.last.coerceAtLeast(min)
        if (max == min) return listOf(min)
        val count = steps.coerceAtLeast(2)
        return (0 until count).map { i ->
            val factor = (max.toDouble() / min).pow(i.toDouble() / (count - 1))
            (min * factor).roundToInt().coerceIn(min, max)
        }.distinct()
    }

    fun shutterSteps(exposureRangeNs: LongRange, steps: Int = SHUTTER_STEPS): List<Long> {
        val min = exposureRangeNs.first.coerceAtLeast(1L)
        val max = exposureRangeNs.last.coerceAtLeast(min)
        if (max == min) return listOf(min)
        val count = steps.coerceAtLeast(2)
        return (0 until count).map { i ->
            val factor = (max.toDouble() / min).pow(i.toDouble() / (count - 1))
            roundNice(min * factor, min, max)
        }.distinct().sorted()
    }

    private fun roundNice(value: Double, min: Long, max: Long): Long {
        if (value >= 1_000_000.0) {
            // Round to whole milliseconds above 1 ms
            val rounded = (value / 1000.0).roundToInt() * 1000L
            return rounded.coerceIn(min, max)
        }
        return value.roundToInt().toLong().coerceIn(min, max)
    }

    fun progressToIndex(progress: Float, size: Int): Int {
        if (size <= 1) return 0
        return (progress.coerceIn(0f, 1f) * (size - 1)).roundToInt().coerceIn(0, size - 1)
    }

    fun indexToProgress(index: Int, size: Int): Float {
        if (size <= 1) return 0f
        return (index.coerceIn(0, size - 1)).toFloat() / (size - 1)
    }

    /** 0 = infinity (far), 1 = closest focus distance of the lens. */
    fun focusProgressToDiopters(progress: Float, maxDiopters: Float): Float {
        if (maxDiopters <= 0f) return 0f
        return maxDiopters * progress.coerceIn(0f, 1f).pow(2)
    }

    fun dioptersToFocusProgress(diopters: Float, maxDiopters: Float): Float {
        if (maxDiopters <= 0f) return 0f
        return sqrt((diopters / maxDiopters).coerceIn(0f, 1f))
    }

    fun formatIso(iso: Int): String = "ISO $iso"

    fun formatShutter(ns: Long): String {
        if (ns <= 0L) return "0 s"
        return if (ns >= 1_000_000_000L) {
            val seconds = ns / 1_000_000_000.0
            val text = if (seconds == seconds.toLong().toDouble()) seconds.toLong().toString()
            else String.format(Locale.US, "%.1f", seconds)
            "$text s"
        } else {
            val denominator = (1_000_000_000.0 / ns).roundToInt().coerceAtLeast(1)
            "1/$denominator s"
        }
    }

    fun formatFocus(diopters: Float): String {
        if (diopters <= 0.01f) return "∞"
        val meters = 1f / diopters
        return if (meters >= 1f) String.format(Locale.US, "%.1f m", meters)
        else String.format(Locale.US, "%.0f cm", meters * 100f)
    }
}
