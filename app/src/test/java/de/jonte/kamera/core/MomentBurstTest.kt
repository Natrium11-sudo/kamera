package de.jonte.kamera.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MomentBurstTest {

    @Test
    fun `burst keeps capturing until 3 seconds are over`() {
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(0L, 0))
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(1500L, 5))
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(2999L, 8))
        assertEquals(MomentBurst.Step.STOP, MomentBurst.nextStep(3000L, 8))
    }

    @Test
    fun `burst captures at least the minimum frame count even when slow`() {
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(5000L, 0))
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(5000L, MomentBurst.MIN_FRAMES - 1))
        assertEquals(MomentBurst.Step.STOP, MomentBurst.nextStep(5000L, MomentBurst.MIN_FRAMES))
    }

    @Test
    fun `burst stops at the maximum frame count`() {
        assertEquals(MomentBurst.Step.STOP, MomentBurst.nextStep(100L, MomentBurst.MAX_FRAMES))
        assertEquals(MomentBurst.Step.CAPTURE, MomentBurst.nextStep(100L, MomentBurst.MAX_FRAMES - 1))
    }

    @Test
    fun `newest frame is selected first`() {
        assertEquals(0, MomentBurst.initialSelection(0))
        assertEquals(0, MomentBurst.initialSelection(1))
        assertEquals(8, MomentBurst.initialSelection(9))
    }

    @Test
    fun `selection label is one based`() {
        assertEquals("0/0", MomentBurst.selectionLabel(0, 0))
        assertEquals("1/9", MomentBurst.selectionLabel(0, 9))
        assertEquals("9/9", MomentBurst.selectionLabel(8, 9))
        assertEquals("9/9", MomentBurst.selectionLabel(99, 9))
    }
}
