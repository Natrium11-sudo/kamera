package de.jonte.kamera.core

enum class FlashMode(val label: String) {
    AUTO("Auto"),
    ON("An"),
    OFF("Aus");

    fun next(): FlashMode = entries[(ordinal + 1) % entries.size]
}
