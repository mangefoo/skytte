package se.mindphaser.skytte.data.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import se.mindphaser.skytte.data.StoredImage
import se.mindphaser.skytte.data.repo.ImageRepository

/**
 * Bridges picked/captured images to [ImageRepository]: processes a content Uri into a downscaled
 * JPEG, stores it as a Firestore blob doc, and serves decoded bitmaps through a process-wide
 * LruCache (Firestore's offline cache holds the bytes; this avoids re-decoding on every
 * recomposition). [context] is the Application, so instances are safe to hold in ViewModels.
 */
class ImageManager(private val context: Context, private val repo: ImageRepository) {

    /** Processes and persists the image; returns the new image doc id, or null on failure. */
    suspend fun addFromUri(uri: Uri): String? {
        val bytes = processImageToJpeg(context, uri) ?: return null
        val id = repo.newId()
        repo.save(StoredImage(id = id, bytes = bytes))
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bitmapCache.put(id, it) }
        return id
    }

    suspend fun loadBitmap(id: String): Bitmap? {
        bitmapCache.get(id)?.let { return it }
        val image = repo.get(id) ?: return null
        return BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
            ?.also { bitmapCache.put(id, it) }
    }

    fun delete(ids: Collection<String>) {
        ids.forEach { id ->
            repo.delete(id)
            bitmapCache.remove(id)
        }
    }

    companion object {
        // Shared across all instances so ViewModel-scoped managers reuse decoded thumbnails.
        private val bitmapCache = object : LruCache<String, Bitmap>(
            (Runtime.getRuntime().maxMemory() / 8).toInt()
        ) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }
}
