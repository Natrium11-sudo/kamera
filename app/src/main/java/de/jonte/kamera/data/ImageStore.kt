package de.jonte.kamera.data

import android.graphics.Bitmap
import de.jonte.kamera.core.StorageLocation
import java.io.File

data class GalleryItem(
    val uri: String,
    val fileName: String,
    val dateAdded: Long,
    val isRaw: Boolean,
)

/**
 * All places where the app reads or writes pictures and videos.
 * Kept behind an interface so the ViewModel can be tested without a device.
 */
interface ImageStore {
    /** Saves already encoded JPEG bytes into the gallery. Returns a content uri string or null. */
    fun saveJpeg(bytes: ByteArray, storage: StorageLocation): String?

    /** Copies a JPEG file into the gallery. Returns a content uri string or null. */
    fun saveJpegFile(file: File, storage: StorageLocation): String?

    /** Saves raw video bytes/files is handled by CameraX; this is only used for the last thumbnail. */
    fun loadThumbnail(uri: String, maxSize: Int): Bitmap?

    /** Loads a bitmap from a content uri, downsampled to about [maxSize] pixels on the long edge. */
    fun loadBitmap(uri: String, maxSize: Int): Bitmap?

    /** Loads a bitmap from a local file, downsampled to about [maxSize] pixels on the long edge. */
    fun loadBitmapFromFile(file: File, maxSize: Int): Bitmap?

    /** Lists pictures made with this app (Kamera folders). Newest first. */
    fun loadGallery(storage: StorageLocation): List<GalleryItem>

    /** Clears all in-memory thumbnail caches (called after deleting or adding items). */
    fun clearCache()
}
