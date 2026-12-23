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
     * Wann warnen? Beim dritten Fehler in Folge (vorher startet Jarvis den Tunnel selbst neu) und abends nochmals,
     * damit das Briefing am nächsten Morgen klappt. Fehlendes Internet wird nur abends gemeldet.
     */
    fun alert(state: State, fails: Int, eveningPending: Boolean): Alert = when {
        state == State.AUS && (fails == 3 || (eveningPending && fails > 3)) -> Alert.TUNNEL_AUS
        state == State.OFFLINE && eveningPending -> Alert.KEIN_INTERNET
        else -> Alert.KEINE
    }

    /** Nachts (22 bis 7 Uhr) nur stille Meldungen. */
    fun quiet(hour: Int) = hour >= 22 || hour < 7

    /** Nächste Prüfung: nach den ersten zwei Fehlern schon nach 1 bzw. 3 Minuten, sonst alle 15 Minuten und sicher um 21:00. */
    fun nextCheck(now: Long, fails: Int): Long {
        if (fails == 1) return now + MIN
        if (fails == 2) return now + 3 * MIN
        val evening = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, EVENING_HOUR); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val regular = now + 15 * MIN
        return if (evening > now && evening < regular) evening else regular
    }

    /** Link auf einen eigenen Claude-Chat. Teilen-Links (/share/) zeigen nur eine Kopie und sind nicht erlaubt. */
    fun validChatLink(url: String) = Regex("^https://claude\\.ai/chat/[A-Za-z0-9-]+/?(\\?\\S*)?$").matches(url)

    const val TERMUX_HOME = "/data/data/com.termux/files/home"
    const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
    const val SCRIPT = "$TERMUX_HOME/jarvis-tunnel.sh"

    /**
     * Skript für Termux: startet ngrok immer wieder neu, wenn es abbricht. Ein neuer Aufruf löst den alten ab
     * (Nummer in .jarvis-tunnel.pid). Keine einfachen Anführungszeichen verwenden – siehe [setupCommand].
     * termux-chroot ist nötig, sonst findet ngrok in Termux keine Internetadressen.
     */
    fun script(tunnelUrl: String, port: Int): List<String> = listOf(
        "#!$TERMUX_PREFIX/bin/bash",
        "export HOME=$TERMUX_HOME PREFIX=$TERMUX_PREFIX",
        "export PATH=\$PREFIX/bin:\$PATH SSL_CERT_FILE=\$PREFIX/etc/tls/cert.pem",
        "P=\$HOME/.jarvis-tunnel.pid; echo \$\$ > \$P",
        "termux-wake-lock",
        "pkill -f \"ngrok http\"; sleep 2",
        "echo \"Jarvis: tuneli po punon. Mos e mbyll Termux.\"",
        "while [ \"\$(cat \$P)\" = \"\$\$\" ]; do",
        "  termux-chroot ngrok http $port${urlArg(tunnelUrl)} --log=stdout > \$HOME/jarvis-ngrok.log 2>&1",
        "  sleep 10",
        "done",
    )

    /** Einmal in Termux einfügen: Skript anlegen, Jarvis den Neustart erlauben, Tunnel starten. */
    fun setupCommand(tunnelUrl: String, port: Int): String =
        "mkdir -p ~/.termux; printf \"\\nallow-external-apps=true\\n\" >> ~/.termux/termux.properties; " +
            "printf \"%s\\n\" " + script(tunnelUrl, port).joinToString(" ") { "'$it'" } +
            " > ~/jarvis-tunnel.sh; bash ~/jarvis-tunnel.sh"

    private fun urlArg(tunnelUrl: String): String {
        val fixed = Regex("^https://[A-Za-z0-9.-]+$").matches(tunnelUrl) && tunnelUrl.contains("ngrok")
        return if (fixed) " --url=$tunnelUrl" else ""
    }
}
