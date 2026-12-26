package de.jonte.kamera.core

/**
 * Small boolean grid that marks sharp edges in the frame. Drawn as bright pixels over the preview.
 */
data class PeakingFrame(val width: Int, val height: Int, val mask: BooleanArray) {
    fun isEdge(x: Int, y: Int): Boolean =
        x in 0 until width && y in 0 until height && mask[y * width + x]

    override fun equals(other: Any?): Boolean =
        other is PeakingFrame && width == other.width && height == other.height && mask.contentEquals(other.mask)

    override fun hashCode(): Int = (width * 31 + height) * 31 + mask.contentHashCode()
}

object FocusPeaking {
    const val DEFAULT_THRESHOLD = 48
    const val OUT_WIDTH = 80
    const val OUT_HEIGHT = 60

    /**
     * Downsamples the luma plane to [outWidth] x [outHeight] and runs a Sobel filter.
     * Pixels whose gradient is above [threshold] count as "in focus".
     */
    fun detect(
        y: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        threshold: Int = DEFAULT_THRESHOLD,
        outWidth: Int = OUT_WIDTH,
        outHeight: Int = OUT_HEIGHT,
    ): PeakingFrame {
        val w = outWidth.coerceAtLeast(3)
        val h = outHeight.coerceAtLeast(3)
        val grid = IntArray(w * h)
        for (oy in 0 until h) {
            val sy = (oy * height / h).coerceIn(0, height - 1)
            val rowStart = sy * rowStride
            for (ox in 0 until w) {
                val sx = (ox * width / w).coerceIn(0, width - 1)
                val offset = rowStart + sx * pixelStride
                grid[oy * w + ox] = if (offset < y.size) y[offset].toInt() and 0xFF else 0
            }
        }
        val mask = BooleanArray(w * h)
        for (oy in 1 until h - 1) {
            for (ox in 1 until w - 1) {
                val i = oy * w + ox
                val tl = grid[i - w - 1]
                val tc = grid[i - w]
                val tr = grid[i - w + 1]
                val ml = grid[i - 1]
                val mr = grid[i + 1]
                val bl = grid[i + w - 1]
                val bc = grid[i + w]
                val br = grid[i + w + 1]
                val gx = (tr + 2 * mr + br) - (tl + 2 * ml + bl)
                val gy = (bl + 2 * bc + br) - (tl + 2 * tc + tr)
                val magnitude = kotlin.math.abs(gx) + kotlin.math.abs(gy)
                mask[i] = magnitude > threshold
            }
        }
        return PeakingFrame(w, h, mask)
    }
}
