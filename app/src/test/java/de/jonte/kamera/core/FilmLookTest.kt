package de.jonte.kamera.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmLookTest {

    private val identity = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    @Test
    fun `every look has a valid 4x5 matrix`() {
        FilmLook.entries.forEach { look ->
            assertEquals("matrix size of ${look.name}", 20, look.matrixValues().size)
            assertTrue("grain of ${look.name}", look.grain >= 0f)
            assertTrue("vignette of ${look.name}", look.vignette in 0f..1f)
        }
    }

    @Test
    fun `standard look is neutral`() {
        assertArrayEquals(identity, FilmLook.STANDARD.matrixValues(), 0.0001f)
        assertFalse(FilmLook.STANDARD.needsPostProcessing)
        assertEquals(0f, FilmLook.STANDARD.grain)
        assertEquals(0f, FilmLook.STANDARD.vignette)
    }

    @Test
    fun `mono look removes colour`() {
        val m = FilmLook.MONO.matrixValues()
        // red, green and blue rows are identical -> output is grey
        for (i in 0 until 5) {
            assertEquals(m[i], m[5 + i], 0.0001f)
            assertEquals(m[i], m[10 + i], 0.0001f)
        }
        // luminance weights add up to 1
        assertEquals(1f, m[0] + m[1] + m[2], 0.001f)
    }

    @Test
    fun `ccd look is warm with grain and vignette`() {
        val ccd = FilmLook.CCD
        assertTrue(ccd.grain > 0f)
        assertTrue(ccd.vignette > 0f)
        val m = ccd.matrixValues()
        // red gain is higher than blue gain -> warm
        assertTrue(m[0] > m[12])
        assertEquals(FilmLook.CCD, FilmLook.RETRO)
    }

    @Test
    fun `matrix copies are independent`() {
        val copy = FilmLook.WARM.matrixValues()
        copy[0] = 99f
        assertTrue(FilmLook.WARM.matrixValues()[0] != 99f)
    }

    @Test
    fun `look ids round trip and unknown falls back to standard`() {
        FilmLook.entries.forEach { look ->
            assertEquals(look, FilmLook.fromId(look.id))
        }
        assertEquals(FilmLook.STANDARD, FilmLook.fromId("does-not-exist"))
        assertEquals(FilmLook.STANDARD, FilmLook.fromId(null))
    }

    @Test
    fun `all looks except standard need processing`() {
        assertTrue(FilmLook.FUJI.needsPostProcessing)
        assertTrue(FilmLook.WARM.needsPostProcessing)
        assertTrue(FilmLook.MONO.needsPostProcessing)
        assertTrue(FilmLook.CCD.needsPostProcessing)
    }
}
