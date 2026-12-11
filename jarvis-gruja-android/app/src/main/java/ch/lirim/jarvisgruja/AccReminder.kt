package ch.lirim.jarvisgruja

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Erinnert, wenn die Bedienungshilfe (z. B. wegen TWINT) länger als 15 Minuten aus ist. */
object AccReminder {
    private const val CHANNEL = "jarvis_status"
    private const val NOTIF_ID = 4711
    private const val DELAY_MS = 15 * 60 * 1000L

    private fun pi(c: Context) = PendingIntent.getBroadcast(c, 11, Intent(c, AccReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + DELAY_MS, pi(c))
    }

    fun cancel(c: Context) {
        c.getSystemService(AlarmManager::class.java).cancel(pi(c))
        c.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }

    fun show(c: Context) {
        if (JarvisService.instance != null) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Jarvis – statusi", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 12,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Ndihma e qasjes e Jarvis është e fikur")
            .setContentText("Mbarove me TWINT? Prek për ta ndezur – ose çelësin «Jarvis» në menunë e shpejtë.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, n)
    }
}

class AccReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) = AccReminder.show(context)
}
