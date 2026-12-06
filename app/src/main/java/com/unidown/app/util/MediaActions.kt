package com.unidown.app.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.unidown.app.data.RecentItem
import java.io.File

object MediaActions {

    fun open(context: Context, item: RecentItem): Boolean {
        val uri = resolveUri(context, item) ?: return false
        val mime = item.mime.ifBlank { Formats.mimeFor(item.uri) }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun share(context: Context, item: RecentItem): Boolean {
        val uri = resolveUri(context, item) ?: return false
        val mime = item.mime.ifBlank { Formats.mimeFor(item.uri) }
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(intent, null)
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun resolveUri(context: Context, item: RecentItem): Uri? {
        return runCatching {
            if (item.uri.startsWith("content://")) {
                Uri.parse(item.uri)
            } else {
                val file = File(item.uri)
                if (!file.exists()) return null
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            }
        }.getOrNull()
    }
}
