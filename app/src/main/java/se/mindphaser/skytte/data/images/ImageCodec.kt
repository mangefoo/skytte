package se.mindphaser.skytte.data.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Long-edge cap for stored images; 1600 px is plenty for target photos and gear shots. */
private const val MAX_LONG_EDGE = 1600
private const val JPEG_QUALITY = 80
private const val MIN_QUALITY = 40

/** Hard byte cap, comfortably under Firestore's 1 MiB document limit. */
private const val MAX_BYTES = 900_000

/**
 * Reads [uri], downscales to at most [MAX_LONG_EDGE] on the long edge (EXIF rotation is applied
 * by ImageDecoder) and JPEG-compresses to under [MAX_BYTES]. Returns null on any failure.
 */
suspend fun processImageToJpeg(context: Context, uri: Uri): ByteArray? =
    withContext(Dispatchers.IO) {
        try {
            compressUnderLimit(decodeScaled(context, uri))
        } catch (e: Exception) {
            Log.w("ImageCodec", "Failed to process image $uri", e)
            null
        }
    }

private fun compressUnderLimit(source: Bitmap): ByteArray {
    var bitmap = source
    while (true) {
        var quality = JPEG_QUALITY
        while (quality >= MIN_QUALITY) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= MAX_BYTES) return out.toByteArray()
            quality -= 10
        }
        // Even MIN_QUALITY was too big — shrink and try again from JPEG_QUALITY.
        bitmap = bitmap.scale(0.75f)
    }
}

private fun decodeScaled(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(context.contentResolver, uri)
    ) { decoder, info, _ ->
        // Software allocation: hardware bitmaps cannot be compress()ed.
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longEdge = maxOf(info.size.width, info.size.height)
        if (longEdge > MAX_LONG_EDGE) {
            val scale = MAX_LONG_EDGE.toFloat() / longEdge
            decoder.setTargetSize(
                (info.size.width * scale).roundToInt().coerceAtLeast(1),
                (info.size.height * scale).roundToInt().coerceAtLeast(1),
            )
        }
    }

private fun Bitmap.scale(factor: Float): Bitmap = Bitmap.createScaledBitmap(
    this,
    (width * factor).roundToInt().coerceAtLeast(1),
    (height * factor).roundToInt().coerceAtLeast(1),
    true,
)
