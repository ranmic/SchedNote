package app.schednote

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Plain SQLite storage for notification history and reminders. */
class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "schednote.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nkey TEXT NOT NULL,
                pkg TEXT NOT NULL,
                app TEXT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                posted INTEGER NOT NULL)"""
        )
        // The same message re-posted (e.g. a notification being updated) replaces the old row.
        db.execSQL("CREATE UNIQUE INDEX history_dedupe ON history(pkg, title, body)")
        db.execSQL(
            """CREATE TABLE tasks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                pkg TEXT NOT NULL,
                app TEXT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                due INTEGER NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                created INTEGER NOT NULL)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    // ---------- History ----------

    fun recordHistory(c: Captured) {
        val v = ContentValues().apply {
            put("nkey", c.key)
            put("pkg", c.pkg)
            put("app", c.app)
            put("title", c.title)
            put("body", c.text)
            put("posted", c.posted)
        }
        val w = writableDatabase
        w.insertWithOnConflict("history", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        w.delete("history", "posted < ?", arrayOf((System.currentTimeMillis() - HISTORY_MS).toString()))
        bump()
    }

    fun history(limit: Int = 300): List<Captured> =
        readableDatabase.rawQuery(
            "SELECT nkey, pkg, app, title, body, posted FROM history ORDER BY posted DESC LIMIT $limit",
            null
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Captured(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5)))
                }
            }
        }

    fun clearHistory() {
        writableDatabase.delete("history", null, null)
        bump()
    }

    // ---------- Tasks ----------

    fun addTask(pkg: String, app: String, title: String, text: String, due: Long): Long {
        val v = ContentValues().apply {
            put("pkg", pkg)
            put("app", app)
            put("title", title)
            put("body", text)
            put("due", due)
            put("done", 0)
            put("created", System.currentTimeMillis())
        }
        val id = writableDatabase.insert("tasks", null, v)
        bump()
        return id
    }

    fun updateTask(id: Long, title: String, text: String, due: Long) {
        val v = ContentValues().apply {
            put("title", title)
            put("body", text)
            put("due", due)
            put("done", 0)
        }
        writableDatabase.update("tasks", v, "id = ?", arrayOf(id.toString()))
        bump()
    }

    fun setDue(id: Long, due: Long) {
        val v = ContentValues().apply {
            put("due", due)
            put("done", 0)
        }
        writableDatabase.update("tasks", v, "id = ?", arrayOf(id.toString()))
        bump()
    }

    fun setDone(id: Long, done: Boolean) {
        val v = ContentValues().apply { put("done", if (done) 1 else 0) }
        writableDatabase.update("tasks", v, "id = ?", arrayOf(id.toString()))
        bump()
    }

    fun deleteTask(id: Long) {
        writableDatabase.delete("tasks", "id = ?", arrayOf(id.toString()))
        bump()
    }

    fun task(id: Long): Task? = queryTasks("id = ?", arrayOf(id.toString())).firstOrNull()

    /** Open reminders first (soonest first), then finished ones (most recent first). */
    fun tasks(): List<Task> = queryTasks(null, null)

    fun pending(): List<Task> = queryTasks("done = 0", null)

    private fun queryTasks(where: String?, args: Array<String>?): List<Task> =
        readableDatabase.query(
            "tasks",
            arrayOf("id", "pkg", "app", "title", "body", "due", "done"),
            where, args, null, null,
            "done ASC, CASE WHEN done = 0 THEN due ELSE -due END ASC"
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Task(
                            id = c.getLong(0),
                            pkg = c.getString(1),
                            app = c.getString(2),
                            title = c.getString(3),
                            text = c.getString(4),
                            due = c.getLong(5),
                            done = c.getInt(6) != 0,
                        )
                    )
                }
            }
        }

    companion object {
        private const val HISTORY_MS = 14L * 24 * 60 * 60 * 1000 // keep two weeks

        @Volatile
        private var inst: Db? = null

        fun get(ctx: Context): Db =
            inst ?: synchronized(this) { inst ?: Db(ctx.applicationContext).also { inst = it } }

        private val _changes = MutableStateFlow(0)

        /** Bumps whenever anything is written, so the UI knows to reload. */
        val changes: StateFlow<Int> = _changes.asStateFlow()

        private fun bump() = _changes.update { it + 1 }
    }
}
