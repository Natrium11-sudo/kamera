package de.jonte.kamera.core

/**
 * The modes the user can swipe through at the bottom of the viewfinder.
 * Order = order in the mode strip.
 */
enum class ShotMode(val label: String) {
    FOTO("Foto"),
    RETRO("Retro"),
    PRO("Pro"),
    MOMENT("Moment"),
    VIDEO("Video");

    val isVideo: Boolean get() = this == VIDEO
    val isMoment: Boolean get() = this == MOMENT
    val isPhotoLike: Boolean get() = !isVideo && !isMoment
    val isPro: Boolean get() = this == PRO

    companion object {
        fun fromOrdinal(ordinal: Int): ShotMode = entries[ordinal.coerceIn(0, entries.size - 1)]
    }
}
