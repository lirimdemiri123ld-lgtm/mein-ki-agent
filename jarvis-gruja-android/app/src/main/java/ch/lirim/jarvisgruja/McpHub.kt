package ch.lirim.jarvisgruja

import android.content.Context

/**
 * Hält den MCP-Server am Leben – unabhängig von der Bedienungshilfe.
 * Gestartet wird er vom Benachrichtigungs-Dienst (läuft immer), von der Bedienungshilfe und von der App.
 * So kann Claude den Verlauf und das Briefing auch nutzen, wenn die Bedienungshilfe wegen TWINT aus ist.
 */
object McpHub {
    @Volatile var server: McpServer? = null
        private set

    val running: Boolean get() = server?.running == true

    /** Antwortet der Server im Handy selbst nicht mehr, wird er neu gestartet. Nicht im Haupt-Thread aufrufen. */
    fun heal(c: Context) {
        ensure(c)
        if (answers() || answers()) return
        ActionLog.add("Serveri nuk u përgjigj – po riniset")
        synchronized(this) { server?.stop(); server = null }
        ensure(c)
    }

    private fun answers(): Boolean = try {
        java.net.Socket().use { s ->
            s.connect(java.net.InetSocketAddress("127.0.0.1", Prefs.PORT), 2000)
            s.soTimeout = 3000
            s.getOutputStream().apply { write("GET /health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            s.getInputStream().bufferedReader().readLine().orEmpty().contains(" 200")
        }
    } catch (_: Exception) {
        false
    }

    @Synchronized
    fun ensure(c: Context) {
        val ctx = c.applicationContext
        TunnelStarter.watchNetwork(ctx)
        if (running) return
        try {
            server = McpServer(Prefs.PORT, { Prefs.secretPath(ctx) }, PhoneTools(ctx), Apps.versionName(ctx)).also { it.start() }
        } catch (e: Exception) {
            ActionLog.add("Serveri nuk u nis: ${e.message}")
        }
    }
}
