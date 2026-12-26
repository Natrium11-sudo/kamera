package de.jonte.kamera.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import de.jonte.kamera.core.StorageLocation
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * MediaStore based storage. Works without permissions on Android 10+,
 * and uses the public directory + legacy permission on Android 8/9.
 */
class AndroidImageStore(private val context: Context) : ImageStore {

    private val thumbnailCache = ConcurrentHashMap<String, Bitmap>()

    override fun saveJpeg(bytes: ByteArray, storage: StorageLocation): String? {
        return runCatching {
            val name = fileName("IMG", "jpg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, storage.relativePath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri.toString()
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kamera")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, name)
                file.writeBytes(bytes)
                saveLegacyFile(file)
            }
        }.getOrNull()
    }

    override fun saveJpegFile(file: File, storage: StorageLocation): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName("IMG", "jpg"))
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, storage.relativePath)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                val copied = resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                    true
                } ?: false
                if (!copied) return null
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri.toString()
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kamera")
                if (!dir.exists()) dir.mkdirs()
                val target = File(dir, fileName("IMG", "jpg"))
                file.copyTo(target, overwrite = true)
                saveLegacyFile(target)
            }
        }.getOrNull()
    }

    private fun saveLegacyFile(file: File): String {
        android.media.MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
        return Uri.fromFile(file).toString()
    }

    override fun loadThumbnail(uri: String, maxSize: Int): Bitmap? {
        thumbnailCache[uri]?.let { return it }
        val parsed = Uri.parse(uri)
        val bitmap = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && parsed.scheme == "content") {
                context.contentResolver.loadThumbnail(parsed, Size(maxSize, maxSize), null)
            } else {
                loadBitmap(uri, maxSize)
            }
        }.getOrNull() ?: return null
        if (thumbnailCache.size > 80) thumbnailCache.clear()
        thumbnailCache[uri] = bitmap
        return bitmap
    }

    override fun loadBitmap(uri: String, maxSize: Int): Bitmap? {
        return runCatching {
            val parsed = Uri.parse(uri)
            if (parsed.scheme == "file") {
                return loadBitmapFromFile(File(parsed.path ?: return null), maxSize)
            }
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSize) }
            resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull()
    }

    override fun loadBitmapFromFile(file: File, maxSize: Int): Bitmap? {
        return runCatching {
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSize) }
            BitmapFactory.decodeFile(file.absolutePath, options)
        }.getOrNull()
    }

    override fun loadGallery(storage: StorageLocation): List<GalleryItem> {
        return runCatching {
            val resolver = context.contentResolver
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.MIME_TYPE,
            )
            val selection: String
            val args: Array<String>
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
                args = arrayOf("${storage.relativePath}/%")
            } else {
                selection = "${MediaStore.Images.Media.DATA} LIKE ?"
                args = arrayOf("%/${storage.relativePath.split("/").last()}%")
            }
            val items = mutableListOf<GalleryItem>()
            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                while (cursor.moveToNext() && items.size < 600) {
                    val id = cursor.getLong(idCol)
                    val mime = cursor.getString(mimeCol) ?: "image/jpeg"
                    if (mime == "image/gif") continue
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id).toString()
                    items += GalleryItem(
                        uri = uri,
                        fileName = cursor.getString(nameCol) ?: "IMG_$id",
                        dateAdded = cursor.getLong(dateCol),
                        isRaw = mime.contains("dng", ignoreCase = true) || mime.contains("raw", ignoreCase = true),
                    )
                }
            }
            items
        }.getOrDefault(emptyList())
    }

    override fun clearCache() {
        thumbnailCache.clear()
    }

    private fun fileName(prefix: String, ext: String): String {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        return "${prefix}_${stamp}.$ext"
    }

    companion object {
        fun sampleSize(width: Int, height: Int, maxSize: Int): Int {
            if (width <= 0 || height <= 0 || maxSize <= 0) return 1
            var sample = 1
            val longEdge = maxOf(width, height)
            while (longEdge / (sample * 2) >= maxSize) sample *= 2
            return sample
        }
    }
}
