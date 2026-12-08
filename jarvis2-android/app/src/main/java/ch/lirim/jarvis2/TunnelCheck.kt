package ch.lirim.jarvis2

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Prüft, ob Claude das Handy wirklich erreicht: ruft die eigene Tunnel-Adresse von aussen auf (/health, ohne Schlüssel).
 * Läuft beim Öffnen der App, alle 30 Minuten und abends gegen 21 Uhr; warnt per Mitteilung, wenn der Tunnel aus ist.
 */
object TunnelCheck {
    private const val CHANNEL = "jarvis_tunnel"
    private const val CHANNEL_QUIET = "jarvis_tunnel_still"
    private const val NOTIF_ID = 4713

    private fun p(c: Context) = c.getSharedPreferences("jarvis2_tunnel", Context.MODE_PRIVATE)

    fun state(c: Context): TunnelRules.State =
        if (Prefs.tunnelUrl(c).isEmpty()) TunnelRules.State.KEINE_ADRESSE
        else try { TunnelRules.State.valueOf(p(c).getString("state", null) ?: "UNBEKANNT") } catch (_: Exception) { TunnelRules.State.UNBEKANNT }

    fun statusLine(c: Context): String {
        val t = p(c).getLong("time", 0L)
        val at = if (t == 0L) "" else " (geprüft ${SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(t))})"
        return when (state(c)) {
            TunnelRules.State.OK -> "✅ Tunnel läuft – Claude erreicht dein Handy$at"
            TunnelRules.State.AUS -> "❌ Tunnel ist AUS – unter 2 neu starten$at"
            TunnelRules.State.OFFLINE -> "❌ Kein Internet – Claude erreicht dein Handy nicht$at"
            TunnelRules.State.KEINE_ADRESSE -> "⚪ Tunnel-Adresse fehlt – unter 2"
            TunnelRules.State.UNBEKANNT -> "⏳ Tunnel wird geprüft …"
        }
    }

    /** Neue Adresse gespeichert: altes Ergebnis gilt nicht mehr. */
    fun reset(c: Context) = p(c).edit().remove("state").remove("time").putInt("fails", 0).apply()

    private fun online(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun probe(c: Context): TunnelRules.State {
        val url = Prefs.tunnelUrl(c)
        if (url.isEmpty()) return TunnelRules.State.KEINE_ADRESSE
        return try {
            val con = (URL("$url/health").openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000; readTimeout = 5000; useCaches = false
                setRequestProperty("ngrok-skip-browser-warning", "1")
            }
            try {
                val code = con.responseCode
                val body = (if (code < 400) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                TunnelRules.classify(code, body)
            } finally { con.disconnect() }
        } catch (e: Exception) {
            if (online(c)) TunnelRules.State.AUS else TunnelRules.State.OFFLINE
        }
    }

    /** Prüft, speichert das Ergebnis, warnt falls nötig und stellt die nächste Prüfung. Nicht im Haupt-Thread aufrufen. */
    @Synchronized
    fun run(context: Context): TunnelRules.State {
        val c = context.applicationContext
        McpHub.ensure(c)
        val old = state(c)
        val s = probe(c)
        val now = System.currentTimeMillis()
        val fails = if (s == TunnelRules.State.AUS) p(c).getInt("fails", 0) + 1 else 0
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val today = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        val eveningPending = hour == TunnelRules.EVENING_HOUR && p(c).getInt("evening", 0) != today
        val alert = TunnelRules.alert(s, fails, eveningPending)

        val ed = p(c).edit().putString("state", s.name).putLong("time", now).putInt("fails", fails)
        if (eveningPending && (s == TunnelRules.State.OK || alert != TunnelRules.Alert.KEINE)) ed.putInt("evening", today)
        ed.apply()

        if (s != old) when (s) {
            TunnelRules.State.OK -> ActionLog.add("Tunnel läuft")
            TunnelRules.State.AUS -> ActionLog.add("Tunnel antwortet nicht")
            TunnelRules.State.OFFLINE -> ActionLog.add("Kein Internet")
            else -> {}
        }
        if (s == TunnelRules.State.OK || s == TunnelRules.State.KEINE_ADRESSE) c.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        if (alert != TunnelRules.Alert.KEINE) warn(c, alert, TunnelRules.quiet(hour))
        schedule(c, TunnelRules.nextCheck(now, fails))
        return s
    }

    fun schedule(c: Context, at: Long = System.currentTimeMillis() + 60_000L) {
        val pi = PendingIntent.getBroadcast(c, 31, Intent(c, TunnelCheckReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun warn(c: Context, alert: TunnelRules.Alert, quiet: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis Tunnel", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_QUIET, "Jarvis Tunnel (nachts, still)", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(c, 32, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val off = alert == TunnelRules.Alert.TUNNEL_AUS
        val text = if (off) "Ohne Tunnel gibt es kein Briefing von Claude. Antippen, dann unter 2 den Befehl kopieren und in Termux starten."
            else "Dein Handy ist offline. Ohne Internet gibt es morgen kein Briefing von Claude."
        nm.cancel(NOTIF_ID)
        nm.notify(NOTIF_ID, Notification.Builder(c, if (quiet) CHANNEL_QUIET else CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(if (off) "Claude erreicht dein Handy nicht" else "Kein Internet")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }
}

class TunnelCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread {
            try { TunnelCheck.run(context) } catch (e: Exception) {
                ActionLog.add("Tunnel-Prüfung: ${e.message}")
                TunnelCheck.schedule(context, System.currentTimeMillis() + 30 * 60_000L)
            } finally { pending.finish() }
        }.start()
    }
}
