package de.jonte.kamera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualControlsTest {

    @Test
    fun `iso steps are sorted, unique and stay inside the device range`() {
        val range = 50..12800
        val steps = ManualControls.isoSteps(range)
        assertEquals(steps.sorted(), steps)
        assertEquals(steps.distinct(), steps)
        assertTrue(steps.all { it in range })
        assertEquals(50, steps.first())
        assertEquals(12800, steps.last())
    }

    @Test
    fun `iso steps handle a single value range`() {
        assertEquals(listOf(400), ManualControls.isoSteps(400..400))
    }

    @Test
    fun `shutter steps are sorted and inside the device range`() {
        val range = 100_000L..1_000_000_000L
        val steps = ManualControls.shutterSteps(range)
        assertEquals(steps.sorted(), steps)
        assertTrue(steps.all { it in range })
        assertEquals(100_000L, steps.first())
        assertEquals(1_000_000_000L, steps.last())
    }

    @Test
    fun `progress to index clamps`() {
        assertEquals(0, ManualControls.progressToIndex(-1f, 10))
        assertEquals(9, ManualControls.progressToIndex(2f, 10))
        assertEquals(5, ManualControls.progressToIndex(0.5f, 11))
        assertEquals(0, ManualControls.progressToIndex(0.5f, 1))
    }

    @Test
    fun `index to progress is the inverse of progress to index`() {
        for (i in 0 until 11) {
            val p = ManualControls.indexToProgress(i, 11)
            assertEquals(i, ManualControls.progressToIndex(p, 11))
        }
    }

    @Test
    fun `focus progress zero is infinity and one is closest distance`() {
        val max = 10f
        assertEquals(0f, ManualControls.focusProgressToDiopters(0f, max), 0.0001f)
        assertEquals(max, ManualControls.focusProgressToDiopters(1f, max), 0.0001f)
        assertEquals(0f, ManualControls.focusProgressToDiopters(0.5f, 0f), 0.0001f)
        // monotonic
        var last = -1f
        for (i in 0..10) {
            val d = ManualControls.focusProgressToDiopters(i / 10f, max)
            assertTrue(d >= last)
            last = d
        }
    }

    @Test
    fun `focus progress and diopters convert back and forth`() {
        val max = 8f
        for (i in 0..10) {
            val p = i / 10f
            val d = ManualControls.focusProgressToDiopters(p, max)
            assertEquals(p, ManualControls.dioptersToFocusProgress(d, max), 0.0001f)
        }
    }

    @Test
    fun `shutter formatting covers fractions and whole seconds`() {
        assertEquals("1/1000 s", ManualControls.formatShutter(1_000_000L))
        assertEquals("1/60 s", ManualControls.formatShutter(16_666_667L))
        assertEquals("1 s", ManualControls.formatShutter(1_000_000_000L))
        assertEquals("2 s", ManualControls.formatShutter(2_000_000_000L))
        assertEquals("0 s", ManualControls.formatShutter(0L))
    }

    @Test
    fun `focus formatting shows infinity, meters and centimeters`() {
        assertEquals("∞", ManualControls.formatFocus(0f))
        assertEquals("1.0 m", ManualControls.formatFocus(1f))
        assertEquals("50 cm", ManualControls.formatFocus(2f))
        assertEquals("ISO 3200", ManualControls.formatIso(3200))
    }
}
