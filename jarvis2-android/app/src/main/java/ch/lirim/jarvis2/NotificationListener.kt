package ch.lirim.jarvis2

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Liest Benachrichtigungen mit.
 *  - Die letzten 60 (alle Apps ausser gesperrten) im Arbeitsspeicher für «Was ist neu?».
 *  - Die Apps aus [Watch] zusätzlich DAUERHAFT im [Store] – das ist der Verlauf fürs Briefing.
 * Läuft unabhängig von der Bedienungshilfe, also auch wenn diese wegen TWINT ausgeschaltet ist.
 */
class NotificationListener : NotificationListenerService() {

    data class Item(val time: Long, val app: String, val title: String, val text: String)

    companion object {
        private val items = ArrayDeque<Item>()
        @Volatile var instance: NotificationListener? = null

        fun hasAccess(c: Context): Boolean {
            val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(c, NotificationListener::class.java).flattenToString()
            return flat.split(":").any { it.equals(me, ignoreCase = true) }
        }

        fun asText(limit: Int): String {
            val list = synchronized(items) { items.take(limit) }
            if (list.isEmpty()) return "Keine neuen Benachrichtigungen gespeichert (seit Jarvis 2.0 läuft)."
            val f = SimpleDateFormat("dd.MM. HH:mm", Locale.GERMAN)
            return "Neueste Benachrichtigungen:\n" + list.joinToString("\n") {
                "${f.format(Date(it.time))} · ${it.app} · ${it.title}: ${it.text}"
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        McpHub.ensure(this)
        Briefing.schedule(this)
        TunnelCheck.schedule(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        McpHub.ensure(this)
        if (Safety.blocked(n.packageName)) return
        if (n.isOngoing) return
        val ex = n.notification.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString()?.trim()?.replace("\n", " ").orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val app = Apps.labelFor(this, n.packageName)
        synchronized(items) {
            items.removeAll { it.app == app && it.title == title && it.text == text }
            items.addFirst(Item(n.postTime, app, title, text.take(300)))
            while (items.size > 60) items.removeLast()
        }
        try { persist(n, app, title, text) } catch (e: Exception) { ActionLog.add("Mitschreiben fehlgeschlagen: ${e.message}") }
    }

    /** Speichert Nachrichten der gewählten Apps dauerhaft und erkennt eigene Antworten. */
    private fun persist(n: StatusBarNotification, app: String, title: String, text: String) {
        val pkg = n.packageName
        if (!Watch.watched(pkg)) return
        val notif = n.notification
        // Sammel-Benachrichtigungen («5 neue Nachrichten») überspringen – die einzelnen kommen separat
        if (notif.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = notif.extras
        val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val summary = ex.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString().orEmpty()
        val bereich = Watch.bereich(pkg, sub, summary, title)
        val conv = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: title).trim()
        val store = Store.get(this)

        // Chat-Apps (WhatsApp, SMS, Teams) liefern einzelne Nachrichten mit Absender und Zeit
        val msgs = messagingStyle(ex)
        if (msgs.isNotEmpty()) {
            for ((time, sender, body) in msgs) {
                if (sender == null) continue // eigene Nachricht
                store.add(Store.Msg(time, pkg, app, bereich, conv, sender, body.take(1000)))
            }
            // Ist die letzte Nachricht im Verlauf von Lirim selbst? Dann hat er geantwortet (z. B. direkt aus der Benachrichtigung).
            val last = msgs.maxByOrNull { it.first }
            if (last != null && last.second == null) store.mark(pkg, conv, "antwort", last.first)
            return
        }
        val body = if (text.isNotEmpty()) text else title
        store.add(Store.Msg(n.postTime, pkg, app, bereich, if (pkg in Watch.CHAT_APPS) conv else "", title, body.take(1000)))
    }

    /** (Zeit, Absender oder null = Lirim selbst, Text) aus einer MessagingStyle-Benachrichtigung. */
    private fun messagingStyle(ex: Bundle): List<Triple<Long, String?, String>> {
        @Suppress("DEPRECATION")
        val arr: Array<Parcelable> = ex.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        val out = ArrayList<Triple<Long, String?, String>>()
        for (p in arr) {
            val b = p as? Bundle ?: continue
            val body = b.getCharSequence("text")?.toString()?.trim()?.replace("\n", " ") ?: continue
            if (body.isEmpty()) continue
            val time = b.getLong("time", System.currentTimeMillis())
            @Suppress("DEPRECATION")
            val person = b.getParcelable<android.app.Person>("sender_person")
            val sender = person?.name?.toString() ?: b.getCharSequence("sender")?.toString()
            out.add(Triple(time, sender, body))
        }
        return out
    }

    override fun onListenerDisconnected() {
        instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        val n = sbn ?: return
        if (n.packageName !in Watch.CHAT_APPS) return
        // App hat die Benachrichtigung selbst entfernt bzw. Lirim hat sie angetippt → Chat wurde geöffnet/gelesen
        if (reason != REASON_APP_CANCEL && reason != REASON_CLICK) return
        val ex = n.notification.extras
        val conv = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))
            ?.toString()?.trim().orEmpty()
        try { Store.get(this).mark(n.packageName, conv, "gelesen") } catch (_: Exception) {}
    }
}
