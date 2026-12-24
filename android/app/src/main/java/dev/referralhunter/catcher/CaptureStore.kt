package dev.referralhunter.catcher

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class StoredCapture(val id: Long, val capture: Capture)

/** Хранит записи в закрытой памяти приложения. */
class CaptureStore private constructor(context: Context) :
    SQLiteOpenHelper(context, "captures.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE captures (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fingerprint TEXT NOT NULL UNIQUE,
                package TEXT NOT NULL,
                notification_key TEXT NOT NULL,
                tag TEXT,
                posted_at INTEGER NOT NULL,
                is_group_summary INTEGER NOT NULL,
                fields TEXT NOT NULL
            )
            """.trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** Возвращает true, если запись новая. */
    fun add(capture: Capture): Boolean {
        val values = ContentValues().apply {
            put("fingerprint", capture.fingerprint)
            put("package", capture.packageName)
            put("notification_key", capture.key)
            put("tag", capture.tag)
            put("posted_at", capture.postedAt)
            put("is_group_summary", if (capture.isGroupSummary) 1 else 0)
            put("fields", Capture.fieldsToJson(capture.fields).toString())
        }
        val id = writableDatabase.insertWithOnConflict(
            "captures", null, values, SQLiteDatabase.CONFLICT_IGNORE,
        )
        return id != -1L
    }

    /** Все записи, новые первыми. */
    fun all(): List<StoredCapture> = readableDatabase.query(
        "captures",
        arrayOf("package", "notification_key", "tag", "posted_at", "is_group_summary", "fields", "id"),
        null, null, null, null, "posted_at DESC, id DESC",
    ).use { row ->
        buildList {
            while (row.moveToNext()) {
                add(
                    StoredCapture(
                        id = row.getLong(6),
                        capture = Capture(
                            packageName = row.getString(0),
                            key = row.getString(1),
                            tag = row.getString(2),
                            postedAt = row.getLong(3),
                            isGroupSummary = row.getInt(4) == 1,
                            fields = Capture.fieldsFromJson(row.getString(5)),
                        ),
                    ),
                )
            }
        }
    }

    fun delete(id: Long) {
        writableDatabase.delete("captures", "id = ?", arrayOf(id.toString()))
    }

    fun clear() {
        writableDatabase.delete("captures", null, null)
    }

    companion object {
        @Volatile private var instance: CaptureStore? = null

        /** Одна база на приложение: её используют и служба, и экран. */
        fun get(context: Context): CaptureStore = instance ?: synchronized(this) {
            instance ?: CaptureStore(context.applicationContext).also { instance = it }
        }
    }
}
