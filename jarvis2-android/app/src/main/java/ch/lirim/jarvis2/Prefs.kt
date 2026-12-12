package ch.lirim.jarvis2

import android.content.Context
import java.security.SecureRandom

object Prefs {
    const val PORT = 8765

    private fun p(c: Context) = c.getSharedPreferences("jarvis2", Context.MODE_PRIVATE)

    /** Geheimer Schlüssel im Connector-Link. Wer ihn nicht kennt, bekommt nur «404». */
    fun token(c: Context): String {
        val t = p(c).getString("token", null)
        if (!t.isNullOrBlank()) return t
        return newToken(c)
    }

    fun newToken(c: Context): String {
        val alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        val t = (1..32).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        p(c).edit().putString("token", t).apply()
        return t
    }

    fun secretPath(c: Context) = "/mcp/" + token(c)

    fun tunnelUrl(c: Context): String = p(c).getString("tunnel", "") ?: ""
    fun setTunnelUrl(c: Context, v: String) = p(c).edit().putString("tunnel", v.trim().trimEnd('/')).apply()

    /** Pausiert: Jarvis nimmt keine Aufträge von Claude an. */
    fun paused(c: Context) = p(c).getBoolean("paused", false)
    fun setPaused(c: Context, v: Boolean) = p(c).edit().putBoolean("paused", v).apply()

    fun connectorUrl(c: Context): String {
        val base = tunnelUrl(c)
        return if (base.isEmpty()) "" else base + secretPath(c)
    }

    // ------------------------------------------------------------------ Briefing-Zeiten ("HH:MM" oder leer = aus)

    fun briefWerktag(c: Context): String = p(c).getString("b_werktag", "07:30") ?: ""
    fun briefSamstag(c: Context): String = p(c).getString("b_samstag", "10:00") ?: ""
    fun briefSonntag(c: Context): String = p(c).getString("b_sonntag", "20:00") ?: ""
    fun setBriefTimes(c: Context, werktag: String, samstag: String, sonntag: String) =
        p(c).edit().putString("b_werktag", werktag.trim()).putString("b_samstag", samstag.trim())
            .putString("b_sonntag", sonntag.trim()).apply()

    /** Fester Claude-Chat, den «In Claude anhören» immer öffnet – leer = Claude-App normal starten. */
    fun claudeChat(c: Context): String = p(c).getString("claude_chat", "") ?: ""
    fun setClaudeChat(c: Context, v: String) = p(c).edit().putString("claude_chat", v.trim()).apply()

    /** Gewählte Vorlesestimme (Name aus TextToSpeech.voices) – leer = automatisch die beste. */
    fun voice(c: Context): String = p(c).getString("voice", "") ?: ""
    fun setVoice(c: Context, v: String) = p(c).edit().putString("voice", v).apply()

    /** Gewählte Sprachausgabe (Paketname, z. B. com.google.android.tts) – leer = automatisch. */
    fun engine(c: Context): String = p(c).getString("engine", "") ?: ""
    fun setEngine(c: Context, v: String) = p(c).edit().putString("engine", v).apply()

    // ------------------------------------------------------------------ Azure-Stimme (Profi-Stimme aus der Cloud)

    fun azureKey(c: Context): String = p(c).getString("az_key", "") ?: ""
    fun azureRegion(c: Context): String = p(c).getString("az_region", "switzerlandnorth") ?: "switzerlandnorth"
    fun azureVoice(c: Context): String = p(c).getString("az_voice", "de-CH-JanNeural") ?: "de-CH-JanNeural"
    fun setAzure(c: Context, key: String, region: String, voice: String) = p(c).edit()
        .putString("az_key", key.trim()).putString("az_region", region.trim().lowercase().replace(" ", ""))
        .putString("az_voice", voice.trim()).apply()

    // ------------------------------------------------------------------ ElevenLabs-Stimme

    fun elKey(c: Context): String = p(c).getString("el_key", "") ?: ""
    fun elVoice(c: Context): String = p(c).getString("el_voice", "") ?: ""
    fun setEleven(c: Context, key: String, voiceId: String) =
        p(c).edit().putString("el_key", key.trim()).putString("el_voice", voiceId.trim()).apply()

    /** true = Handy-Stimme liest vor; false (Standard) = kurzer Weckton, Briefing in der Claude-App anhören. */
    fun deviceVoice(c: Context): Boolean = p(c).getBoolean("device_voice", false)
    fun setDeviceVoice(c: Context, v: Boolean) = p(c).edit().putBoolean("device_voice", v).apply()

    // ------------------------------------------------------------------ Freihändig (Auto)

    /** Apps als Pop-up über Claude öffnen, damit der Sprachmodus nicht abbricht. */
    fun popup(c: Context): Boolean = p(c).getBoolean("popup", true)
    fun setPopup(c: Context, v: Boolean) = p(c).edit().putBoolean("popup", v).apply()

    /** Nach einem Auftrag im Sprachmodus: Ergebnis ansagen und Mikrofon in Claude neu starten, falls er abgebrochen ist. */
    fun handsfree(c: Context): Boolean = p(c).getBoolean("handsfree", true)
    fun setHandsfree(c: Context, v: Boolean) = p(c).edit().putBoolean("handsfree", v).apply()

    /** Gemerkte Beschriftung des Sprachmodus-Knopfs in der Claude-App (leer = automatisch suchen). */
    fun voiceButton(c: Context): String = p(c).getString("voice_button", "") ?: ""
    fun setVoiceButton(c: Context, v: String) = p(c).edit().putString("voice_button", v.trim()).apply()
}
