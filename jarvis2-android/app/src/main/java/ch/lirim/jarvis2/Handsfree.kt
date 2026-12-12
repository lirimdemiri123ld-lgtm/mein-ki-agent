package ch.lirim.jarvis2

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Apps als Samsung-Pop-up (kleines Fenster) über Claude öffnen, statt Claude in den Hintergrund zu schicken.
 * So bleibt die Claude-App sichtbar und der Sprachmodus hat die Chance weiterzulaufen.
 * Lässt eine App kein Pop-up zu, startet sie normal im Vollbild – [Handsfree] fängt das auf.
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

    /** Startet die Aktivität; mit popup=true als kleines Fenster. Gibt zurück, ob die Pop-up-Option mitgegeben wurde. */
    fun start(ctx: Context, intent: Intent, popup: Boolean): Boolean {
        if (popup) {
            val b = options(ctx)
            if (b != null) {
                try {
                    ctx.startActivity(intent, b)
                    return true
                } catch (e: Exception) {
                    ActionLog.add("Pop-up-Start abgelehnt (${e.javaClass.simpleName}) – starte im Vollbild")
                }
            }
        }
        ctx.startActivity(intent)
        return false
    }
}

/** Sagt einen kurzen Text an: Azure-Stimme, sonst Handy-Stimme. Blockiert, bis fertig gesprochen ist. */
object Speaker {
    private val MEDIA: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun say(ctx: Context, text: String) {
        val t = text.trim().take(600)
        if (t.isEmpty()) return
        if (AzureVoice.configured(ctx)) {
            try {
                val f = AzureVoice.synth(ctx, t)
                val done = CountDownLatch(1)
                val mp = MediaPlayer()
                mp.setAudioAttributes(MEDIA)
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { done.countDown() }
                mp.setOnErrorListener { _, _, _ -> done.countDown(); true }
                mp.prepare()
                mp.start()
                done.await(60, TimeUnit.SECONDS)
                try { mp.release() } catch (_: Exception) {}
                return
            } catch (e: Exception) {
                ActionLog.add("Ansage mit Azure fehlgeschlagen: ${e.message} – nehme Handy-Stimme")
            }
        }
        deviceSay(ctx, t)
    }

    private fun deviceSay(ctx: Context, text: String) {
        val ready = CountDownLatch(1)
        val done = CountDownLatch(1)
        var ok = false
        val tts = Voice.create(ctx, TextToSpeech.OnInitListener { status ->
            ok = status == TextToSpeech.SUCCESS
            ready.countDown()
        })
        try {
            if (!ready.await(8, TimeUnit.SECONDS) || !ok) return
            Voice.apply(ctx, tts)
            tts.setAudioAttributes(MEDIA)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { done.countDown() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { done.countDown() }
            })
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ansage")
            done.await(60, TimeUnit.SECONDS)
        } finally {
            try { tts.shutdown() } catch (_: Exception) {}
        }
    }
}

/**
 * Freihändig-Ablauf für Autofahrten:
 * merkt sich, ob Lirim per Sprache mit Claude spricht und ob Claude während des Auftrags vom Bildschirm verschwand.
 * Ist der Sprachmodus danach weg, sagt Jarvis das Ergebnis selbst an und startet das Mikrofon in Claude neu.
 */
object Handsfree {
    @Volatile private var taskActive = false
    @Volatile private var lastTouch = 0L
    @Volatile private var micAtStart = false
    @Volatile private var voiceGuess = false
    @Volatile private var lostForeground = false
    @Volatile private var generation = 0
    @Volatile private var lastMicActive = 0L
    @Volatile private var registered = false
    private val opened = LinkedHashSet<String>()

    private fun now() = SystemClock.elapsedRealtime()
    private fun am(ctx: Context) = ctx.getSystemService(AudioManager::class.java)

