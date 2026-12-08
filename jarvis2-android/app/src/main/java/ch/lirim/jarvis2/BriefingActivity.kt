package ch.lirim.jarvis2

import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/** Das Wecker-Fenster: liest das Briefing mit deutscher Stimme vor. Erscheint auch auf dem Sperrbildschirm. */
class BriefingActivity : Activity(), TextToSpeech.OnInitListener {

    private val orange = Color.parseColor("#FF6600")
    private val dark = Color.parseColor("#1C1C1E")
    private val main = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var text: String? = null
    private var player: android.media.MediaPlayer? = null
    private var azureFile: java.io.File? = null
    private var azureFailed = false
    private lateinit var body: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = dark

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(40), dp(22), dp(30))
            setBackgroundColor(dark)
        }
        box.addView(TextView(this).apply {
            text = Briefing.greeting()
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        body = TextView(this).apply {
            text = "Briefing wird vorbereitet …"
            textSize = 19f
            setTextColor(Color.WHITE)
            setLineSpacing(0f, 1.3f)
            setPadding(0, dp(18), 0, dp(18))
        }
        box.addView(ScrollView(this).apply {
            addView(body)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        box.addView(button("In Claude anhören", true) { stopAll(); openClaude() }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply { bottomMargin = dp(8) }
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("Stopp") { stopAll(); finish() })
        row.addView(button("Nochmals") { speak() })
        row.addView(button("10 Min.") { snooze() })
        box.addView(row)
        // Rahmen hält Abstand zu Status- und Navigationsleiste
        setContentView(android.widget.FrameLayout(this).apply { fitsSystemWindows = true; setBackgroundColor(dark); addView(box) })

        getSystemService(NotificationManager::class.java).cancel(Briefing.NOTIF_ID)
        tts = Voice.create(this, this)
        Thread {
            val t = try { Briefing.textToSpeak(this) } catch (e: Exception) { "Guten Morgen Lirim. Das Briefing konnte nicht geladen werden." }
            // Profi-Stimme aus der Cloud vorbereiten (falls eingerichtet); sonst Handy-Stimme
            // Reihenfolge: ElevenLabs → Azure → Handy-Stimme
            if (ElevenVoice.configured(this)) {
                try { azureFile = ElevenVoice.synth(this, t) }
                catch (e: Exception) { ActionLog.add("ElevenLabs: ${e.message}") }
            }
            if (azureFile == null && AzureVoice.configured(this)) {
                try { azureFile = AzureVoice.synth(this, t) }
                catch (e: Exception) { ActionLog.add("Azure-Stimme: ${e.message}") }
            }
            if (azureFile == null) azureFailed = true
            main.post { text = t; body.text = t; speak() }
        }.start()
    }

    override fun onInit(status: Int) {
        val e = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        Voice.apply(this, e)
        e.setAudioAttributes(Briefing.ALARM_AUDIO)
        ttsReady = true
        speak()
    }

    private fun speak() {
        val t = text ?: return
        azureFile?.let { f ->
            player?.release()
            try { ToneGenerator(AudioManager.STREAM_ALARM, 70).startTone(ToneGenerator.TONE_PROP_ACK, 400) } catch (_: Exception) {}
            main.postDelayed({ try { player = AzureVoice.play(f) {} } catch (e: Exception) { azureFile = null; speak() } }, 700)
            return
        }
        if ((AzureVoice.configured(this) || ElevenVoice.configured(this)) && !azureFailed) return // Cloud-Stimme wird noch geladen
        if (!Prefs.deviceVoice(this)) { wakeTone(); return } // Standard: Weckton, Briefing in Claude anhören
        val e = tts ?: return
        if (!ttsReady) return
        e.stop()
        try { ToneGenerator(AudioManager.STREAM_ALARM, 70).startTone(ToneGenerator.TONE_PROP_ACK, 400) } catch (_: Exception) {}
        main.postDelayed({
            // Lange Texte in Sätzen vorlesen (TTS hat eine Längenbegrenzung)
            val parts = t.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
            e.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {}
                @Deprecated("Deprecated in Java") override fun onError(id: String?) {}
            })
            parts.forEachIndexed { i, s ->
                e.speak(s, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "b$i")
            }
        }, 700)
    }

    /** Sanfter Weckton (dreimal), danach Hinweis auf die Claude-App. */
    private fun wakeTone() {
        try {
            val g = ToneGenerator(AudioManager.STREAM_ALARM, 80)
            for (i in 0..2) main.postDelayed({ g.startTone(ToneGenerator.TONE_PROP_BEEP2, 500) }, i * 1200L)
            main.postDelayed({ g.release() }, 4000)
        } catch (_: Exception) {}
        body.text = "Dein Briefing ist bereit.\n\nTippe auf «In Claude anhören», schalte dort den Sprachmodus ein und sag:\n«Lies mir mein Briefing vor.»\n\n— — —\n\n" + (text ?: "")
    }

    private fun openClaude() {
        val chat = Prefs.claudeChat(this)
        if (chat.isNotEmpty()) try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(chat)).setPackage("com.anthropic.claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish(); return
        } catch (_: android.content.ActivityNotFoundException) { ActionLog.add("Fester Claude-Chat liess sich nicht öffnen") }
        val i = packageManager.getLaunchIntentForPackage("com.anthropic.claude")
        if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else android.widget.Toast.makeText(this, "Claude-App nicht gefunden", android.widget.Toast.LENGTH_LONG).show()
        finish()
    }

    private fun snooze() {
        stopAll()
        val am = getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(this, 24, Intent(this, SnoozeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 10 * 60 * 1000L, pi)
        finish()
    }

    private fun stopAll() { tts?.stop(); player?.let { try { it.stop() } catch (_: Exception) {}; it.release() }; player = null }

    override fun onDestroy() {
        tts?.shutdown(); tts = null
        player?.release(); player = null
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(if (primary) orange else Color.parseColor("#3A3A3C")); cornerRadius = dp(12).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginEnd = dp(6) }
        setOnClickListener { onClick() }
    }
}

/** «10 Min.» – klingelt nochmals mit demselben Briefing. */
class SnoozeReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: android.content.Context, intent: Intent?) = Briefing.ring(context)
}
