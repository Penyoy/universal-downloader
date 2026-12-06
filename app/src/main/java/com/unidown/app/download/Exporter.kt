package com.unidown.app.download

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.unidown.app.util.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class ExportedFile(
    val uri: String,
    val displayPath: String,
    val mime: String,
    val sizeBytes: Long
)

object Exporter {

    suspend fun export(context: Context, source: File): ExportedFile =
        withContext(Dispatchers.IO) {
            if (!source.exists() || source.length() == 0L) {
                throw IOException("empty output file")
            }
            val mime = Formats.mimeFor(source.name)
            val size = source.length()
            val name = source.name.ifBlank { "unidown_${System.currentTimeMillis()}" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = runCatching {
                    exportToMediaStore(context, source, name, mime)
                }.getOrNull()
                if (uri != null) {
                    source.delete()
                    return@withContext ExportedFile(
                        uri.toString(),
                        "Downloads/UniDown/$name",
                        mime,
                        size
                    )
                }
            } else if (hasWritePermission(context)) {
                val target = runCatching {
                    exportToPublicDownloads(source, name)
                }.getOrNull()
                if (target != null) {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(target.absolutePath),
                        arrayOf(mime),
                        null
                    )
                    source.delete()
                    return@withContext ExportedFile(
                        target.absolutePath,
                        "Downloads/UniDown/${target.name}",
                        mime,
                        size
                    )
                }
            }

            ExportedFile(
                source.absolutePath,
                "Penyimpanan aplikasi/$name",
                mime,
                size
            )
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun exportToMediaStore(
        context: Context,
        source: File,
        name: String,
        mime: String
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/UniDown"
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: throw IOException("insert failed")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IOException("open stream failed")
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    @Suppress("DEPRECATION")
    private fun exportToPublicDownloads(source: File, name: String): File {
        val downloads = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS
        )
        val dir = File(downloads, "UniDown")
        if (!dir.exists() && !dir.mkdirs()) throw IOException("cannot create folder")
        val target = uniqueFile(dir, name)
        source.copyTo(target, overwrite = false)
        return target
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists() && index < 500) {
            val newName = if (ext.isBlank()) "$base ($index)" else "$base ($index).$ext"
            candidate = File(dir, newName)
            index++
        }
        return candidate
    }

    private fun hasWritePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}
