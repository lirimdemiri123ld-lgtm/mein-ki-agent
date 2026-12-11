package ch.lirim.jarvis2

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Termine in den Samsung-/Google-Kalender eintragen, mit Erinnerung (Standard: 1 Tag vorher). */
object CalendarWrite {
    const val MARK = "[Jarvis]"

    fun canWrite(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun calendarId(c: Context): Long? {
        val proj = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
        val sel = CalendarContract.Calendars.VISIBLE + "=1 AND " + CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + ">=" +
            CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
        var best: Long? = null
        var bestScore = -1
        c.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, sel, null, null)?.use { k ->
            while (k.moveToNext()) {
                val type = k.getString(2) ?: ""
                var score = 0
                if (!k.isNull(1) && k.getInt(1) == 1) score += 2
                if (type == "com.google") score += 1
                if (score > bestScore) { bestScore = score; best = k.getLong(0) }
            }
        }
        return best
    }

    fun add(c: Context, title: String, date: String, time: String, minutes: Int, place: String, note: String, daysBefore: Int): String {
        if (!canWrite(c)) return "Fehler: Jarvis darf nicht in den Kalender schreiben. In Jarvis: «Kalender & Mitteilungen erlauben» → «Zulassen»."
        val calId = calendarId(c) ?: return "Fehler: Kein beschreibbarer Kalender gefunden."
        val df = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN).apply { isLenient = false }
        val day = try { df.parse(date.trim())!! } catch (e: Exception) { return "Fehler: Datum bitte als TT.MM.JJJJ." }
        val allDay = time.isBlank()
        val cal = Calendar.getInstance()
        cal.time = day
        val v = ContentValues()
        if (allDay) {
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            utc.clear(); utc.set(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
            v.put(CalendarContract.Events.DTSTART, utc.timeInMillis)
            v.put(CalendarContract.Events.DTEND, utc.timeInMillis + 86_400_000L)
            v.put(CalendarContract.Events.ALL_DAY, 1)
            v.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC")
        } else {
            val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(time.trim()) ?: return "Fehler: Uhrzeit bitte als HH:MM."
            cal.set(Calendar.HOUR_OF_DAY, m.groupValues[1].toInt()); cal.set(Calendar.MINUTE, m.groupValues[2].toInt())
            v.put(CalendarContract.Events.DTSTART, cal.timeInMillis)
            v.put(CalendarContract.Events.DTEND, cal.timeInMillis + minutes.coerceIn(5, 24 * 60) * 60_000L)
            v.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
        }
        v.put(CalendarContract.Events.CALENDAR_ID, calId)
        v.put(CalendarContract.Events.TITLE, title.trim())
        if (place.isNotBlank()) v.put(CalendarContract.Events.EVENT_LOCATION, place.trim())
        v.put(CalendarContract.Events.DESCRIPTION, (note.trim() + "\n" + MARK).trim())
        v.put(CalendarContract.Events.HAS_ALARM, 1)
        val uri = c.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return "Fehler: Termin konnte nicht gespeichert werden."
        val id = uri.lastPathSegment!!.toLong()
        val rems = mutableListOf<Int>()
        if (daysBefore > 0) rems.add(daysBefore * 24 * 60)
        if (!allDay) rems.add(120)
        for (r in rems) {
            val rv = ContentValues()
            rv.put(CalendarContract.Reminders.EVENT_ID, id)
            rv.put(CalendarContract.Reminders.MINUTES, r)
            rv.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            c.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rv)
        }
        val when_ = if (allDay) "${df.format(day)} (ganztägig)" else "${df.format(day)} um ${time.trim()}"
        return "Termin gespeichert (Nr. $id): «${title.trim()}», $when_" +
            (if (place.isNotBlank()) ", ${place.trim()}" else "") +
            ". Erinnerung: " + (if (daysBefore > 0) "$daysBefore Tag(e) vorher" else "keine Vortages-Erinnerung") +
            (if (!allDay) " und 2 Stunden vorher" else "") + "."
    }

    fun delete(c: Context, id: Long): String {
        if (!canWrite(c)) return "Fehler: keine Kalender-Berechtigung."
        var desc = ""
        val u = android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
        c.contentResolver.query(u, arrayOf(CalendarContract.Events.DESCRIPTION), null, null, null)?.use { if (it.moveToFirst()) desc = it.getString(0) ?: "" }
        if (!desc.contains(MARK)) return "Fehler: Ich lösche nur Termine, die Jarvis selbst erstellt hat."
        return if (c.contentResolver.delete(u, null, null) > 0) "Termin gelöscht." else "Fehler: Termin nicht gefunden."
    }
}
