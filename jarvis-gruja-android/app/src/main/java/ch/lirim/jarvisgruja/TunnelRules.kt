package ch.lirim.jarvisgruja

import java.util.Calendar

/** Regeln für die Tunnel-Prüfung – ohne Android-Abhängigkeit, damit sie auf dem PC testbar sind. */
object TunnelRules {

    enum class State { UNBEKANNT, OK, AUS, OFFLINE, KEINE_ADRESSE }
    enum class Alert { KEINE, TUNNEL_AUS, KEIN_INTERNET }

    const val EVENING_HOUR = 21
    private const val MIN = 60_000L

    /** Antwort von https://<tunnel>/health: nur wenn wirklich Jarvis antwortet, läuft der Tunnel. */
    fun classify(code: Int, body: String): State =
        if (code == 200 && body.contains("Jarvis punon")) State.OK else State.AUS

    /**
     * Wann warnen? Beim zweiten Fehler in Folge (ein einzelner Aussetzer zählt nicht) und abends nochmals,
     * damit das Briefing am nächsten Morgen klappt. Fehlendes Internet wird nur abends gemeldet.
     */
    fun alert(state: State, fails: Int, eveningPending: Boolean): Alert = when {
        state == State.AUS && (fails == 2 || (eveningPending && fails > 2)) -> Alert.TUNNEL_AUS
        state == State.OFFLINE && eveningPending -> Alert.KEIN_INTERNET
        else -> Alert.KEINE
    }

    /** Nachts (22 bis 7 Uhr) nur stille Meldungen. */
    fun quiet(hour: Int) = hour >= 22 || hour < 7

    /** Nächste Prüfung: nach dem ersten Fehler in 5 Minuten, sonst alle 30 Minuten und sicher um 21:00. */
    fun nextCheck(now: Long, fails: Int): Long {
        if (fails == 1) return now + 5 * MIN
        val evening = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, EVENING_HOUR); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val regular = now + 30 * MIN
        return if (evening > now && evening < regular) evening else regular
    }

    /** Link auf einen eigenen Claude-Chat. Teilen-Links (/share/) zeigen nur eine Kopie und sind nicht erlaubt. */
    fun validChatLink(url: String) = Regex("^https://claude\\.ai/chat/[A-Za-z0-9-]+/?(\\?\\S*)?$").matches(url)

    /** Startbefehl für Termux. termux-chroot ist nötig, sonst findet ngrok in Termux keine Internetadressen. */
    fun command(tunnelUrl: String, port: Int): String {
        val fixed = Regex("^https://[A-Za-z0-9.-]+$").matches(tunnelUrl) && tunnelUrl.contains("ngrok")
        return "termux-wake-lock; SSL_CERT_FILE=\$PREFIX/etc/tls/cert.pem termux-chroot ngrok http $port" +
            (if (fixed) " --url=$tunnelUrl" else "") + " --log=stdout"
    }
}
