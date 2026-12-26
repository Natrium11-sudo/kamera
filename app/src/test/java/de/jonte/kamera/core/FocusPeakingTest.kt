package de.jonte.kamera.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusPeakingTest {

    @Test
    fun `flat image has no sharp edges`() {
        val w = 40
        val h = 30
        val y = ByteArray(w * h) { 120.toByte() }
        val frame = FocusPeaking.detect(y, w, h, rowStride = w, pixelStride = 1, outWidth = 40, outHeight = 30)
        assertTrue(frame.mask.none { it })
    }

    @Test
    fun `sharp vertical edge is detected`() {
        val w = 40
        val h = 30
        val y = ByteArray(w * h)
        for (row in 0 until h) {
            for (col in 0 until w) {
                y[row * w + col] = if (col < 20) 40.toByte() else 210.toByte()
            }
        }
        val frame = FocusPeaking.detect(y, w, h, rowStride = w, pixelStride = 1, outWidth = 40, outHeight = 30)
        // Edge sits between column 19 and 20 -> detected at column 19 or 20 in the middle row
        val middle = 15
        assertTrue(frame.isEdge(19, middle) || frame.isEdge(20, middle))
        // Far away from the edge there is nothing
        assertFalse(frame.isEdge(5, middle))
        assertFalse(frame.isEdge(35, middle))
    }

    @Test
    fun `soft gradient stays below threshold`() {
        val w = 30
        val h = 30
        val y = ByteArray(w * h) { i -> ((i % w) * 3).toByte() }
        val frame = FocusPeaking.detect(y, w, h, rowStride = w, pixelStride = 1, threshold = 60, outWidth = 30, outHeight = 30)
        assertTrue(frame.mask.none { it })
    }

    @Test
    fun `out of bounds access returns false`() {
        val frame = FocusPeaking.detect(ByteArray(16), 4, 4, rowStride = 4, pixelStride = 1, outWidth = 4, outHeight = 4)
        assertFalse(frame.isEdge(-1, 0))
        assertFalse(frame.isEdge(4, 0))
        assertFalse(frame.isEdge(0, 4))
    }
}
