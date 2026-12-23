package ch.lirim.jarvisgruja

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle

/**
 * Apps als Samsung-Pop-up (kleines Fenster) über Claude öffnen, statt Claude in den Hintergrund zu schicken.
 * Lässt eine App kein Pop-up zu, startet sie normal im Vollbild.
 */
object Popup {
    const val CLAUDE = "com.anthropic.claude"
    private const val WINDOWING_MODE_FREEFORM = 5

    private fun options(ctx: Context): Bundle? = try {
        val dm = ctx.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val o = ActivityOptions.makeBasic()
        o.setLaunchBounds(Rect((w * 0.05).toInt(), (h * 0.09).toInt(), (w * 0.95).toInt(), (h * 0.74).toInt()))
        o.toBundle().apply { putInt("android.activity.windowingMode", WINDOWING_MODE_FREEFORM) }
    } catch (_: Exception) {
        null
    }

    /** Nur wenn eingeschaltet und Claude gerade auf dem Bildschirm ist. */
    fun wanted(ctx: Context): Boolean {
        val svc = JarvisService.instance ?: return false
        return Prefs.popup(ctx) && svc.claudeVisible()
    }

    fun start(ctx: Context, intent: Intent, popup: Boolean) {
        val b = if (popup) options(ctx) else null
        if (b != null) {
            try {
                ctx.startActivity(intent, b)
                return
            } catch (e: Exception) {
                ActionLog.add("Dritarja e vogël nuk u lejua (${e.javaClass.simpleName}) – ekran i plotë")
            }
        }
        ctx.startActivity(intent)
    }
}

/** Auftrag fertig: kleine Fenster schliessen und Claude (gleicher Chat) wieder nach vorne holen. */
object Return {
    private val opened = LinkedHashSet<String>()
    @Volatile private var lastTouch = 0L

    /** Vor dem Öffnen einer App. Nach 10 Minuten Pause zählt es als neuer Auftrag. */
    fun begin() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTouch > 10 * 60_000L) synchronized(opened) { opened.clear() }
        lastTouch = now
    }

    fun openedPopup(pkg: String) { synchronized(opened) { opened.add(pkg) } }

    fun finish(svc: JarvisService): String {
        val pk = synchronized(opened) { opened.toList().also { opened.clear() } }
        if (pk.isNotEmpty() && !svc.closePopups(pk)) {
            // Letzter Ausweg: Startbildschirm (schliesst Pop-ups), dann Claude zurückholen
            svc.press("home")
            Thread.sleep(700)
        }
        repeat(3) {
            if (svc.claudeOnTop()) { ActionLog.add("Kthim te Claude"); return "Claude është përsëri përpara." }
            if (!svc.backToClaude()) return "Gabim: aplikacioni Claude nuk u gjet."
            Thread.sleep(1200)
        }
        return if (svc.claudeOnTop()) { ActionLog.add("Kthim te Claude"); "Claude është përsëri përpara." }
        else "Gabim: Claude nuk doli përpara. Provo taste «home», pastaj zurueck_zu_claude."
    }
}
