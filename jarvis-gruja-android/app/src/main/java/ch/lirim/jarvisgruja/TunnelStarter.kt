package ch.lirim.jarvisgruja

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock

/**
 * Startet den Tunnel in Termux selbst neu (RUN_COMMAND von Termux).
 * Voraussetzung, einmalig: Erlaubnis in Jarvis und der Einrichtungsbefehl in Termux ([TunnelRules.setupCommand]).
 */
object TunnelStarter {
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val MIN_GAP = 45_000L
    @Volatile private var last = 0L
    @Volatile private var watching = false

    fun allowed(c: Context) = c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun restart(c: Context, force: Boolean = false) {
        if (!allowed(c)) return
        val now = SystemClock.elapsedRealtime()
        if (!force && last > 0 && now - last < MIN_GAP) return
        last = now
        val i = Intent("com.termux.RUN_COMMAND")
            .setClassName("com.termux", "com.termux.app.RunCommandService")
            .putExtra("com.termux.RUN_COMMAND_PATH", TunnelRules.TERMUX_PREFIX + "/bin/bash")
            .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf(TunnelRules.SCRIPT))
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", TunnelRules.TERMUX_HOME)
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
        try {
            c.startForegroundService(i)
            ActionLog.add("Tuneli po riniset vetë")
        } catch (e: Exception) {
            ActionLog.add("Tuneli nuk u rinis: ${e.javaClass.simpleName}")
        }
    }

    /** Neues Netz (WLAN ↔ Mobilfunk, nach Funkloch): Tunnel kurz danach prüfen statt erst in 15 Minuten. */
    @Synchronized
    fun watchNetwork(c: Context) {
        if (watching) return
        try {
            c.getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = TunnelCheck.schedule(c, System.currentTimeMillis() + 40_000L)
                })
            watching = true
        } catch (_: Exception) {}
    }
}
