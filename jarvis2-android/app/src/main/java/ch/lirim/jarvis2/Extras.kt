package ch.lirim.jarvis2

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Base64
import android.view.Gravity
import android.view.WindowManager
import android.webkit.MimeTypeMap
import android.widget.FrameLayout
import android.widget.TextView
import java.io.File

// =====================================================================================
// Stopp: Lirim kann einen laufenden Auftrag über die Benachrichtigung «Jarvis arbeitet» abbrechen.
// =====================================================================================

object StopFlag {
    private const val HOLD_MS = 20_000L
    @Volatile private var at = 0L

    fun request() { at = SystemClock.elapsedRealtime() }
    fun active(): Boolean = at > 0 && SystemClock.elapsedRealtime() - at < HOLD_MS
    fun clear() { at = 0L }

    const val MSG = "STOPP: Lirim hat «Stopp» gedrückt. Auftrag abgebrochen – nichts mehr bedienen. " +
        "Rufe zurueck_zu_claude mit einer kurzen ansage auf und frag Lirim, wie es weitergehen soll."
}

object WorkNotice {
    private const val CHANNEL = "jarvis_arbeitet"
    private const val ID = 4712

    /** Leise Benachrichtigung mit «Stopp»-Knopf, solange Jarvis Apps bedient. Verschwindet nach 3 Min. von selbst. */
    fun show(c: Context) {
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis arbeitet", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getBroadcast(c, 21, Intent(c, StopReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_pause)
                .setContentTitle("Jarvis arbeitet …")
                .setContentText("Antippen oder «Stopp», um den Auftrag abzubrechen.")
                .setContentIntent(stop)
                .addAction(Notification.Action.Builder(null, "Stopp", stop).build())
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setTimeoutAfter(3 * 60_000L)
                .build()
            nm.notify(ID, n)
        } catch (_: Exception) {}
    }

    fun hide(c: Context) {
        try { c.getSystemService(NotificationManager::class.java).cancel(ID) } catch (_: Exception) {}
    }
}

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        StopFlag.request()
        WorkNotice.hide(context)
        ActionLog.add("⛔ Stopp gedrückt – Auftrag wird abgebrochen")
    }
}

// =====================================================================================
// Dateien auf dem Handy finden und an andere Apps weitergeben
// =====================================================================================

object PhoneFiles {
    data class Found(val file: File, val where: String)

    /** «Alle Dateien»-Zugriff erteilt? Nötig für PDFs, Kalenderdateien usw. (Bilder gehen auch ohne). */
    fun allowed(): Boolean = try { Environment.isExternalStorageManager() } catch (_: Exception) { false }

    const val NEED = "Jarvis 2.0 darf noch nicht auf Dateien zugreifen. Lirim muss in Jarvis 2.0 unter «1 Zugriff erlauben» " +
        "auf «Dateien erlauben» tippen und «Zugriff auf alle Dateien» einschalten."

    private fun root() = Environment.getExternalStorageDirectory()

    /** Ordner, in denen heruntergeladene und empfangene Dateien landen – neueste zuerst durchsucht. */
    private fun folders(): List<Pair<File, String>> {
        val r = root()
        val wa = File(r, "Android/media/com.whatsapp/WhatsApp/Media")
        return listOf(
            File(r, Environment.DIRECTORY_DOWNLOADS) to "Downloads",
            File(r, Environment.DIRECTORY_DOCUMENTS) to "Dokumente",
            File(wa, "WhatsApp Documents") to "WhatsApp Dokumente",
            File(wa, "WhatsApp Images") to "WhatsApp Bilder",
            File(r, Environment.DIRECTORY_PICTURES) to "Bilder",
            File(r, Environment.DIRECTORY_DCIM) to "Kamera",
        )
    }

