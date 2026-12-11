package ch.lirim.jarvisgruja

import android.content.Context
import android.media.MediaPlayer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Profi-Stimme von Microsoft Azure: Text → MP3 aus der Cloud, abgespielt als Wecker-Ton.
 * Ohne Schlüssel oder ohne Internet fällt Jarvis automatisch auf die Handy-Stimme zurück.
 */
object AzureVoice {

    /** Auswahl natürlicher deutscher Stimmen (Name, Anzeige). */
    val VOICES = listOf(
        "de-CH-JanNeural" to "Jan – Schweiz, männlich",
        "de-CH-LeniNeural" to "Leni – Schweiz, weiblich",
        "de-DE-FlorianMultilingualNeural" to "Florian – Deutschland, männlich, sehr natürlich",
        "de-DE-SeraphinaMultilingualNeural" to "Seraphina – Deutschland, weiblich, sehr natürlich",
        "de-DE-ConradNeural" to "Conrad – Deutschland, männlich",
        "de-DE-KatjaNeural" to "Katja – Deutschland, weiblich",
        "de-AT-JonasNeural" to "Jonas – Österreich, männlich",
    )

    fun configured(c: Context) = Prefs.azureKey(c).isNotBlank()

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    /** Erzeugt eine MP3-Datei (im Cache) oder wirft eine Exception. Nicht im Haupt-Thread aufrufen. */
    fun synth(c: Context, text: String, voice: String = Prefs.azureVoice(c)): File {
        val region = Prefs.azureRegion(c).ifBlank { "switzerlandnorth" }
        val lang = voice.substringBefore("-") + "-" + voice.split("-").getOrElse(1) { "DE" }
        val ssml = "<speak version='1.0' xml:lang='$lang'><voice name='$voice'><prosody rate='0%'>${esc(text)}</prosody></voice></speak>"
        val con = (URL("https://$region.tts.speech.microsoft.com/cognitiveservices/v1").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 8000; readTimeout = 30000
            setRequestProperty("Ocp-Apim-Subscription-Key", Prefs.azureKey(c))
            setRequestProperty("Content-Type", "application/ssml+xml")
            setRequestProperty("X-Microsoft-OutputFormat", "audio-24khz-96kbitrate-mono-mp3")
            setRequestProperty("User-Agent", "Jarvis2")
        }
        con.outputStream.use { it.write(ssml.toByteArray(Charsets.UTF_8)) }
        val code = con.responseCode
        if (code != 200) {
            val err = try { con.errorStream?.bufferedReader()?.readText().orEmpty() } catch (_: Exception) { "" }
            throw IllegalStateException(when (code) {
                401 -> "Azure-Schlüssel ungültig oder falsche Region"
                429 -> "Azure-Kontingent erschöpft"
                else -> "Azure-Fehler $code $err".take(200)
            })
        }
        val f = File(c.cacheDir, "briefing.mp3")
        con.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        return f
    }

    fun play(file: File, onDone: () -> Unit): MediaPlayer = MediaPlayer().apply {
        setAudioAttributes(Briefing.ALARM_AUDIO)
        setDataSource(file.absolutePath)
        setOnCompletionListener { onDone() }
        prepare()
        start()
    }
}
