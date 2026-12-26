package de.jonte.kamera.data

import android.content.Context
import de.jonte.kamera.core.FilmLook
import de.jonte.kamera.core.FlashMode
import de.jonte.kamera.core.GridMode
import de.jonte.kamera.core.KameraSettings
import de.jonte.kamera.core.ResolutionPreset
import de.jonte.kamera.core.SettingsStore
import de.jonte.kamera.core.StorageLocation

class PrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.getSharedPreferences("kamera_settings", Context.MODE_PRIVATE)

    override fun load(): KameraSettings = KameraSettings(
        rawEnabled = prefs.getBoolean(KEY_RAW, false),
        resolution = enumOrDefault(prefs.getString(KEY_RESOLUTION, null), ResolutionPreset.MAX),
        storage = enumOrDefault(prefs.getString(KEY_STORAGE, null), StorageLocation.PICTURES),
        grid = enumOrDefault(prefs.getString(KEY_GRID, null), GridMode.OFF),
        look = FilmLook.fromId(prefs.getString(KEY_LOOK, null)),
        flash = enumOrDefault(prefs.getString(KEY_FLASH, null), FlashMode.AUTO),
    )

    override fun save(settings: KameraSettings) {
        prefs.edit()
            .putBoolean(KEY_RAW, settings.rawEnabled)
            .putString(KEY_RESOLUTION, settings.resolution.name)
            .putString(KEY_STORAGE, settings.storage.name)
            .putString(KEY_GRID, settings.grid.name)
            .putString(KEY_LOOK, settings.look.id)
            .putString(KEY_FLASH, settings.flash.name)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        if (name == null) default else enumValues<T>().firstOrNull { it.name == name } ?: default

    private companion object {
        const val KEY_RAW = "raw"
        const val KEY_RESOLUTION = "resolution"
        const val KEY_STORAGE = "storage"
        const val KEY_GRID = "grid"
        const val KEY_LOOK = "look"
        const val KEY_FLASH = "flash"
    }
}