    private fun walk(dir: File, depth: Int, out: MutableList<File>) {
        if (depth > 3 || out.size > 3000) return
        val list = try { dir.listFiles() } catch (_: Exception) { null } ?: return
        for (f in list) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) { if (f.name != "Sent" && f.name != "Private") walk(f, depth + 1, out) } else out.add(f)
        }
    }

    /** Dateien nach Änderungsdatum, neueste zuerst; optional nach Namensteil und Endungen gefiltert. */
    fun search(nameHint: String?, endings: Set<String>?, limit: Int = 10): List<Found> {
        val hint = nameHint?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "null" }
        val out = mutableListOf<Found>()
        for ((dir, label) in folders()) {
            val files = mutableListOf<File>()
            walk(dir, 0, files)
            for (f in files) {
                val n = f.name.lowercase()
                if (endings != null && endings.none { n.endsWith(".$it") }) continue
                if (hint != null && !n.contains(hint) && Fuzzy.score(hint, n) < 70) continue
                out.add(Found(f, label))
            }
        }
        return out.sortedByDescending { it.file.lastModified() }.take(limit)
    }

    fun mime(f: File): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: when (f.extension.lowercase()) {
            "ics" -> "text/calendar"
            else -> "application/octet-stream"
        }

    fun ageText(f: File): String {
        val min = (System.currentTimeMillis() - f.lastModified()) / 60_000
        return when {
            min < 60 -> "vor $min Min."
            min < 48 * 60 -> "vor ${min / 60} Std."
            else -> "vor ${min / 1440} Tagen"
        }
    }

    fun uriFor(c: Context, f: File): Uri =
        Uri.Builder().scheme("content").authority(c.packageName + ".files").appendPath("f").appendPath(f.absolutePath).build()

    /** Bild laden und für Claude verkleinern (lesbar, aber sparsam). */
    fun imageB64(c: Context, uri: Uri, maxPx: Int = 1400): String =
        Base64.encodeToString(ContactPhoto.jpeg(ContactPhoto.load(c, uri, maxPx), 75), Base64.NO_WRAP)

    /** PDF-Seiten als Bilder. Gibt (Seitenzahl, Bilder) zurück. */
    fun pdfPages(f: File, first: Int, count: Int): Pair<Int, List<String>> {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                val total = r.pageCount
                val imgs = mutableListOf<String>()
                for (i in (first - 1).coerceAtLeast(0) until minOf(total, first - 1 + count)) {
                    r.openPage(i).use { p ->
                        val w = 1240
                        val h = (p.height.toFloat() / p.width * w).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        imgs.add(Base64.encodeToString(ContactPhoto.jpeg(bmp, 70), Base64.NO_WRAP))
                        bmp.recycle()
                    }
                }
                return total to imgs
            }
        }
    }
}

/**
 * Gibt einzelne Dateien (nur aus dem freigegebenen Speicher, nie aus App-Daten) an die Ziel-App weiter,
 * z. B. an WhatsApp beim Teilen. Nicht exportiert – Zugriff nur über einmalige Freigabe beim Teilen.
 */
class FileShareProvider : ContentProvider() {
    private fun file(uri: Uri): File? {
        val p = uri.pathSegments
        if (p.size < 2 || p[0] != "f") return null
        val f = File(p.drop(1).joinToString("/", prefix = if (p[1].startsWith("/")) "" else "/")).canonicalFile
        val root = Environment.getExternalStorageDirectory().canonicalPath
        if (!f.path.startsWith("$root/") || f.path.startsWith("$root/Android/data") || !f.isFile) return null
        return f
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = file(uri)?.let { PhoneFiles.mime(it) }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = file(uri) ?: throw java.io.FileNotFoundException("Nicht erlaubt")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
        val f = file(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols)
        c.addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } })
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}

// =====================================================================================
// «Zeigen»: markiert eine Stelle auf dem Bildschirm, damit Lirim (oder sein Vater) selbst tippt.
// =====================================================================================

object Marker {
    private val main = Handler(Looper.getMainLooper())

