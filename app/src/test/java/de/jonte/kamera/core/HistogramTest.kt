package de.jonte.kamera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistogramTest {

    @Test
    fun `black image lands in first bin`() {
        val y = ByteArray(16 * 16)
        val hist = HistogramCalculator.compute(y, 16, 16, rowStride = 16, pixelStride = 1, sampleStep = 1)
        assertEquals(16 * 16, hist.bins.sum())
        assertEquals(16 * 16, hist.bins.first())
        assertEquals(0, hist.bins.last())
        assertEquals(16 * 16, hist.peak)
    }

    @Test
    fun `white image lands in last bin`() {
        val y = ByteArray(16 * 16) { 0xFF.toByte() }
        val hist = HistogramCalculator.compute(y, 16, 16, rowStride = 16, pixelStride = 1, sampleStep = 1)
        assertEquals(16 * 16, hist.bins.last())
    }

    @Test
    fun `normalized values are between zero and one and peak is one`() {
        val y = ByteArray(20 * 10) { i -> ((i % 256)).toByte() }
        val hist = HistogramCalculator.compute(y, 20, 10, rowStride = 20, pixelStride = 1, sampleStep = 1)
        val norm = hist.normalized
        assertEquals(HistogramCalculator.DEFAULT_BINS, norm.size)
        assertTrue(norm.all { it in 0f..1f })
        assertEquals(1f, norm.max(), 0.0001f)
    }

    @Test
    fun `row stride and pixel stride are respected`() {
        // 4x2 image with row stride 8 and pixel stride 2: only every second byte is luma
        val y = ByteArray(16)
        // Use a mid gray value (128) in the sampled positions -> bin 32 of 64
        for (row in 0 until 2) {
            for (col in 0 until 4) {
                y[row * 8 + col * 2] = 128.toByte()
            }
        }
        val hist = HistogramCalculator.compute(y, 4, 2, rowStride = 8, pixelStride = 2, sampleStep = 1)
        assertEquals(8, hist.bins.sum())
        assertEquals(8, hist.bins[128 * 64 / 256])
    }
}
