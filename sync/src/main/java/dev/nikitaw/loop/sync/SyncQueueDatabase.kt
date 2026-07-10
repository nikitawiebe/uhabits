package dev.nikitaw.loop.sync

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SyncQueueDatabase(
    context: Context,
    name: String = DATABASE_NAME
) : SQLiteOpenHelper(context, name, null, DATABASE_VERSION) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE queued_events (
                id TEXT PRIMARY KEY NOT NULL,
                habit_key TEXT NOT NULL,
                day TEXT NOT NULL,
                op TEXT NOT NULL,
                value INTEGER NOT NULL,
                client_ts INTEGER NOT NULL,
                source TEXT NOT NULL,
                device TEXT NOT NULL,
                note TEXT,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX queued_events_created ON queued_events(created_at, id)")
        db.execSQL(
            """
            CREATE TABLE entry_clock (
                habit_key TEXT NOT NULL,
                day TEXT NOT NULL,
                client_ts INTEGER NOT NULL,
                PRIMARY KEY (habit_key, day)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE sync_state (
                key TEXT PRIMARY KEY NOT NULL,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE applied_events (
                id TEXT PRIMARY KEY NOT NULL,
                seq INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun recordLocalEvent(event: SyncEvent, enqueue: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            updateClock(db, event.habitKey, event.day, event.clientTimestamp)
            if (enqueue) {
                db.insertOrThrow("queued_events", null, event.toContentValues())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun recordAppliedEvent(event: SyncEvent, sequence: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            updateClock(db, event.habitKey, event.day, event.clientTimestamp)
            val values = ContentValues().apply {
                put("id", event.id)
                put("seq", sequence)
            }
            db.insertWithOnConflict("applied_events", null, values, SQLiteDatabase.CONFLICT_IGNORE)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun wasApplied(eventId: String): Boolean =
        readableDatabase.query(
            "applied_events",
            arrayOf("id"),
            "id = ?",
            arrayOf(eventId),
            null,
            null,
            null,
            "1"
        ).use(Cursor::moveToFirst)

    fun clockFor(habitKey: String, day: String): Long? =
        readableDatabase.query(
            "entry_clock",
            arrayOf("client_ts"),
            "habit_key = ? AND day = ?",
            arrayOf(habitKey, day),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }

    fun batch(limit: Int = DEFAULT_BATCH_SIZE): List<SyncEvent> =
        readableDatabase.query(
            "queued_events",
            EVENT_COLUMNS,
            null,
            null,
            null,
            null,
            "created_at ASC, id ASC",
            limit.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.toSyncEvent())
            }
        }

    fun acknowledge(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.chunked(SQLITE_BIND_LIMIT).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                db.delete("queued_events", "id IN ($placeholders)", chunk.toTypedArray())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun queueLength(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM queued_events", null).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    var cursor: Long
        get() = state(CURSOR_KEY)?.toLongOrNull() ?: 0L
        set(value) = setState(CURSOR_KEY, value.toString())

    var lastSyncTimestamp: Long
        get() = state(LAST_SYNC_KEY)?.toLongOrNull() ?: 0L
        set(value) = setState(LAST_SYNC_KEY, value.toString())

    private fun state(key: String): String? =
        readableDatabase.query(
            "sync_state",
            arrayOf("value"),
            "key = ?",
            arrayOf(key),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    private fun setState(key: String, value: String) {
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        writableDatabase.insertWithOnConflict(
            "sync_state",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    private fun updateClock(
        db: SQLiteDatabase,
        habitKey: String,
        day: String,
        clientTimestamp: Long
    ) {
        db.execSQL(
            """
            INSERT INTO entry_clock(habit_key, day, client_ts) VALUES (?, ?, ?)
            ON CONFLICT(habit_key, day) DO UPDATE SET
                client_ts = max(entry_clock.client_ts, excluded.client_ts)
            """.trimIndent(),
            arrayOf<Any>(habitKey, day, clientTimestamp)
        )
    }

    private fun SyncEvent.toContentValues() = ContentValues().apply {
        put("id", id)
        put("habit_key", habitKey)
        put("day", day)
        put("op", op.wireName)
        put("value", value)
        put("client_ts", clientTimestamp)
        put("source", source)
        put("device", device)
        put("note", note)
        put("created_at", System.currentTimeMillis())
    }

    private fun Cursor.toSyncEvent() = SyncEvent(
        id = getString(getColumnIndexOrThrow("id")),
        habitKey = getString(getColumnIndexOrThrow("habit_key")),
        day = getString(getColumnIndexOrThrow("day")),
        op = SyncEvent.Operation.fromWireName(getString(getColumnIndexOrThrow("op"))),
        value = getInt(getColumnIndexOrThrow("value")),
        clientTimestamp = getLong(getColumnIndexOrThrow("client_ts")),
        source = getString(getColumnIndexOrThrow("source")),
        device = getString(getColumnIndexOrThrow("device")),
        note = getString(getColumnIndexOrThrow("note"))
    )

    companion object {
        const val DATABASE_NAME = "loop-n-sync.db"
        const val DEFAULT_BATCH_SIZE = 100
        private const val DATABASE_VERSION = 1
        private const val SQLITE_BIND_LIMIT = 900
        private const val CURSOR_KEY = "pull_cursor"
        private const val LAST_SYNC_KEY = "last_sync"
        private val EVENT_COLUMNS = arrayOf(
            "id",
            "habit_key",
            "day",
            "op",
            "value",
            "client_ts",
            "source",
            "device",
            "note"
        )
    }
}
