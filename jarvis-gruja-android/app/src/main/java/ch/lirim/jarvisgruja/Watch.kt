package ch.lirim.jarvisgruja

/**
 * Welche Apps Jarvis mitschreibt (feste Liste, von Lirim gewählt) und ob sie privat oder beruflich sind.
 * Alles andere (Spiele, Social Media, Shopping, Haus, Banking …) wird NICHT gespeichert.
 */
object Watch {
    const val PRIVAT = "privat"
    const val BERUFLICH = "beruflich"

    private val apps: Map<String, String> = mapOf(
        "com.whatsapp" to PRIVAT,
        "com.whatsapp.w4b" to PRIVAT,
        "com.google.android.apps.messaging" to PRIVAT,       // SMS
        "com.samsung.android.messaging" to PRIVAT,
        "com.google.android.gm" to PRIVAT,                   // Gmail
        "com.microsoft.office.outlook" to PRIVAT,            // privat ODER beruflich, siehe bereich()
        "com.school_app.pratteln" to PRIVAT,                 // Schule Pratteln
        "ch.helsana.myHelsana" to PRIVAT,
        "ch.swica.dip" to PRIVAT,                            // mySWICA
        "com.swisscom.myswisscom" to PRIVAT,
        "ch.salt.my" to PRIVAT,
        "com.nth.swisspost" to PRIVAT,                       // Die Post
        "com.psa.mym.mycitroen" to PRIVAT,
        "com.samsung.android.app.reminder" to PRIVAT,
        "com.samsung.android.calendar" to PRIVAT,
        "com.google.android.calendar" to PRIVAT,
        "com.microsoft.teams" to BERUFLICH,
    )

    /** Apps mit Unterhaltungen, bei denen «noch nicht beantwortet» Sinn ergibt. */
    val CHAT_APPS = listOf("com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "com.microsoft.teams")

    fun watched(pkg: String): Boolean = pkg in apps

    /** Outlook hat zwei Konten: alles mit «migrosonline» ist beruflich. */
    fun bereich(pkg: String, vararg hints: String): String {
        val base = apps[pkg] ?: PRIVAT
        if (pkg == "com.microsoft.office.outlook" && hints.any { it.contains("migrosonline", ignoreCase = true) }) return BERUFLICH
        return base
    }
}
