package dev.referralhunter.catcher

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class StoredCapture(val id: Long, val capture: Capture)

/** Хранит записи в закрытой памяти приложения. */
class CaptureStore internal constructor(context: Context) :
    SQLiteOpenHelper(context, "captures.db", null, 2) {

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
        createPictures(db)
    }

    /** Записи при обновлении остаются на месте: добавляем только новую таблицу. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createPictures(db)
    }

    /** Аватарки: одна, самая новая, на каждого автора. */
    private fun createPictures(db: SQLiteDatabase) = db.execSQL(
        """
        CREATE TABLE pictures (
            package TEXT NOT NULL,
            author TEXT NOT NULL,
            image BLOB NOT NULL,
            PRIMARY KEY (package, author)
        )
        """.trimIndent(),
    )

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
        writableDatabase.delete("pictures", null, null)
    }

    fun savePicture(author: Author, image: ByteArray) {
        val values = ContentValues().apply {
            put("package", author.packageName)
            put("author", author.name)
            put("image", image)
        }
        writableDatabase.insertWithOnConflict("pictures", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun pictures(): Map<Author, ByteArray> = readableDatabase.query(
        "pictures", arrayOf("package", "author", "image"), null, null, null, null, null,
    ).use { row ->
        buildMap {
            while (row.moveToNext()) put(Author(row.getString(0), row.getString(1)), row.getBlob(2))
        }
    }

    companion object {
        /** Меняют только тесты: каждый начинает с пустой базы. */
        @Volatile internal var instance: CaptureStore? = null

        /** Одна база на приложение: её используют и служба, и экран. */
        fun get(context: Context): CaptureStore = instance ?: synchronized(this) {
            instance ?: CaptureStore(context.applicationContext).also { instance = it }
        }
    }
}
