package de.jonte.kamera.core

/**
 * Timing rules for the Moment mode: capture continuously for about 3 seconds,
 * then let the user pick one frame.
 */
object MomentBurst {
    const val DURATION_MS = 3000L
    const val MIN_FRAMES = 4
    const val MAX_FRAMES = 12
    const val MIN_INTERVAL_MS = 60L

    enum class Step { CAPTURE, STOP }

    /**
     * [elapsedMs] time since the burst started, [frameCount] frames captured so far.
     */
    fun nextStep(elapsedMs: Long, frameCount: Int): Step {
        if (frameCount >= MAX_FRAMES) return Step.STOP
        if (elapsedMs >= DURATION_MS && frameCount >= MIN_FRAMES) return Step.STOP
        return Step.CAPTURE
    }

    /** Start with the newest frame selected. */
    fun initialSelection(frameCount: Int): Int = (frameCount - 1).coerceAtLeast(0)

    fun selectionLabel(selectedIndex: Int, frameCount: Int): String =
        if (frameCount <= 0) "0/0" else "${(selectedIndex + 1).coerceIn(1, frameCount)}/$frameCount"
}
