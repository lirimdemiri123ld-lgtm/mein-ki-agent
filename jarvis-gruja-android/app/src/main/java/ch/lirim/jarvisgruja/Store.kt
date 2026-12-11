package ch.lirim.jarvisgruja

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dauerhafter Speicher auf dem Handy: mitgeschriebene Nachrichten, Antworten/Gelesen-Markierungen und das Briefing.
 * Es wird nur Text gespeichert (keine Bilder) – rund 20 MB pro Jahr. Nichts wird automatisch gelöscht.
 */
class Store private constructor(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "jarvis2.db", null, 3) {

    companion object {
        @Volatile private var inst: Store? = null
        fun get(c: Context): Store = inst ?: synchronized(this) { inst ?: Store(c).also { inst = it } }

        private val fmt = SimpleDateFormat("EE dd.MM. HH:mm", Locale.GERMAN)
        fun t(ms: Long): String = fmt.format(Date(ms))
    }

    data class Msg(val time: Long, val pkg: String, val app: String, val bereich: String, val conv: String,
                   val sender: String, val text: String)

    data class Offen(val app: String, val bereich: String, val conv: String, val lastTime: Long,
                     val lastText: String, val anzahl: Int, val gelesen: Boolean)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE msgs(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, pkg TEXT, app TEXT,
            bereich TEXT, conv TEXT, sender TEXT, text TEXT)""")
        db.execSQL("CREATE INDEX msgs_time ON msgs(time)")
        db.execSQL("CREATE INDEX msgs_conv ON msgs(pkg, conv)")
        // art: 'antwort' (Lirim hat geschrieben) oder 'gelesen' (Benachrichtigung durch Öffnen des Chats verschwunden)
        db.execSQL("CREATE TABLE marks(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, pkg TEXT, conv TEXT, art TEXT)")
        db.execSQL("CREATE INDEX marks_conv ON marks(pkg, conv)")
        db.execSQL("CREATE TABLE briefing(id INTEGER PRIMARY KEY, created INTEGER, text TEXT)")
        createTodos(db)
        createAplikime(db)
    }

    /** Ab Version 2 gibt es To-dos. Bestehende Nachrichten und Briefings bleiben unverändert. */
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createTodos(db)
        if (oldVersion < 3) createAplikime(db)
    }

    private fun createAplikime(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS aplikime(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, firma TEXT)")

    // ------------------------------------------------------------------ Bewerbungen fürs RAV (Ziel: 16 pro Monat)

    data class Aplikim(val id: Long, val time: Long, val firma: String)

    @Synchronized
    fun addAplikim(firma: String, time: Long = System.currentTimeMillis()): Long =
        writableDatabase.insert("aplikime", null, ContentValues().apply { put("time", time); put("firma", firma.trim().take(150)) })

    @Synchronized
    fun removeAplikim(id: Long): Boolean = writableDatabase.delete("aplikime", "id=?", arrayOf(id.toString())) > 0

    fun aplikime(from: Long, to: Long): List<Aplikim> {
        val out = ArrayList<Aplikim>()
        readableDatabase.rawQuery("SELECT id,time,firma FROM aplikime WHERE time>=? AND time<? ORDER BY time DESC",
            arrayOf(from.toString(), to.toString())).use { c ->
            while (c.moveToNext()) out.add(Aplikim(c.getLong(0), c.getLong(1), c.getString(2) ?: ""))
        }
        return out
    }

    fun aplikimeMuaj(now: Long = System.currentTimeMillis()): List<Aplikim> {
        val (from, to) = RavGoal.month(now)
        return aplikime(from, to)
    }

    private fun createTodos(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS todos(id INTEGER PRIMARY KEY AUTOINCREMENT, created INTEGER, text TEXT, done INTEGER NOT NULL DEFAULT 0)")

    // ------------------------------------------------------------------ To-dos (done = Zeitpunkt, 0 = offen)

    data class Todo(val id: Long, val created: Long, val text: String, val done: Long)

    /** Trägt ein To-do ein, ausser dasselbe steht schon offen auf der Liste. */
    @Synchronized
    fun addTodo(text: String): Boolean {
        val t = text.trim().take(200)
        if (t.isEmpty() || openTodos().any { it.text.equals(t, ignoreCase = true) }) return false
        writableDatabase.insert("todos", null, ContentValues().apply { put("created", System.currentTimeMillis()); put("text", t) })
        return true
    }

    @Synchronized
    fun setTodoDone(id: Long, done: Boolean): Boolean = writableDatabase.update("todos",
        ContentValues().apply { put("done", if (done) System.currentTimeMillis() else 0L) }, "id=?", arrayOf(id.toString())) > 0

    private fun todos(where: String, vararg args: String): List<Todo> {
        val out = ArrayList<Todo>()
        readableDatabase.rawQuery("SELECT id,created,text,done FROM todos WHERE $where ORDER BY created, id", args).use { c ->
            while (c.moveToNext()) out.add(Todo(c.getLong(0), c.getLong(1), c.getString(2), c.getLong(3)))
        }
        return out
    }

    fun openTodos(): List<Todo> = todos("done=0")
    fun doneSince(ms: Long): List<Todo> = todos("CAST(done AS INTEGER)>=CAST(? AS INTEGER) AND done>0", ms.toString())

    fun todosText(): String = openTodos().let { l ->
        if (l.isEmpty()) "Nuk ka detyra të hapura." else "Detyrat e hapura:\n" + l.joinToString("\n") { "[${it.id}] ${it.text} (që nga ${t(it.created)})" }
    }

    // ------------------------------------------------------------------ Schreiben

    /** Speichert eine Nachricht, ausser genau dieselbe kam in den letzten 24 h schon (Benachrichtigungen werden oft neu gepostet). */
    @Synchronized
    fun add(m: Msg): Boolean {
        val db = writableDatabase
        db.rawQuery(
            "SELECT 1 FROM msgs WHERE pkg=? AND conv=? AND text=? AND time>? LIMIT 1",
            arrayOf(m.pkg, m.conv, m.text, (m.time - 86_400_000L).toString())
        ).use { if (it.moveToFirst()) return false }
        db.insert("msgs", null, ContentValues().apply {
            put("time", m.time); put("pkg", m.pkg); put("app", m.app); put("bereich", m.bereich)
            put("conv", m.conv); put("sender", m.sender); put("text", m.text)
        })
        return true
    }

    @Synchronized
    fun mark(pkg: String, conv: String, art: String, time: Long = System.currentTimeMillis()) {
        if (conv.isBlank()) return
        writableDatabase.insert("marks", null, ContentValues().apply {
            put("time", time); put("pkg", pkg); put("conv", conv); put("art", art)
        })
    }

    @Synchronized
    fun saveBriefing(text: String) {
        writableDatabase.insertWithOnConflict("briefing", null, ContentValues().apply {
            put("id", 1); put("created", System.currentTimeMillis()); put("text", text)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Briefing-Text und Zeitpunkt, oder null. */
    fun briefing(): Pair<Long, String>? =
        readableDatabase.rawQuery("SELECT created, text FROM briefing WHERE id=1", null).use {
            if (it.moveToFirst()) it.getLong(0) to it.getString(1) else null
        }

    // ------------------------------------------------------------------ Lesen

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM msgs", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun since(fromMs: Long, bereich: String? = null, app: String? = null, limit: Int = 300): List<Msg> {
        val where = StringBuilder("time>?")
        val args = mutableListOf(fromMs.toString())
        if (!bereich.isNullOrBlank() && bereich != "alle") { where.append(" AND bereich=?"); args.add(bereich) }
        if (!app.isNullOrBlank()) { where.append(" AND (LOWER(app) LIKE ? OR LOWER(pkg) LIKE ?)"); val q = "%" + app.lowercase() + "%"; args.add(q); args.add(q) }
        val out = ArrayList<Msg>()
        readableDatabase.rawQuery(
            "SELECT time,pkg,app,bereich,conv,sender,text FROM msgs WHERE $where ORDER BY time DESC LIMIT $limit",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) out.add(Msg(c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                c.getString(4), c.getString(5), c.getString(6)))
        }
        return out
    }

    private fun lastMark(pkg: String, conv: String, art: String): Long =
        readableDatabase.rawQuery("SELECT MAX(time) FROM marks WHERE pkg=? AND conv=? AND art=?", arrayOf(pkg, conv, art)).use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L
        }

    /**
     * Unterhaltungen (nur Chat-Apps), bei denen die letzte eingehende Nachricht NACH Lirims letzter Antwort kam.
     * «gelesen» = Lirim hat den Chat geöffnet, aber (soweit erkennbar) nicht geantwortet.
     */
    fun offen(fromMs: Long): List<Offen> {
        val res = ArrayList<Offen>()
        readableDatabase.rawQuery(
            """SELECT pkg, app, bereich, conv, MAX(time) AS t, COUNT(*) FROM msgs
               WHERE time>? AND conv<>'' AND pkg IN (${Watch.CHAT_APPS.joinToString(",") { "'$it'" }})
               GROUP BY pkg, conv ORDER BY t DESC""",
            arrayOf(fromMs.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val pkg = c.getString(0); val conv = c.getString(3); val last = c.getLong(4)
                val answered = lastMark(pkg, conv, "antwort")
                if (answered >= last) continue
                val read = lastMark(pkg, conv, "gelesen") >= last
                val n = readableDatabase.rawQuery("SELECT COUNT(*) FROM msgs WHERE pkg=? AND conv=? AND time>?",
                    arrayOf(pkg, conv, maxOf(answered, fromMs).toString())).use { k -> if (k.moveToFirst()) k.getInt(0) else 1 }
                val lastText = readableDatabase.rawQuery("SELECT text FROM msgs WHERE pkg=? AND conv=? ORDER BY time DESC LIMIT 1",
                    arrayOf(pkg, conv)).use { k -> if (k.moveToFirst()) k.getString(0) else "" }
                res.add(Offen(c.getString(1), c.getString(2), conv, last, lastText, n, read))
            }
        }
        return res
    }
}
