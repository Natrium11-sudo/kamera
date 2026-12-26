package de.jonte.kamera.core

/**
 * Film simulations. Each look is a 4x5 colour matrix (like android.graphics.ColorMatrix)
 * plus a vignette and grain amount that is applied to the saved photo.
 * The colour matrix is also used as RenderEffect on the live preview (Android 12+).
 */
enum class FilmLook(
    val id: String,
    val displayName: String,
    val description: String,
    private val matrix: FloatArray,
    val vignette: Float,
    val grain: Float,
) {
    STANDARD(
        id = "standard",
        displayName = "Standard",
        description = "Neutral, wie die Kamera liefert",
        matrix = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
        vignette = 0f,
        grain = 0f,
    ),
    FUJI(
        id = "fuji",
        displayName = "Fuji",
        description = "Weiche Schatten, kühle Grüntöne",
        matrix = floatArrayOf(
            0.95f, 0.06f, 0.02f, 0f, 2f,
            0.02f, 0.97f, 0.04f, 0f, 4f,
            -0.02f, 0.07f, 0.90f, 0f, 8f,
            0f, 0f, 0f, 1f, 0f,
        ),
        vignette = 0.08f,
        grain = 2f,
    ),
    WARM(
        id = "warm",
        displayName = "Warm",
        description = "Goldene Hauttöne, Abendlicht",
        matrix = floatArrayOf(
            1.10f, 0.03f, 0.00f, 0f, 6f,
            0.02f, 1.02f, 0.00f, 0f, 2f,
            0.00f, 0.02f, 0.88f, 0f, -4f,
            0f, 0f, 0f, 1f, 0f,
        ),
        vignette = 0.22f,
        grain = 4f,
    ),
    MONO(
        id = "mono",
        displayName = "Schwarzweiß",
        description = "Kräftiges Schwarzweiß mit Korn",
        matrix = floatArrayOf(
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0.299f, 0.587f, 0.114f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ),
        vignette = 0.25f,
        grain = 8f,
    ),
    CCD(
        id = "ccd",
        displayName = "CCD",
        description = "Alte Digitalkamera: harter Kontrast, warm, körnig",
        matrix = floatArrayOf(
            1.22f, 0.04f, -0.02f, 0f, -6f,
            0.01f, 1.08f, -0.02f, 0f, -4f,
            -0.03f, 0.05f, 0.92f, 0f, -10f,
            0f, 0f, 0f, 1f, 0f,
        ),
        vignette = 0.45f,
        grain = 14f,
    );

    /** Fresh copy so callers cannot change the shared matrix. */
    fun matrixValues(): FloatArray = matrix.copyOf()

    val needsPostProcessing: Boolean
        get() = this != STANDARD

    companion object {
        /** Look used by the Retro mode. */
        val RETRO: FilmLook = CCD

        fun fromId(id: String?): FilmLook = entries.firstOrNull { it.id == id } ?: STANDARD
    }
}
