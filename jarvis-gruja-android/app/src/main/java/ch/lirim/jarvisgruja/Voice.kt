package ch.lirim.jarvisgruja

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Wählt die natürlichste deutsche Stimme – bevorzugt die Google-Sprachausgabe statt der Samsung-Standardstimme. */
object Voice {
    const val GOOGLE = "com.google.android.tts"

    fun hasGoogle(c: Context) = c.packageManager.getLaunchIntentForPackage(GOOGLE) != null ||
        try { c.packageManager.getPackageInfo(GOOGLE, 0); true } catch (_: Exception) { false }

    private fun installed(c: Context, pkg: String) =
        try { c.packageManager.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }

    /** TextToSpeech mit der gewählten Sprachausgabe; sonst Google, sonst Standard. */
    fun create(c: Context, listener: TextToSpeech.OnInitListener, engine: String? = null): TextToSpeech {
        val e = engine ?: Prefs.engine(c).takeIf { it.isNotBlank() && installed(c, it) } ?: if (hasGoogle(c)) GOOGLE else ""
        return if (e.isNotBlank()) TextToSpeech(c, listener, e) else TextToSpeech(c, listener)
    }

    private fun isGerman(l: Locale) = l.language in setOf("de", "deu", "ger") ||
        (try { l.isO3Language } catch (_: Exception) { "" }) == "deu"

    /** Deutsche Stimmen, beste zuerst (Schweiz vor Deutschland, hohe Qualität, Online-Stimmen klingen am natürlichsten). */
    fun germanVoices(tts: TextToSpeech): List<android.speech.tts.Voice> =
        (try { tts.voices } catch (_: Exception) { null } ?: emptySet()).filter { isGerman(it.locale) && !it.features.contains("notInstalled") }
            .sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == "CH" }
                .thenByDescending { it.quality }
                .thenByDescending { it.isNetworkConnectionRequired }
                .thenBy { it.name })

    /** Richtet Sprache, Stimme und Tempo ein. */
    fun apply(c: Context, tts: TextToSpeech) {
        if (tts.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) tts.language = Locale.GERMAN
        val all = germanVoices(tts)
        val wanted = Prefs.voice(c)
        val v = all.firstOrNull { it.name == wanted } ?: all.firstOrNull()
        if (v != null) tts.voice = v
        tts.setSpeechRate(1.0f)
        tts.setPitch(1.0f)
    }

    /** Lesbarer Name für die Auswahlliste. */
    fun label(v: android.speech.tts.Voice): String {
        val land = when (v.locale.country) { "CH" -> "Schweiz"; "AT" -> "Österreich"; else -> "Deutschland" }
        val q = when {
            v.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH -> "sehr natürlich"
            v.quality >= android.speech.tts.Voice.QUALITY_HIGH -> "natürlich"
            else -> "einfach"
        }
        val net = if (v.isNetworkConnectionRequired) ", online" else ""
        return "$land · $q$net · ${v.name.substringAfterLast('-').ifBlank { v.name }}"
    }
}
