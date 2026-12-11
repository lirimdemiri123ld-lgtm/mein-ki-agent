package ch.lirim.jarvisgruja

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bewerbungsunterlagen (Lebenslauf, Zeugnisse, Diplome …), die Gruja einmal in Jarvis hochlädt.
 * Sie liegen nur auf dem Handy (App-Speicher). Claude kann sie lesen (als Bilder der Seiten)
 * und an eine E-Mail anhängen lassen.
 */
object Docs {
    private const val MAX_BYTES = 15L * 1024 * 1024

    fun dir(c: Context): File = File(c.filesDir, "dokumente").apply { mkdirs() }

    fun list(c: Context): List<File> = dir(c).listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun find(c: Context, name: String): File? {
        val q = name.trim().lowercase()
        if (q.isEmpty()) return null
        val all = list(c)
        return all.firstOrNull { it.name.lowercase() == q }
            ?: all.firstOrNull { it.name.lowercase().startsWith(q) }
            ?: all.firstOrNull { it.name.lowercase().contains(q) }
    }

    /** Kopiert eine vom Nutzer gewählte Datei in den Jarvis-Speicher. Gibt den Dateinamen zurück. */
    fun import(c: Context, uri: Uri): String {
        var name = "dokument"
        var size = -1L
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0) ?: name
                if (!it.isNull(1)) size = it.getLong(1)
            }
        }
        if (size > MAX_BYTES) throw IllegalStateException("Skedari është shumë i madh (maks. 15 MB).")
        name = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)
        var target = File(dir(c), name)
        var n = 2
        while (target.exists()) {
            val dot = name.lastIndexOf('.')
            target = File(dir(c), if (dot > 0) name.substring(0, dot) + " ($n)" + name.substring(dot) else "$name ($n)")
            n++
        }
        c.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        return target.name
    }

    fun describe(c: Context): String {
        val l = list(c)
        if (l.isEmpty()) return "Ende nuk ka dokumente. Ajo mund t'i ngarkojë në aplikacionin Jarvis, te «Dokumentet për aplikime»."
        val f = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
        return "Dokumentet për aplikime (${l.size}):\n" + l.joinToString("\n") {
            "• ${it.name} · ${kb(it.length())} · ngarkuar ${f.format(Date(it.lastModified()))}" +
                (if (isPdf(it)) " · ${pageCount(it)} faqe" else "")
        }
    }

    private fun kb(b: Long) = if (b > 1024 * 1024) String.format(Locale.US, "%.1f MB", b / 1048576.0) else "${b / 1024} KB"
    fun isPdf(f: File) = f.name.lowercase().endsWith(".pdf")
    fun isImage(f: File) = Regex("\\.(jpe?g|png|webp|heic)$", RegexOption.IGNORE_CASE).containsMatchIn(f.name)

    fun pageCount(f: File): Int = try {
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }
    } catch (_: Exception) { 0 }

    private fun jpeg(b: Bitmap): String {
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 72, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Seiten als JPEG (Base64), damit Claude sie lesen kann. [from] ab 1. */
    fun pages(f: File, from: Int, count: Int, width: Int = 1100): List<String> {
        if (isImage(f)) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, opts)
            var sample = 1
            while (opts.outWidth / (sample * 2) >= width) sample *= 2
            val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IllegalStateException("Fotoja nuk mund të lexohet.")
            return listOf(jpeg(bmp))
        }
        if (!isPdf(f)) throw IllegalStateException("Mund të lexohen vetëm PDF dhe foto (JPG/PNG).")
        val out = ArrayList<String>()
        ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                val start = (from - 1).coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
                val end = (start + count).coerceAtMost(r.pageCount)
                for (i in start until end) {
                    r.openPage(i).use { p ->
                        val h = (width.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        out.add(jpeg(bmp))
                        bmp.recycle()
                    }
                }
            }
        }
        return out
    }

    fun uri(c: Context, f: File): Uri = Uri.parse("content://" + c.packageName + ".docs/" + Uri.encode(f.name))

    /**
     * Öffnet eine neue E-Mail (oder eine andere App) mit den Dokumenten als Anhang.
     * Gesendet wird NICHT automatisch – das macht Claude danach über den Bildschirm, nach Rückfrage.
     */
    fun shareIntent(c: Context, files: List<File>, to: String, subject: String, body: String, pkg: String?): Intent {
        val uris = ArrayList(files.map { uri(c, it) })
        return Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (files.all { isPdf(it) }) "application/pdf" else "*/*"
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            if (to.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(to.trim()))
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
            clipData = android.content.ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
            if (!pkg.isNullOrBlank()) setPackage(pkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }.let { if (pkg.isNullOrBlank()) Intent.createChooser(it, "Dërgo me …").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION) else it }
    }
}
