package com.unidown.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import com.unidown.app.data.RecentDb.Companion.COL_CREATED
import com.unidown.app.data.RecentDb.Companion.COL_DURATION
import com.unidown.app.data.RecentDb.Companion.COL_ID
import com.unidown.app.data.RecentDb.Companion.COL_MIME
import com.unidown.app.data.RecentDb.Companion.COL_MODE
import com.unidown.app.data.RecentDb.Companion.COL_PATH
import com.unidown.app.data.RecentDb.Companion.COL_PLATFORM
import com.unidown.app.data.RecentDb.Companion.COL_SIZE
import com.unidown.app.data.RecentDb.Companion.COL_THUMB
import com.unidown.app.data.RecentDb.Companion.COL_TITLE
import com.unidown.app.data.RecentDb.Companion.COL_URI
import com.unidown.app.data.RecentDb.Companion.TABLE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class RecentRepository(context: Context) {

    private val appContext = context.applicationContext
    private val helper = RecentDb(appContext)

    suspend fun list(): List<RecentItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<RecentItem>()
        helper.readableDatabase.query(
            TABLE, null, null, null, null, null, "$COL_CREATED DESC", "300"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val thumbIndex = cursor.getColumnIndexOrThrow(COL_THUMB)
                items += RecentItem(
                    id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID)),
                    title = cursor.getString(cursor.getColumnIndexOrThrow(COL_TITLE)),
                    uri = cursor.getString(cursor.getColumnIndexOrThrow(COL_URI)),
                    displayPath = cursor.getString(cursor.getColumnIndexOrThrow(COL_PATH)),
                    mime = cursor.getString(cursor.getColumnIndexOrThrow(COL_MIME)),
                    platform = cursor.getString(cursor.getColumnIndexOrThrow(COL_PLATFORM)),
                    mode = cursor.getString(cursor.getColumnIndexOrThrow(COL_MODE)),
                    sizeBytes = cursor.getLong(cursor.getColumnIndexOrThrow(COL_SIZE)),
                    durationSec = cursor.getInt(cursor.getColumnIndexOrThrow(COL_DURATION)),
                    thumbnailUrl = if (cursor.isNull(thumbIndex)) null else cursor.getString(thumbIndex),
                    createdAt = cursor.getLong(cursor.getColumnIndexOrThrow(COL_CREATED))
                )
            }
        }
        items
    }

    suspend fun insert(item: RecentItem): Long = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(COL_TITLE, item.title)
            put(COL_URI, item.uri)
            put(COL_PATH, item.displayPath)
            put(COL_MIME, item.mime)
            put(COL_PLATFORM, item.platform)
            put(COL_MODE, item.mode)
            put(COL_SIZE, item.sizeBytes)
            put(COL_DURATION, item.durationSec)
            put(COL_THUMB, item.thumbnailUrl)
            put(COL_CREATED, item.createdAt)
        }
        helper.writableDatabase.insertOrThrow(TABLE, null, values)
    }

    suspend fun delete(item: RecentItem): Boolean = withContext(Dispatchers.IO) {
        deleteStored(item)
        helper.writableDatabase.delete(TABLE, "$COL_ID = ?", arrayOf(item.id.toString())) > 0
    }

    suspend fun clearAll(): Int = withContext(Dispatchers.IO) {
        val items = list()
        items.forEach { deleteStored(it) }
        helper.writableDatabase.delete(TABLE, null, null)
    }

    private fun deleteStored(item: RecentItem) {
        runCatching {
            if (item.uri.startsWith("content://")) {
                appContext.contentResolver.delete(Uri.parse(item.uri), null, null)
            } else {
                File(item.uri).delete()
            }
        }
    }
}
