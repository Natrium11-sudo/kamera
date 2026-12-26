package de.jonte.kamera.core

/** Luma histogram, counts per brightness bin (0 = black, bins-1 = white). */
data class Histogram(val bins: IntArray, val peak: Int) {
    val normalized: FloatArray get() = FloatArray(bins.size) { if (peak <= 0) 0f else bins[it].toFloat() / peak }

    override fun equals(other: Any?): Boolean = other is Histogram && bins.contentEquals(other.bins) && peak == other.peak
    override fun hashCode(): Int = 31 * bins.contentHashCode() + peak
}

object HistogramCalculator {
    const val DEFAULT_BINS = 64

    /**
     * Builds a histogram from the Y plane of a YUV_420_888 image.
     * [sampleStep] skips pixels to keep the work small on every frame.
     */
    fun compute(
        y: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        bins: Int = DEFAULT_BINS,
        sampleStep: Int = 2,
    ): Histogram {
        require(bins > 0)
        val step = sampleStep.coerceAtLeast(1)
        val counts = IntArray(bins)
        var index = 0
        var row = 0
        while (row < height) {
            val rowStart = row * rowStride
            var col = 0
            while (col < width) {
                val offset = rowStart + col * pixelStride
                if (offset < y.size) {
                    val luma = y[offset].toInt() and 0xFF
                    val bin = (luma * bins / 256).coerceIn(0, bins - 1)
                    counts[bin]++
                }
                col += step
            }
            row += step
        }
        var peak = 0
        for (i in 0 until bins) if (counts[i] > peak) peak = counts[i]
        return Histogram(counts, peak)
    }
}