    /** Mikrofon-Nutzung mitverfolgen (ohne selbst aufzunehmen): so erkennt Jarvis den Sprachmodus. */
    fun init(ctx: Context) {
        if (registered) return
        registered = true
        try {
            am(ctx).registerAudioRecordingCallback(object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
                    lastMicActive = now()
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
            registered = false
        }
    }

    fun micNow(ctx: Context): Boolean = try {
        am(ctx).activeRecordingConfigurations.isNotEmpty()
    } catch (_: Exception) {
        false
    }

    private fun soundNow(ctx: Context): Boolean = try { am(ctx).isMusicActive } catch (_: Exception) { false }

    /** Vor jeder Aktion, die Apps bedient. */
    fun begin(ctx: Context) {
        init(ctx)
        val t = now()
        generation++
        if (taskActive && t - lastTouch < 5 * 60_000L) {
            lastTouch = t
            return
        }
        taskActive = true
        lastTouch = t
        micAtStart = micNow(ctx)
        voiceGuess = micAtStart || (lastMicActive > 0 && t - lastMicActive < 25_000L)
        lostForeground = false
        synchronized(opened) { opened.clear() }
    }

    fun openedPopup(pkg: String) = synchronized(opened) { opened.add(pkg) }

    /** Nach jeder Aktion: ist Claude noch auf dem Bildschirm? */
    fun note(svc: JarvisService) {
        if (taskActive && !svc.claudeVisible()) lostForeground = true
    }

    /**
     * Auftrag fertig: Pop-ups schliessen, Claude nach vorne holen, und – falls der Sprachmodus weg ist –
     * Ergebnis ansagen und Mikrofon neu starten (läuft im Hintergrund, die Antwort an Claude geht sofort zurück).
     */
    fun finish(ctx: Context, svc: JarvisService, ansage: String, voiceParam: Boolean?): String {
        init(ctx)
        note(svc)
        val pk = synchronized(opened) { opened.toList().also { opened.clear() } }
        var closed = if (pk.isEmpty()) true else svc.closePopups(pk)
        if (!closed) {
            // Letzter Ausweg: Startbildschirm (schliesst Pop-ups) und Claude zurückholen – der Sprachmodus wird danach neu gestartet
            ActionLog.add("Pop-up liess sich nicht schliessen – über Startbildschirm zurück zu Claude")
            svc.press("home")
            Thread.sleep(700)
            lostForeground = true
            closed = true
        }
        if (!svc.claudeOnTop()) {
            if (!svc.backToClaude()) return "Fehler: Claude-App nicht gefunden."
        }
        val lost = lostForeground
        val voice = voiceParam ?: voiceGuess
        taskActive = false
        val gen = ++generation
        val sb = StringBuilder("Claude ist wieder vorne.")
        if (!closed) sb.append(" (Ein Pop-up-Fenster liess sich nicht schliessen.)")
        if (!voice || !Prefs.handsfree(ctx)) return sb.toString()

        sb.append(
            if (lost) " Claude war zwischendurch nicht auf dem Bildschirm – ist der Sprachmodus unterbrochen, sagt Jarvis die Ansage und startet das Mikrofon neu."
            else " Claude blieb sichtbar (Pop-up). Antworte normal per Sprache."
        )
        Thread({ watch(ctx, gen, lost, ansage) }, "jarvis2-handsfree").apply { isDaemon = true }.start()
        return sb.toString()
    }

    private fun watch(ctx: Context, gen: Int, lost: Boolean, ansage: String) {
        try {
            Thread.sleep(1500)
            // Läuft der Sprachmodus noch? Dann ist das Mikrofon offen oder Claude spricht gerade.
            val waitMs = if (lost) 3000L else 15000L
            val start = now()
            while (now() - start < waitMs) {
                if (generation != gen) return // Claude arbeitet weiter – nichts ansagen
                if (micNow(ctx) || (!lost && soundNow(ctx))) {
                    ActionLog.add("Freihändig: Sprachmodus läuft weiter")
                    return
                }
                Thread.sleep(250)
            }
            ActionLog.add("Freihändig: Sprachmodus unterbrochen – Ansage und Mikrofon neu")
            if (ansage.isNotBlank()) Speaker.say(ctx, ansage)
            if (generation != gen) return
            Thread.sleep(400)
            val s = JarvisService.instance ?: return
            if (!s.claudeOnTop()) {
                s.backToClaude()
                Thread.sleep(1200)
            }
            ActionLog.add(s.startClaudeVoice(null))
        } catch (e: Exception) {
            ActionLog.add("Freihändig-Fehler: ${e.message}")
        }
    }
}
