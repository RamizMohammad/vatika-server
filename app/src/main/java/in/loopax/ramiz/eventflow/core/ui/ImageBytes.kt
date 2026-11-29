package `in`.loopax.ramiz.eventflow.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/** Photos to upload: turned upright, at most [MAX_SIDE] pixels, JPEG. The server re-checks and strips data. */
object ImageBytes {
    const val MAX_SIDE = 1280

    suspend fun fromUri(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val rotation = cr.openInputStream(uri)?.use { rotationOf(it) } ?: 0
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }
        val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: error("not an image")
        jpeg(upright(bmp, rotation))
    }

    suspend fun fromFile(file: File): ByteArray = withContext(Dispatchers.IO) {
        val rotation = file.inputStream().use { rotationOf(it) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }
        val bmp = BitmapFactory.decodeFile(file.path, opts) ?: error("not an image")
        jpeg(upright(bmp, rotation))
    }

    fun part(bytes: ByteArray, field: String = "file", name: String = "photo.jpg"): MultipartBody.Part =
        MultipartBody.Part.createFormData(field, name, bytes.toRequestBody("image/jpeg".toMediaType()))

    private fun rotationOf(stream: InputStream): Int = runCatching { ExifInterface(stream).rotationDegrees }.getOrDefault(0)

    private fun sample(w: Int, h: Int): Int {
        var s = 1
        while (w / (s * 2) >= MAX_SIDE || h / (s * 2) >= MAX_SIDE) s *= 2
        return s
    }

    private fun upright(src: Bitmap, rotation: Int): Bitmap {
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(src.width, src.height))
        if (rotation == 0 && scale == 1f) return src
        val m = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation.toFloat())
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun jpeg(b: Bitmap): ByteArray = ByteArrayOutputStream().use {
        b.compress(Bitmap.CompressFormat.JPEG, 88, it)
        it.toByteArray()
    }
}
