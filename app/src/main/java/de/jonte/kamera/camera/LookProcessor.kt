package de.jonte.kamera.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import de.jonte.kamera.core.FilmLook
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Applies a film look to a finished photo: colour matrix, optional vignette and film grain.
 * Runs on the camera executor and never blocks the UI.
 */
object LookProcessor {

    fun process(source: Bitmap, look: FilmLook, addGrainAndVignette: Boolean): Bitmap {
        val width = source.width
        val height = source.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(look.matrixValues()))
            isFilterBitmap = true
        }
        Canvas(output).drawBitmap(source, 0f, 0f, paint)
        if (source !== output) source.recycle()

        if (addGrainAndVignette && (look.vignette > 0f || look.grain > 0f)) {
            applyVignetteAndGrain(output, look.vignette, look.grain)
        }
        return output
    }

    private fun applyVignetteAndGrain(bitmap: Bitmap, vignette: Float, grain: Float) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val cx = (width - 1) / 2f
        val cy = (height - 1) / 2f
        val maxDist = sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
        val random = Random(20260101)
        val hasGrain = grain > 0f
        for (y in 0 until height) {
            val dy = (y - cy) / maxDist
            for (x in 0 until width) {
                val dx = (x - cx) / maxDist
                val r2 = dx * dx + dy * dy
                val vignetteFactor = if (vignette > 0f) (1f - vignette * r2 * r2.coerceAtMost(1f)).coerceIn(0.3f, 1f) else 1f
                val c = pixels[y * width + x]
                var r = ((c ushr 16) and 0xFF) * vignetteFactor
                var g = ((c ushr 8) and 0xFF) * vignetteFactor
                var b = (c and 0xFF) * vignetteFactor
                if (hasGrain) {
                    val n = (random.nextFloat() - 0.5f) * 2f * grain
                    // More grain in the mid tones, less in pure black and white
                    val luma = (r + g + b) / 3f
                    val weight = 1f - (kotlin.math.abs(luma - 127.5f) / 127.5f) * 0.6f
                    val gn = n * weight
                    r += gn
                    g += gn
                    b += gn
                }
                val ri = r.toInt().coerceIn(0, 255)
                val gi = g.toInt().coerceIn(0, 255)
                val bi = b.toInt().coerceIn(0, 255)
                pixels[y * width + x] = (c and 0xFF000000.toInt()) or (ri shl 16) or (gi shl 8) or bi
            }
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }
}