    fun show(svc: JarvisService, r: Rect, label: String, seconds: Int): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        var ok = false
        main.post {
            try {
                val wm = svc.getSystemService(WindowManager::class.java)
                val pad = 18
                val frame = FrameLayout(svc)
                val box = android.view.View(svc).apply {
                    background = GradientDrawable().apply {
                        setColor(Color.argb(40, 255, 102, 0)); setStroke(10, Color.rgb(255, 102, 0)); cornerRadius = 28f
                    }
                }
                val w = r.width() + 2 * pad
                val h = r.height() + 2 * pad
                frame.addView(box, FrameLayout.LayoutParams(w, h).apply { leftMargin = r.left - pad; topMargin = r.top - pad })
                if (label.isNotBlank()) {
                    val tv = TextView(svc).apply {
                        text = label
                        textSize = 18f
                        setTextColor(Color.WHITE)
                        setPadding(28, 16, 28, 16)
                        background = GradientDrawable().apply { setColor(Color.rgb(255, 102, 0)); cornerRadius = 24f }
                    }
                    val above = r.top > 260
                    frame.addView(tv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.TOP or Gravity.START
                        leftMargin = (r.left - pad).coerceAtLeast(16)
                        topMargin = if (above) r.top - pad - 150 else r.bottom + pad + 20
                    })
                }
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT)
                lp.gravity = Gravity.TOP or Gravity.START
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                wm.addView(frame, lp)
                ok = true
                main.postDelayed({ try { wm.removeView(frame) } catch (_: Exception) {} }, seconds.coerceIn(2, 30) * 1000L)
            } catch (_: Exception) {
                ok = false
            }
            done.countDown()
        }
        done.await(3, java.util.concurrent.TimeUnit.SECONDS)
        return ok
    }
}

// =====================================================================================
// Rezepte: gelungene Abläufe merken und wieder abspielen
// =====================================================================================

object Recipes {
    private fun p(c: Context) = c.getSharedPreferences("jarvis2_rezepte", Context.MODE_PRIVATE)

    fun key(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")

    fun save(c: Context, name: String, desc: String, steps: List<JMap>) {
        p(c).edit().putString(key(name), Json.write(jobj("name" to name.trim(), "beschreibung" to desc, "schritte" to steps.toMutableList()))).apply()
    }

    fun get(c: Context, name: String): JMap? {
        val all = p(c).all
        val k = key(name)
        val raw = (all[k] ?: all.entries.firstOrNull { Fuzzy.score(k, it.key) >= 75 }?.value) as? String ?: return null
        return Json.obj(raw)
    }

    fun delete(c: Context, name: String): Boolean {
        val r = get(c, name) ?: return false
        p(c).edit().remove(key(r.str("name"))).apply()
        return true
    }

    fun list(c: Context): String {
        val l = p(c).all.values.mapNotNull { (it as? String)?.let { s -> Json.obj(s) } }
        if (l.isEmpty()) return "Noch keine Rezepte gespeichert."
        return "Gespeicherte Rezepte:\n" + l.sortedBy { it.str("name").lowercase() }.joinToString("\n") {
            "- ${it.str("name")}: ${it.str("beschreibung")} (${it.objs("schritte").size} Schritte; Platzhalter: " +
                (Regex("\\{(\\w+)\\}").findAll(Json.write(it["schritte"])).map { m -> m.groupValues[1] }.toSet().joinToString().ifEmpty { "keine" }) + ")"
        }
    }

    /** Setzt {platzhalter} in allen Textwerten der Schritte ein. */
    fun fill(steps: List<JMap>, values: JMap): List<JMap> = steps.map { s ->
        LinkedHashMap<String, Any?>().apply {
            for ((k, v) in s) put(k, if (v is String) Regex("\\{(\\w+)\\}").replace(v) { m -> values[m.groupValues[1]]?.toString() ?: m.value } else v)
        }
    }
}
