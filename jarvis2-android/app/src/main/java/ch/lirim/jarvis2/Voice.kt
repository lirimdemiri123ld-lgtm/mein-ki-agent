package ch.lirim.jarvis2

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Wählt die natürlichste deutsche Stimme – bevorzugt die Google-Sprachausgabe statt der Samsung-Standardstimme. */
object Voice {
    const val GOOGLE = "com.google.android.tts"

    fun hasGoogle(c: Context) = c.packageManager.getLaunchIntentForPackage(GOOGLE) != null ||
        try { c.packageManager.getPackageInfo(GOOGLE, 0); true } catch (_: Exception) { false }

    /** TextToSpeech mit Google-Engine, falls installiert. */
    fun create(c: Context, listener: TextToSpeech.OnInitListener): TextToSpeech =
        if (hasGoogle(c)) TextToSpeech(c, listener, GOOGLE) else TextToSpeech(c, listener)

    /** Deutsche Stimmen, beste zuerst (Schweiz vor Deutschland, hohe Qualität, Online-Stimmen klingen am natürlichsten). */
    fun germanVoices(tts: TextToSpeech): List<android.speech.tts.Voice> =
        (tts.voices ?: emptySet()).filter { it.locale.language == "de" && !it.features.contains("notInstalled") }
            .sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == "CH" }
                .thenByDescending { it.quality }
                .thenByDescending { it.isNetworkConnectionRequired }
                .thenBy { it.name })

    /** Richtet Sprache, Stimme und Tempo ein. */
    fun apply(c: Context, tts: TextToSpeech) {
        tts.language = Locale.GERMAN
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
