package ch.lirim.jarvisgruja

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Sprechender Briefing-Wecker.
 * Standard: Mo–Fr 07:30, Sa 10:00, So 20:00 (Vorschau auf die Woche). Zeiten in der App änderbar.
 * Claude schreibt kurz vorher per Werkzeug «briefing_speichern» den Text; fehlt er, baut Jarvis ein kurzes Briefing selbst.
 */
object Briefing {
    private const val CHANNEL = "jarvis_briefing"
    const val NOTIF_ID = 4712
    /** Ein von Claude gespeichertes Briefing gilt so lange als aktuell. */
    private const val FRESH_MS = 4 * 60 * 60 * 1000L

    private fun parse(hm: String): Pair<Int, Int>? {
        val m = Regex("^(\\d{1,2})[:.](\\d{2})$").find(hm.trim()) ?: return null
        val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h to min else null
    }

    private fun timeFor(c: Context, dow: Int): Pair<Int, Int>? = when (dow) {
        Calendar.SATURDAY -> parse(Prefs.briefSamstag(c))
        Calendar.SUNDAY -> parse(Prefs.briefSonntag(c))
        else -> parse(Prefs.briefWerktag(c))
    }

    /** Nächster Briefing-Zeitpunkt (ms) oder null, wenn alle Tage aus sind. */
    fun next(c: Context, after: Long = System.currentTimeMillis()): Long? {
        for (d in 0..7) {
            val cal = Calendar.getInstance().apply { timeInMillis = after; add(Calendar.DAY_OF_YEAR, d) }
            val t = timeFor(c, cal.get(Calendar.DAY_OF_WEEK)) ?: continue
            cal.set(Calendar.HOUR_OF_DAY, t.first); cal.set(Calendar.MINUTE, t.second)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis > after + 1000) return cal.timeInMillis
        }
        return null
    }

    fun nextText(c: Context): String {
        val n = next(c) ?: return "Briefing është i fikur."
        return "Briefing-u i ardhshëm: " + SimpleDateFormat("EEEE dd.MM. 'në' HH:mm", Locale("sq")).format(Date(n))
    }

    private fun alarmPi(c: Context) = PendingIntent.getBroadcast(c, 21, Intent(c, BriefingReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(alarmPi(c))
        val at = next(c) ?: return
        try {
            if (am.canScheduleExactAlarms()) {
                val show = PendingIntent.getActivity(c, 22, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), alarmPi(c))
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmPi(c))
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmPi(c))
        }
    }

    /** Weckt: Vollbild-Benachrichtigung, die das Vorlese-Fenster öffnet. */
    fun ring(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis Briefing", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Zgjues me briefing ditor"
            setSound(null, null)
            setBypassDnd(true)
        })
        val open = Intent(c, BriefingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val full = PendingIntent.getActivity(c, 23, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(greeting())
            .setContentText("Briefing-u yt është gati – në Claude thuaj: «Më lexo briefing-un».")
            .setCategory(Notification.CATEGORY_ALARM)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, n)
        try { c.startActivity(open) } catch (_: Exception) { /* Hintergrund-Start nicht erlaubt → Vollbild-Benachrichtigung übernimmt */ }
    }

    fun greeting(now: Long = System.currentTimeMillis()): String {
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        return when {
            h < 11 -> "Mirëmëngjes"
            h < 17 -> "Përshëndetje"
            else -> "Mirëmbrëma"
        }
    }

    private fun isSundayEvening(now: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        return cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && cal.get(Calendar.HOUR_OF_DAY) >= 15
    }

    /** Text zum Vorlesen: Claudes Briefing, falls frisch – sonst das lokale Kurz-Briefing. Läuft im Hintergrund-Thread. */
    fun textToSpeak(c: Context): String {
        val b = try { Store.get(c).briefing() } catch (_: Exception) { null }
        if (b != null && System.currentTimeMillis() - b.first < FRESH_MS && b.second.isNotBlank()) return b.second
        return localBriefing(c)
    }

    /** Ersatz-Briefing ohne Claude: Datum, Wetter, Termine, offene Nachrichten, Rechnungs-Hinweise. */
    fun localBriefing(c: Context): String {
        val now = System.currentTimeMillis()
        val sundayEvening = isSundayEvening(now)
        val sb = StringBuilder()
        val datum = SimpleDateFormat("EEEE, d MMMM", Locale("sq")).format(Date(now))
        if (sundayEvening) {
            sb.append("Mirëmbrëma. Ja një vështrim për javën e re. ")
        } else {
            sb.append(greeting(now)).append(", si ke fjetur? Sot është ").append(datum).append(". ")
        }
        DayInfo.weather(if (sundayEvening) 1 else 0)?.let { sb.append(if (sundayEvening) "Moti nesër: " else "Moti: ").append(it).append(" ") }

        val from = if (sundayEvening) DayInfo.startOfDay(now, 1) else DayInfo.startOfDay(now)
        val to = DayInfo.startOfDay(from, if (sundayEvening) 5 else 1)
        val ev = DayInfo.events(c, from, to)
        val hm = SimpleDateFormat("HH:mm", Locale.GERMAN)
        val dn = SimpleDateFormat("EEEE", Locale("sq"))
        if (ev.isEmpty()) sb.append(if (sundayEvening) "Për këtë javë nuk ka takime. " else "Sot nuk ka takime. ")
        else {
            sb.append(if (sundayEvening) "Takimet e tua këtë javë: " else "Takimet e tua sot: ")
            sb.append(ev.take(8).joinToString("; ") {
                (if (sundayEvening) dn.format(Date(it.begin)) + " " else "") +
                    (if (it.allDay) "" else "në " + hm.format(Date(it.begin)) + " ") + it.title
            }).append(". ")
        }

        val store = Store.get(c)
        val offen = store.offen(now - 3 * 86_400_000L)
        for (bereich in listOf(Watch.PRIVAT, Watch.BERUFLICH)) {
            val o = offen.filter { it.bereich == bereich }
            if (o.isEmpty()) continue
            sb.append(if (bereich == Watch.PRIVAT) "Presin ende përgjigje: " else "Punë të hapura: ")
            sb.append(o.take(5).joinToString(", ") { it.conv }).append(". ")
        }
        val rechnungen = store.since(now - 30 * 86_400_000L).filter {
            (it.pkg == "com.swisscom.myswisscom" || it.pkg == "ch.salt.my") && Regex("rechnung|fällig|zahl", RegexOption.IGNORE_CASE).containsMatchIn(it.text + it.sender)
        }
        if (rechnungen.isNotEmpty()) sb.append("Kujdes: ").append(rechnungen.map { it.app }.distinct().joinToString(" dhe "))
            .append(" të ka dërguar një faturë – kontrollo nëse është paguar. ")
        try { sb.append(RavGoal.sentence(store.aplikimeMuaj(now).size, now)).append(" ") } catch (_: Exception) {}
        val todos = store.openTodos()
        if (todos.isNotEmpty()) sb.append("Në listën e detyrave: ").append(todos.take(5).joinToString("; ") { it.text.trimEnd('.') }).append(". ")
        sb.append("Ky ishte briefing-u i shkurtër nga Jarvis. ").append(if (sundayEvening) "Mbrëmje të mbarë!" else "Ditë të mbarë!")
        return sb.toString()
    }

    val ALARM_AUDIO: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
}

class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Briefing.ring(context)
        Briefing.schedule(context) // gleich den nächsten Termin stellen
    }
}

/** Nach Neustart oder App-Update: Wecker neu stellen und Server starten. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Briefing.schedule(context)
        McpHub.ensure(context)
        TunnelCheck.schedule(context)
    }
}
