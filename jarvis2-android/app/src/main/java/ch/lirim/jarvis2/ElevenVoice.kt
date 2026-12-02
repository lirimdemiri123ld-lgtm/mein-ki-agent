package ch.lirim.jarvis2

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * ElevenLabs-Stimme (z. B. «Felix Serenitas – Calm and Trustworthy»): Text → MP3.
 * Ist das Gratis-Guthaben aufgebraucht oder fehlt Internet, nimmt Jarvis Azure bzw. die Handy-Stimme.
 */
object ElevenVoice {
    private const val MODEL = "eleven_multilingual_v2"

    fun configured(c: Context) = Prefs.elKey(c).isNotBlank() && Prefs.elVoice(c).isNotBlank()

    private fun jsonStr(s: String) = buildString {
        append('"')
        for (ch in s) when (ch) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> {}; '\t' -> append(' ')
            else -> if (ch < ' ') append(' ') else append(ch)
        }
        append('"')
    }

    /** Nicht im Haupt-Thread aufrufen. */
    fun synth(c: Context, text: String, voiceId: String = Prefs.elVoice(c), file: String = "briefing_el.mp3"): File {
        val con = (URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true
            connectTimeout = 8000; readTimeout = 60000
            setRequestProperty("xi-api-key", Prefs.elKey(c))
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "audio/mpeg")
        }
        val body = "{\"text\":${jsonStr(text)},\"model_id\":\"$MODEL\",\"language_code\":\"de\"," +
            "\"voice_settings\":{\"stability\":0.5,\"similarity_boost\":0.75}}"
        con.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val code = con.responseCode
        if (code != 200) {
            val err = try { con.errorStream?.bufferedReader()?.readText().orEmpty() } catch (_: Exception) { "" }
            throw IllegalStateException(when {
                code == 401 && err.contains("quota", true) -> "ElevenLabs-Guthaben aufgebraucht"
                code == 401 -> "ElevenLabs-Schlüssel ungültig"
                code == 404 -> "Stimmen-ID nicht gefunden – Stimme zuerst zu «My Voices» hinzufügen"
                err.contains("quota", true) -> "ElevenLabs-Guthaben aufgebraucht"
                else -> "ElevenLabs-Fehler $code ${err.take(150)}"
            })
        }
        val f = File(c.cacheDir, file)
        con.inputStream.use { inp -> f.outputStream().use { inp.copyTo(it) } }
        return f
    }
}
