package ch.lirim.jarvis2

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

    @Synchronized
    fun ensure(c: Context) {
        if (running) return
        val ctx = c.applicationContext
        try {
            server = McpServer(Prefs.PORT, { Prefs.secretPath(ctx) }, PhoneTools(ctx), Apps.versionName(ctx)).also { it.start() }
        } catch (e: Exception) {
            ActionLog.add("Server-Start fehlgeschlagen: ${e.message}")
        }
    }
}
