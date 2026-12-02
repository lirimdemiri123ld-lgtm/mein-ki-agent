package ch.lirim.jarvis2

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Handy-Kalender (Samsung, Google, Outlook – alles, was im Android-Kalender ist) und Wetter. */
object DayInfo {

    data class Event(val begin: Long, val end: Long, val allDay: Boolean, val title: String, val where: String, val calendar: String)

    fun canReadCalendar(c: Context) = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun events(c: Context, from: Long, to: Long): List<Event> {
        if (!canReadCalendar(c)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from); ContentUris.appendId(it, to)
        }.build()
        val proj = arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.CALENDAR_DISPLAY_NAME)
        val out = ArrayList<Event>()
        c.contentResolver.query(uri, proj, null, null, CalendarContract.Instances.BEGIN + " ASC")?.use { k ->
            while (k.moveToNext()) {
                out.add(Event(k.getLong(0), k.getLong(1), k.getInt(2) == 1, k.getString(3).orEmpty(),
                    k.getString(4).orEmpty(), k.getString(5).orEmpty()))
            }
        }
        return out.distinctBy { "${it.begin}|${it.title}" }
    }

    fun startOfDay(ms: Long, plusDays: Int = 0): Long = Calendar.getInstance().apply {
        timeInMillis = ms; add(Calendar.DAY_OF_YEAR, plusDays)
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun eventsText(c: Context, tage: Int, abMorgen: Boolean = false): String {
        if (!canReadCalendar(c)) return "Kalender-Zugriff fehlt – Lirim muss ihn in Jarvis 2.0 erlauben."
        val now = System.currentTimeMillis()
        val from = if (abMorgen) startOfDay(now, 1) else startOfDay(now)
        val to = startOfDay(from, tage.coerceIn(1, 31))
        val ev = events(c, from, to)
        if (ev.isEmpty()) return "Keine Termine im Handy-Kalender."
        val day = SimpleDateFormat("EE dd.MM.", Locale.GERMAN)
        val hm = SimpleDateFormat("HH:mm", Locale.GERMAN)
        return ev.joinToString("\n") {
            val zeit = if (it.allDay) "ganztägig" else "${hm.format(Date(it.begin))}–${hm.format(Date(it.end))}"
            "${day.format(Date(it.begin))} $zeit · ${it.title}" +
                (if (it.where.isNotBlank()) " (${it.where})" else "") + " [${it.calendar}]"
        }
    }

    // ------------------------------------------------------------------ Wetter (Open-Meteo, ohne Schlüssel)

    private fun code(c: Int) = when (c) {
        0 -> "sonnig"; 1, 2 -> "leicht bewölkt"; 3 -> "bewölkt"; 45, 48 -> "Nebel"
        51, 53, 55, 56, 57 -> "Nieselregen"; 61, 63, 65, 66, 67, 80, 81, 82 -> "Regen"
        71, 73, 75, 77, 85, 86 -> "Schnee"; 95, 96, 99 -> "Gewitter"; else -> "wechselhaft"
    }

    /** Kurzer Wettersatz für Pratteln (dayOffset 0 = heute, 1 = morgen). Null, wenn offline. */
    fun weather(dayOffset: Int = 0, ort: String = "Pratteln", lat: Double = 47.52, lon: Double = 7.69): String? = try {
        val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=Europe%2FZurich&forecast_days=3")
        val con = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 5000; readTimeout = 5000 }
        val body = con.inputStream.bufferedReader().use { it.readText() }
        val d = Json.obj(body).obj("daily")!!
        fun num(k: String) = (d.list(k)[dayOffset] as Number).toDouble()
        val min = Math.round(num("temperature_2m_min")); val max = Math.round(num("temperature_2m_max"))
        val rain = Math.round(num("precipitation_probability_max"))
        "$ort ${code(num("weather_code").toInt())}, $min bis $max Grad" + if (rain >= 40) ", Regenrisiko $rain Prozent – Schirm mitnehmen." else "."
    } catch (e: Exception) { null }
}
