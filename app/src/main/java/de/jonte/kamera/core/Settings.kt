package de.jonte.kamera.core

enum class ResolutionPreset(val label: String) {
    MAX("Maximal"),
    HIGH("Hoch"),
    MEDIUM("Mittel"),
}

enum class StorageLocation(val label: String, val relativePath: String) {
    PICTURES("Pictures/Kamera", "Pictures/Kamera"),
    DCIM("DCIM/Kamera", "DCIM/Kamera"),
}

enum class GridMode(val label: String) {
    OFF("Aus"),
    THIRDS("Drittel"),
    FOURTHS("Viertel"),
    GOLDEN("Goldener Schnitt"),
}

/** Everything the user can change in the settings sheet. Kept small on purpose. */
data class KameraSettings(
    val rawEnabled: Boolean = false,
    val resolution: ResolutionPreset = ResolutionPreset.MAX,
    val storage: StorageLocation = StorageLocation.PICTURES,
    val grid: GridMode = GridMode.OFF,
    val look: FilmLook = FilmLook.STANDARD,
    val flash: FlashMode = FlashMode.AUTO,
)

interface SettingsStore {
    fun load(): KameraSettings
    fun save(settings: KameraSettings)
}
