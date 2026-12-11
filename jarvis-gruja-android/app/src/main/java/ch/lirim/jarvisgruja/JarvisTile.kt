package ch.lirim.jarvisgruja

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Schalter «Jarvis» im Schnellmenü (dort, wo WLAN und Bluetooth sind).
 * An → Antippen schaltet die Bedienungshilfe aus (z. B. vor TWINT).
 * Aus → Antippen öffnet die Bedienungshilfe-Einstellungen zum Wiedereinschalten.
 */
class JarvisTile : TileService() {

    companion object {
        fun refresh(c: Context) {
            try { TileService.requestListeningState(c, ComponentName(c, JarvisTile::class.java)) } catch (_: Exception) {}
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        val on = JarvisService.instance != null
        qsTile?.apply {
            state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Jarvis"
            if (Build.VERSION.SDK_INT >= 29) subtitle = if (on) "Ndezur" else "Fikur (TWINT ok)"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val svc = JarvisService.instance
        if (svc != null) {
            svc.disableSelf()
            qsTile?.apply { state = Tile.STATE_INACTIVE; if (Build.VERSION.SDK_INT >= 29) subtitle = "Fikur (TWINT ok)"; updateTile() }
            return
        }
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 13, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
