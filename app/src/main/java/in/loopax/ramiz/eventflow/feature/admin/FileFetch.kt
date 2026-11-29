package `in`.loopax.ramiz.eventflow.feature.admin

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Downloads made by the server (statements, reports): fetch with the signed-in client, then share or save. */
object FileFetch {
    const val PDF = "application/pdf"
    const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /** GET an API path into the cache ('docs' folder, shared through the FileProvider). Throws ApiError. */
    suspend fun fetch(ctx: Context, path: String, name: String): File = withContext(Dispatchers.IO) {
        val c = ctx.container
        val url = c.api.retrofit.baseUrl().resolve(path) ?: throw ApiError(0, ApiError.UNKNOWN, "bad url")
        val dir = File(ctx.cacheDir, "docs").apply { mkdirs() }
        val out = File(dir, name)
        c.api.httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { res ->
            if (!res.isSuccessful) throw ApiError.from(res.code, res.body)
            val body = res.body ?: throw ApiError(res.code, ApiError.UNKNOWN, "empty")
            body.byteStream().use { input -> FileOutputStream(out).use { input.copyTo(it) } }
        }
        out
    }

    /** Opens the file in another app (PDF viewer, Sheets, Excel), or lets the person pick one. */
    fun open(ctx: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        AdminUi.open(ctx, Intent.createChooser(view, file.name))
    }

    fun share(ctx: Context, file: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        AdminUi.open(ctx, Intent.createChooser(send, file.name))
    }

    /** Downloads folder on Android 10+, the app's own Downloads folder before that. True when saved. */
    suspend fun saveToDownloads(ctx: Context, file: File, mime: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
                ctx.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
            } else {
                val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: error("no dir")
                file.copyTo(File(dir, file.name), overwrite = true)
            }
        }.isSuccess
    }
}
