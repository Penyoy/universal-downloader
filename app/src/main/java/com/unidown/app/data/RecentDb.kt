package com.unidown.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class RecentDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_TITLE TEXT NOT NULL,
                $COL_URI TEXT NOT NULL,
                $COL_PATH TEXT NOT NULL,
                $COL_MIME TEXT NOT NULL,
                $COL_PLATFORM TEXT NOT NULL,
                $COL_MODE TEXT NOT NULL,
                $COL_SIZE INTEGER NOT NULL,
                $COL_DURATION INTEGER NOT NULL,
                $COL_THUMB TEXT,
                $COL_CREATED INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    companion object {
        private const val DB_NAME = "unidown.db"
        private const val DB_VERSION = 1
        const val TABLE = "recents"
        const val COL_ID = "_id"
        const val COL_TITLE = "title"
        const val COL_URI = "uri"
        const val COL_PATH = "path"
        const val COL_MIME = "mime"
        const val COL_PLATFORM = "platform"
        const val COL_MODE = "mode"
        const val COL_SIZE = "size"
        const val COL_DURATION = "duration"
        const val COL_THUMB = "thumb"
        const val COL_CREATED = "created_at"
    }
}
