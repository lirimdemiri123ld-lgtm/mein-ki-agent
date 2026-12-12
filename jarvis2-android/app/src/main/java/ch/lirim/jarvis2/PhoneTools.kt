package ch.lirim.jarvis2

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock

/**
 * Die Werkzeuge, die Claude über MCP auf dem Handy aufrufen kann.
 * Jarvis 2.0 denkt nicht selbst – es führt nur aus, was Claude schickt.
 */
class PhoneTools(private val ctx: Context) : ToolHost {

    companion object {
        const val ACC_OFF = "Die Bedienungshilfe von Jarvis ist gerade AUS (Lirim schaltet sie z. B. für TWINT aus). " +
            "Bildschirm-Aktionen gehen nicht – Lesen (nachrichten_lesen, verlauf_abfragen, offene_unterhaltungen, kalender_lesen) " +
            "und briefing_speichern funktionieren weiterhin. Sag Lirim, er soll den Schalter «Jarvis» im Schnellmenü antippen."
    }

    /** Die Bedienungshilfe – nur für Bildschirm-Aktionen nötig. */
    private val svc: JarvisService get() = JarvisService.instance ?: throw IllegalStateException(ACC_OFF)

    override fun log(line: String) = ActionLog.add(line)

    // ------------------------------------------------------------------ Beschreibung für Claude

    private fun p(type: String, desc: String) = jobj("type" to type, "description" to desc)
    private fun strings(desc: String) = jobj("type" to "array", "description" to desc, "items" to jobj("type" to "string"))
    private fun en(desc: String, vararg values: String) = jobj("type" to "string", "description" to desc, "enum" to values.toMutableList())

    private fun tool(name: String, title: String, desc: String, props: Map<String, Any?> = emptyMap(),
                     required: List<String> = emptyList(), readOnly: Boolean = false) = jobj(
        "name" to name,
        "title" to title,
        "description" to desc,
        "inputSchema" to jobj("type" to "object", "properties" to LinkedHashMap(props), "required" to required.toMutableList()),
        "annotations" to jobj("title" to title, "readOnlyHint" to readOnly, "openWorldHint" to false),
    )

    private val defs: List<JMap> = listOf(
        tool("apps_auflisten", "Apps auflisten", "Listet alle Apps auf Lirims Handy mit Namen und Paketnamen.", readOnly = true),
        tool("app_oeffnen", "App öffnen", "Öffnet auf Lirims Handy eine installierte App per Name (z. B. 'WhatsApp', 'Spotify', 'SBB Mobile'). Gibt danach den neuen Bildschirm zurück. " +
            "Ist Claude gerade vorne, öffnet Jarvis die App als kleines Pop-up-Fenster über Claude (damit der Sprachmodus weiterläuft); bedienen geht wie gewohnt. " +
            "vollbild=true nur, wenn Lirim die App selbst anschauen/benutzen will (YouTube, Navigation, Musik, Kamera).",
            mapOf("name" to p("string", "App-Name oder Paketname"),
                "vollbild" to p("boolean", "true = normal im Vollbild öffnen (Standard: Pop-up über Claude)")), listOf("name")),
        tool("bildschirm_lesen", "Bildschirm lesen", "Liest den aktuellen Bildschirm von Lirims Handy als nummerierte Liste von Elementen [id] mit Text und Eigenschaften (k = klickbar).", readOnly = true),
        tool("screenshot", "Screenshot", "Macht ein Bild vom Bildschirm. Nutzen, wenn die Elementliste leer oder unklar ist (z. B. Spiele, Karten, Bilder).", readOnly = true),
        tool("tippen", "Tippen", "Tippt auf ein Element: per Nummer (id) aus bildschirm_lesen ODER per sichtbarem Text.",
            mapOf("id" to p("integer", "Nummer des Elements"), "text" to p("string", "sichtbarer Text, z. B. Name eines Chats"))),
        tool("tippen_xy", "Auf Koordinaten tippen", "Tippt auf Bildschirm-Koordinaten in echten Pixeln.",
            mapOf("x" to p("number", "x in px"), "y" to p("number", "y in px")), listOf("x", "y")),
        tool("lange_druecken", "Lange drücken", "Drückt lange auf ein Element (z. B. für Kontextmenüs).",
            mapOf("id" to p("integer", "Nummer des Elements")), listOf("id")),
        tool("text_eingeben", "Text eingeben", "Schreibt Text in ein Eingabefeld (ersetzt den Inhalt). Ohne id: aktuell fokussiertes Feld.",
            mapOf("text" to p("string", "Der Text"), "id" to p("integer", "Nummer des Eingabefelds (optional)"),
                "absenden" to p("boolean", "Danach Enter/Suchen drücken")), listOf("text")),
        tool("scrollen", "Scrollen", "Scrollt den Inhalt.",
            mapOf("richtung" to en("Richtung", "runter", "hoch", "links", "rechts"), "id" to p("integer", "Optional: scrollbares Element")),
            listOf("richtung")),
        tool("wischen", "Wischen", "Wischt von (x1,y1) nach (x2,y2) in Pixeln.",
            mapOf("x1" to p("number", ""), "y1" to p("number", ""), "x2" to p("number", ""), "y2" to p("number", ""),
                "dauer_ms" to p("integer", "Dauer, Standard 300")), listOf("x1", "y1", "x2", "y2")),
        tool("taste", "Systemtaste", "Drückt eine Systemtaste.",
            mapOf("taste" to en("Taste", "zurueck", "home", "letzte_apps", "benachrichtigungen", "schnelleinstellungen", "enter")), listOf("taste")),
        tool("warten", "Warten", "Wartet einige Sekunden (z. B. bis etwas lädt) und liest dann den Bildschirm.",
            mapOf("sekunden" to p("integer", "1–15")), listOf("sekunden"), readOnly = true),
        tool("url_oeffnen", "Link öffnen", "Öffnet eine Webadresse oder einen Deep-Link (https:, geo:, mailto:, tel:).",
            mapOf("url" to p("string", "Adresse")), listOf("url")),
        tool("kontakt_suchen", "Kontakt suchen", "Sucht einen Kontakt im Telefonbuch (Name → Nummer). Findet auch ungefähre Schreibweisen.",
            mapOf("name" to p("string", "Name oder Teil davon")), listOf("name"), readOnly = true),
        tool("whatsapp_senden", "WhatsApp senden (Handy)", "Sendet eine ECHTE WhatsApp-Nachricht von Lirims Handy an einen Kontakt (Name, z. B. 'Gruja') oder eine Nummer. " +
            "Immer verwenden, wenn Lirim sagt «schick/schreib X auf WhatsApp» – statt eines Nachrichtenentwurfs. " +
            "Öffnet den Chat, füllt den Text ein und tippt auf Senden. Mit senden=false wird nur vorbereitet.",
            mapOf("an" to p("string", "Kontaktname oder Telefonnummer"), "text" to p("string", "Nachricht"),
                "senden" to p("boolean", "Standard true; false = nur vorbereiten")), listOf("an", "text")),
        tool("kontaktbild_setzen", "Kontaktbild setzen (Handy)", "Setzt in einem Schritt das Profilbild (rundes Bild) eines Kontakts auf Lirims Handy – " +
            "IMMER statt durch die Kontakte-App zu klicken. Nimmt das NEUESTE Bild der Galerie (optional nur aus einem Ordner, z. B. 'WhatsApp'). " +
            "Ablauf bei «nimm das letzte Bild von X»: Bild in WhatsApp öffnen, oben auf Speichern (Pfeil) tippen, dann dieses Werkzeug aufrufen. " +
            "Mit nur_zeigen=true wird das Bild nur angezeigt und nichts geändert. Die Samsung-Profilkarte (grosses Hintergrundbild) kann Android nicht setzen.",
            mapOf("kontakt" to p("string", "Kontaktname, z. B. 'Nana Swisscom'"),
                "ordner" to p("string", "Optional: nur Bilder aus diesem Galerie-Ordner, z. B. 'WhatsApp'"),
                "nur_zeigen" to p("boolean", "true = nur Vorschau des gewählten Bilds, nichts ändern")), listOf("kontakt")),
        tool("anrufen", "Anrufen", "Startet auf Lirims Handy einen Anruf an einen Kontakt (Name) oder eine Nummer.",
            mapOf("wen" to p("string", "Kontaktname oder Nummer")), listOf("wen")),
        tool("nachrichten_lesen", "Benachrichtigungen lesen", "Liest die neuesten Benachrichtigungen (WhatsApp, E-Mail, SMS, andere Apps) mit Absender und Text.",
            mapOf("anzahl" to p("integer", "Wie viele, Standard 15")), readOnly = true),
        tool("verlauf_abfragen", "Verlauf abfragen", "Liest den DAUERHAFT mitgeschriebenen Verlauf (ohne eine App zu öffnen, läuft im Hintergrund): " +
            "WhatsApp, SMS, Gmail, Outlook, Teams, Schul-App, myHelsana, mySWICA, My Swisscom, MySalt, Post, My Citroën, Reminder, Kalender-Hinweise. " +
            "Jede Zeile hat Bereich privat/beruflich. Für Briefings und «was ist offen?» IMMER dieses Werkzeug statt WhatsApp zu öffnen.",
            mapOf("stunden" to p("integer", "Wie weit zurück, Standard 24, max. 2000"),
                "bereich" to en("privat, beruflich oder alle", "alle", "privat", "beruflich"),
                "app" to p("string", "Optional: nur diese App, z. B. 'WhatsApp', 'Teams', 'Swisscom'"),
                "max" to p("integer", "Maximale Anzahl Zeilen, Standard 150")), readOnly = true),
        tool("offene_unterhaltungen", "Offene Unterhaltungen", "Chats (WhatsApp, SMS, Teams), in denen jemand geschrieben hat und Lirim seither NICHT geantwortet hat – " +
            "getrennt nach privat/beruflich, mit letzter Nachricht, dazu Lirims offene To-dos. «gelesen» heisst: Chat geöffnet, aber keine Antwort erkannt. Läuft im Hintergrund.",
            mapOf("tage" to p("integer", "Wie weit zurück, Standard 3")), readOnly = true),
        tool("kalender_lesen", "Kalender lesen", "Liest die Termine aus dem Handy-Kalender (Samsung/Google und alles, was dort synchronisiert ist).",
            mapOf("tage" to p("integer", "Anzahl Tage ab heute, Standard 1"), "ab_morgen" to p("boolean", "true = ab morgen statt ab heute")), readOnly = true),
        tool("briefing_speichern", "Briefing speichern", "Speichert den Text, den Jarvis beim nächsten Briefing-Wecker (Mo–Fr 07:30, Sa 10:00, So 20:00) nutzt: Weckton, danach hört Lirim den Text in der Claude-App. " +
            "Gesprochene Sprache, KEIN Markdown, keine Aufzählungszeichen, keine Emojis, keine Links. Beginnt mit «Guten Morgen Lirim, hast du gut geschlafen?» " +
            "(Sonntagabend: «Guten Abend Lirim …» mit Wochenvorschau). Zuerst Privat, dann Beruflich. Etwa 1,5 bis 3 Minuten Sprechzeit. " +
            "Gib in «todos» IMMER auch die wichtigsten To-dos des Briefings mit; sie erscheinen in Jarvis zum Abhaken. Was schon offen auf der Liste steht, nicht nochmals eintragen.",
            mapOf("text" to p("string", "Der vorzulesende Text"),
                "todos" to strings("Die wichtigsten To-dos (höchstens 5), je ein kurzer Satz, z. B. «Swisscom-Rechnung prüfen»")), listOf("text")),
        tool("todos_lesen", "To-dos lesen", "Liest Lirims offene To-dos aus Jarvis, mit Nummer [id].", readOnly = true),
        tool("todos_hinzufuegen", "To-dos hinzufügen", "Trägt To-dos in Lirims Liste in Jarvis ein.",
            mapOf("todos" to strings("Je To-do ein kurzer Satz")), listOf("todos")),
        tool("todo_erledigt", "To-do abhaken", "Hakt ein To-do ab. Nur, wenn Lirim sagt, dass es erledigt ist.",
            mapOf("id" to p("integer", "Nummer aus todos_lesen")), listOf("id")),
        tool("zurueck_zu_claude", "Zurück zu Claude", "Schliesst die Pop-up-Fenster und holt die Claude-App wieder nach vorne (derselbe Chat). Rufe das am Ende JEDES Auftrags auf, " +
            "bei dem du Apps bedient hast – ausser Lirim wollte etwas zum Anschauen/Benutzen öffnen (YouTube, Navigation, Musik, Kamera, Anruf). " +
            "Gib IMMER «ansage» mit: ein bis drei kurze gesprochene Sätze mit dem Ergebnis bzw. der Antwort (kein Markdown, keine Emojis). " +
            "Jarvis spricht sie nur, wenn Lirims Sprachmodus durch den Auftrag unterbrochen wurde, und startet danach das Mikrofon in Claude neu.",
            mapOf("ansage" to p("string", "Kurzes Ergebnis zum Vorlesen, z. B. «Nachricht an Gruja ist gesendet.»"),
                "sprachmodus" to p("boolean", "Optional: true, wenn Lirim gerade per Sprache mit dir spricht; false bei getipptem Chat. Weglassen = Jarvis erkennt es selbst."))),
        tool("sprachmodus_starten", "Sprachmodus starten", "Tippt in der Claude-App auf den Knopf für den Sprachmodus (Claude muss vorne sein). " +
            "Nur verwenden, wenn Lirim es verlangt oder zum Einrichten. Findet Jarvis den Knopf nicht, listet es die Knöpfe auf; " +
            "dann mit «knopf» die richtige Beschriftung angeben – sie wird gemerkt.",
            mapOf("knopf" to p("string", "Optional: Beschriftung des Knopfs, z. B. aus bildschirm_lesen"))),
        tool("termin_eintragen", "Termin eintragen", "Trägt einen Termin in den Handy-Kalender ein, mit Erinnerung 1 Tag vorher " +
            "(bei Uhrzeit zusätzlich 2 Std. vorher). Vorher Titel, Datum, Zeit kurz wiederholen; nur fragen, wenn etwas fehlt.",
            mapOf("titel" to p("string", "Titel"), "datum" to p("string", "TT.MM.JJJJ"),
                "zeit" to p("string", "HH:MM; leer = ganztägig (z. B. Frist)"),
                "dauer_min" to p("integer", "Dauer in Minuten, Standard 60"),
                "ort" to p("string", "Ort (optional)"), "notiz" to p("string", "Notiz (optional)"),
                "erinnerung_tage" to p("integer", "Tage vorher erinnern, Standard 1; 0 = keine")), listOf("titel", "datum")),
        tool("termin_loeschen", "Termin löschen", "Löscht einen Termin, den Jarvis erstellt hat (Nr. aus termin_eintragen).",
            mapOf("id" to p("integer", "Termin-Nr.")), listOf("id")),
        tool("briefing_status", "Briefing-Status", "Zeigt die Briefing-Zeiten, den nächsten Termin und das zuletzt gespeicherte Briefing.", readOnly = true),
        tool("wecker_stellen", "Wecker stellen", "Stellt einen Wecker.",
            mapOf("stunde" to p("integer", "0–23"), "minute" to p("integer", "0–59"), "beschriftung" to p("string", "optional")),
            listOf("stunde", "minute")),
        tool("timer_stellen", "Timer stellen", "Stellt einen Timer.",
            mapOf("sekunden" to p("integer", "Dauer in Sekunden"), "beschriftung" to p("string", "optional")), listOf("sekunden")),
    )

    override fun tools(): List<JMap> = defs

    // ------------------------------------------------------------------ Ausführen

    private val screenTools = setOf("bildschirm_lesen", "screenshot", "tippen", "tippen_xy", "lange_druecken",
        "text_eingeben", "scrollen", "wischen", "taste", "warten")

    override fun call(name: String, args: JMap): ToolResult {
        if (Prefs.paused(ctx)) return ToolResult("Jarvis 2.0 ist pausiert. Lirim kann es in der App wieder einschalten.", isError = true)
        if (name in screenTools && JarvisService.instance == null) return ToolResult(ACC_OFF, isError = true)
        if (name == "whatsapp_senden" && JarvisService.instance == null) return ToolResult(ACC_OFF, isError = true)
        if (JarvisService.instance != null && (name in screenTools || name in setOf("app_oeffnen", "url_oeffnen", "whatsapp_senden")) &&
            name != "bildschirm_lesen" && name != "screenshot") Handsfree.begin(ctx)
        if (name in screenTools && name != "taste") {
            val fg = svc.foregroundPackage()
            if (Safety.blocked(fg)) return ToolResult(Safety.reason(Apps.labelFor(ctx, fg)), isError = true)
        }
        return when (name) {
            "apps_auflisten" -> ToolResult(Apps.list(ctx))
            "app_oeffnen" -> {
                val popup = !args.bool("vollbild") && Popup.wanted(ctx)
                val msg = Apps.open(ctx, args.str("name"), popup)
                if (msg.startsWith("App ") && msg.endsWith("geöffnet.")) after(msg + popupNote(popup, Apps.lastOpened), 2000)
                else ToolResult(msg, isError = true)
            }
            "bildschirm_lesen" -> ToolResult(svc.readScreen())
            "screenshot" -> {
                val img = svc.screenshot()
                if (img == null) ToolResult("Screenshot nicht möglich (diese App blockiert Bildschirmaufnahmen).", isError = true)
                else ToolResult(svc.lastShotInfo, img)
            }
            "tippen" -> {
                val id = if (args.has("id")) args.int("id", -1).takeIf { it > 0 } else null
                val txt = args.str("text").takeIf { it.isNotBlank() && it != "null" }
                when {
                    id != null -> after(svc.tap(id))
                    txt != null -> after(svc.tapText(txt))
                    else -> ToolResult("Gib id (Nummer aus der Liste) oder text (sichtbarer Text) an.", isError = true)
                }
            }
            "tippen_xy" -> after(if (svc.tapXY(args.dbl("x").toFloat(), args.dbl("y").toFloat())) "Getippt." else "Tippen fehlgeschlagen.")
            "lange_druecken" -> after(svc.longPress(args.int("id")))
            "text_eingeben" -> {
                val id = if (args.has("id")) args.int("id", -1).takeIf { it > 0 } else null
                after(svc.typeText(id, args.str("text"), args.bool("absenden")))
            }
            "scrollen" -> {
                val id = if (args.has("id")) args.int("id", -1).takeIf { it > 0 } else null
                after(svc.scroll(args.str("richtung", "runter"), id), 600)
            }
            "wischen" -> after(
                if (svc.swipe(args.dbl("x1").toFloat(), args.dbl("y1").toFloat(), args.dbl("x2").toFloat(), args.dbl("y2").toFloat(),
                        args.long("dauer_ms", 300))) "Gewischt." else "Wischen fehlgeschlagen.", 600)
            "taste" -> after(svc.press(args.str("taste")))
            "warten" -> {
                Thread.sleep(args.int("sekunden", 2).coerceIn(1, 15) * 1000L)
                after("Gewartet.", 0)
            }
            "url_oeffnen" -> {
                val popup = Popup.wanted(ctx)
                Popup.start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(args.str("url"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), popup)
                after("Link geöffnet." + popupNote(popup, null), 2000)
            }
            "kontakt_suchen" -> ToolResult(Contacts.describe(ctx, args.str("name")))
            "whatsapp_senden" -> {
                val r = whatsapp(args.str("an"), args.str("text"), args.bool("senden", true))
                if (!r.isError && r.text.startsWith("WhatsApp an ")) {
                    val name = r.text.removePrefix("WhatsApp an ").substringBefore(" (")
                    ToolResult(r.text + "\n" + Handsfree.finish(ctx, svc, "Die WhatsApp-Nachricht an $name ist gesendet.", null))
                } else r
            }
            "zurueck_zu_claude" -> {
                if (JarvisService.instance == null) ToolResult("Fehler: Bedienungshilfe aus.", isError = true)
                else {
                    val voice = if (args.has("sprachmodus")) args.bool("sprachmodus") else null
                    val msg = Handsfree.finish(ctx, svc, args.str("ansage").takeIf { it != "null" }.orEmpty(), voice)
                    ToolResult(msg, isError = msg.startsWith("Fehler"))
                }
            }
            "sprachmodus_starten" -> {
                if (JarvisService.instance == null) ToolResult(ACC_OFF, isError = true)
                else {
                    if (!svc.claudeOnTop()) { svc.backToClaude(); svc.waitSettled(2500) }
                    val msg = svc.startClaudeVoice(args.str("knopf").takeIf { it.isNotBlank() && it != "null" })
                    ToolResult(msg, isError = !msg.startsWith("Sprachmodus gestartet"))
                }
            }
            "termin_eintragen" -> ToolResult(CalendarWrite.add(ctx, args.str("titel"), args.str("datum"), args.str("zeit"),
                args.int("dauer_min", 60), args.str("ort"), args.str("notiz"), args.int("erinnerung_tage", 1).coerceIn(0, 14)))
            "termin_loeschen" -> ToolResult(CalendarWrite.delete(ctx, args.long("id", -1)))
            "kontaktbild_setzen" -> contactPhoto(args.str("kontakt"), args.str("ordner"), args.bool("nur_zeigen"))
            "anrufen" -> ToolResult(Contacts.call(ctx, args.str("wen")))
            "nachrichten_lesen" -> ToolResult(
                NotificationListener.asText(args.int("anzahl", 15).coerceIn(1, 60)) +
                    if (!NotificationListener.hasAccess(ctx)) "\n(Hinweis: Benachrichtigungszugriff ist nicht erteilt – Lirim muss ihn in Jarvis 2.0 erlauben.)" else ""
            )
            "verlauf_abfragen" -> verlauf(args)
            "offene_unterhaltungen" -> ToolResult(offene(args.int("tage", 3).coerceIn(1, 60)).text + "\n\n" + Store.get(ctx).todosText())
            "kalender_lesen" -> ToolResult(DayInfo.eventsText(ctx, args.int("tage", 1), args.bool("ab_morgen")))
            "briefing_speichern" -> {
                val t = args.str("text").trim()
                if (t.length < 20) ToolResult("Text fehlt oder ist zu kurz.", isError = true)
                else {
                    val store = Store.get(ctx)
                    store.saveBriefing(t); Briefing.schedule(ctx)
                    args.strs("todos").take(5).forEach { store.addTodo(it) }
                    ToolResult("Briefing gespeichert (${t.length} Zeichen). ${Briefing.nextText(ctx)}\n${store.todosText()}")
                }
            }
            "todos_lesen" -> ToolResult(Store.get(ctx).todosText())
            "todos_hinzufuegen" -> {
                val store = Store.get(ctx)
                val n = args.strs("todos").take(20).count { store.addTodo(it) }
                ToolResult("$n To-do(s) eingetragen.\n${store.todosText()}")
            }
            "todo_erledigt" -> {
                val store = Store.get(ctx)
                val todo = store.openTodos().firstOrNull { it.id == args.long("id", -1) }
                if (todo == null) ToolResult("Kein offenes To-do mit dieser Nummer.\n${store.todosText()}", isError = true)
                else { store.setTodoDone(todo.id, true); ToolResult("Erledigt: ${todo.text}\n${store.todosText()}") }
            }
            "briefing_status" -> {
                val b = Store.get(ctx).briefing()
                ToolResult("Zeiten: Mo–Fr ${Prefs.briefWerktag(ctx).ifBlank { "aus" }}, Sa ${Prefs.briefSamstag(ctx).ifBlank { "aus" }}, " +
                    "So ${Prefs.briefSonntag(ctx).ifBlank { "aus" }}.\n${Briefing.nextText(ctx)}\n" +
                    (if (b == null) "Noch kein Briefing gespeichert." else "Zuletzt gespeichert ${Store.t(b.first)}:\n${b.second}"))
            }
            "wecker_stellen" -> {
                ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, args.int("stunde"))
                    .putExtra(AlarmClock.EXTRA_MINUTES, args.int("minute"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Wecker auf %02d:%02d gestellt.".format(args.int("stunde"), args.int("minute")))
            }
            "timer_stellen" -> {
                ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, args.int("sekunden"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Timer über ${args.int("sekunden")} Sekunden gestellt.")
            }
            else -> ToolResult("Unbekanntes Werkzeug: $name", isError = true)
        }
    }

    private fun verlauf(args: JMap): ToolResult {
        val h = args.int("stunden", 24).coerceIn(1, 2000)
        val bereich = args.str("bereich", "alle").ifBlank { "alle" }
        val app = args.str("app").takeIf { it.isNotBlank() && it != "null" }
        val store = Store.get(ctx)
        val list = store.since(System.currentTimeMillis() - h * 3_600_000L, bereich, app, args.int("max", 150).coerceIn(1, 500))
        val head = "Mitgeschriebener Verlauf der letzten $h Stunden (${if (bereich == "alle") "privat + beruflich" else bereich}" +
            (if (app != null) ", App: $app" else "") + "), neueste zuerst. Insgesamt gespeichert: ${store.count()}." +
            (if (!NotificationListener.hasAccess(ctx)) "\nACHTUNG: Benachrichtigungszugriff fehlt – es wird nichts mitgeschrieben." else "")
        if (list.isEmpty()) return ToolResult("$head\nKeine Einträge.")
        return ToolResult(head + "\n" + list.joinToString("\n") {
            "${Store.t(it.time)} · ${it.bereich} · ${it.app}" + (if (it.conv.isNotBlank()) " · Chat «${it.conv}»" else "") +
                " · ${it.sender}: ${it.text.take(400)}"
        })
    }

    private fun offene(tage: Int): ToolResult {
        val o = Store.get(ctx).offen(System.currentTimeMillis() - tage * 86_400_000L)
        if (o.isEmpty()) return ToolResult("Keine unbeantworteten Chats in den letzten $tage Tagen (soweit mitgeschrieben).")
        val sb = StringBuilder("Unbeantwortete Chats der letzten $tage Tage:\n")
        for (bereich in listOf(Watch.PRIVAT, Watch.BERUFLICH)) {
            val l = o.filter { it.bereich == bereich }
            if (l.isEmpty()) continue
            sb.append(bereich.uppercase()).append(":\n")
            l.forEach {
                sb.append("- ${it.app} · «${it.conv}» · ${it.anzahl} Nachricht(en), zuletzt ${Store.t(it.lastTime)}")
                    .append(if (it.gelesen) " (gelesen, nicht beantwortet)" else " (ungelesen)")
                    .append(": ${it.lastText.take(200)}\n")
            }
        }
        return ToolResult(sb.toString().trimEnd())
    }

    /** Nach einer Aktion: warten, bis der Bildschirm ruhig ist, und ihn mitschicken (ausser bei gesperrten Apps). */
    private fun after(msg: String, delayMs: Long = 900): ToolResult {
        if (JarvisService.instance == null) return ToolResult("$msg\n\n(Bedienungshilfe aus – Bildschirm kann nicht gelesen werden.)")
        if (delayMs > 0) svc.waitSettled(delayMs + 1500)
        Handsfree.note(svc)
        val fg = svc.foregroundPackage()
        if (Safety.blocked(fg)) return ToolResult("$msg\n\n${Safety.reason(Apps.labelFor(ctx, fg))}")
        val failed = msg.startsWith("Fehler") || msg.contains("fehlgeschlagen") || msg.startsWith("Kein")
        return ToolResult("$msg\n\nAktueller Bildschirm:\n${svc.readScreen()}", isError = failed)
    }

    /** Hinweis für Claude, ob die App als Pop-up über Claude läuft oder doch im Vollbild gelandet ist. */
    private fun popupNote(requested: Boolean, pkg: String?): String {
        if (!requested || JarvisService.instance == null) return ""
        svc.waitSettled(2500)
        val app = pkg?.takeIf { it.isNotBlank() } ?: svc.foregroundPackage()
        return if (svc.isPopup(app) && svc.claudeVisible()) {
            Handsfree.openedPopup(app)
            " (Als Pop-up über Claude.)"
        } else {
            ActionLog.add("Kein Pop-up möglich: ${Apps.labelFor(ctx, app)}")
            " (Pop-up nicht möglich – läuft im Vollbild. Gib bei zurueck_zu_claude eine ansage mit.)"
        }
    }

    private fun contactPhoto(who: String, folder: String, previewOnly: Boolean): ToolResult {
        if (who.isBlank()) return ToolResult("Kontaktname fehlt.", isError = true)
        if (!ContactPhoto.canReadImages(ctx) || !ContactPhoto.canWrite(ctx))
            return ToolResult("Jarvis 2.0 darf Galerie oder Kontakte noch nicht ändern. Lirim muss in Jarvis 2.0 «Kontakte & Anrufe erlauben» " +
                "nochmals antippen und «Fotos» sowie «Kontakte» erlauben.", isError = true)
        val (hit, err) = Contacts.resolve(ctx, who)
        if (hit == null || Contacts.looksLikeNumber(who)) return ToolResult(err ?: "Bitte einen Kontaktnamen angeben, keine Nummer.", isError = true)
        val img = ContactPhoto.newestImage(ctx, folder.takeIf { it.isNotBlank() && it != "null" })
            ?: return ToolResult("Kein Bild in der Galerie gefunden" + (if (folder.isNotBlank()) " (Ordner «$folder»)." else "."), isError = true)
        val ageMin = (System.currentTimeMillis() / 1000 - img.addedSec) / 60
        val info = "Bild: ${img.name} (Ordner ${img.folder}, vor $ageMin Min. gespeichert)"
        val thumb = try { ContactPhoto.preview(ctx, img.uri) } catch (_: Exception) { null }
        if (previewOnly) return ToolResult("Vorschau – nichts geändert.\n$info", thumb)
        val (ok, e) = try { ContactPhoto.set(ctx, hit.name, img.uri) } catch (ex: Exception) { 0 to (ex.message ?: "Fehler") }
        return if (ok > 0) ToolResult("Profilbild von ${hit.name} gesetzt.\n$info", thumb)
        else ToolResult(e ?: "Bild konnte nicht gesetzt werden.", thumb, isError = true)
    }

    private fun whatsapp(to: String, text: String, send: Boolean): ToolResult {
        if (to.isBlank() || text.isBlank()) return ToolResult("Empfänger und Text sind nötig.", isError = true)
        val (hit, err) = Contacts.resolve(ctx, to)
        if (hit == null) return ToolResult(err ?: "Kontakt nicht gefunden.", isError = true)
        val digits = Contacts.intlDigits(hit.number)
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            ctx.packageManager.getLaunchIntentForPackage(it) != null
        } ?: return ToolResult("WhatsApp ist nicht installiert.", isError = true)
        val uri = Uri.parse("https://wa.me/$digits?text=" + Uri.encode(text))
        val popup = Popup.wanted(ctx)
        Popup.start(ctx, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), popup)
        svc.waitSettled(4000)
        if (popup && svc.isPopup(pkg) && svc.claudeVisible()) Handsfree.openedPopup(pkg)
        Handsfree.note(svc)
        if (!send) return after("Chat mit ${hit.name} (${hit.number}) geöffnet, Text eingefüllt – noch NICHT gesendet.", 0)

        val sendLabel = Regex("^(senden|send|envoyer|dërgo)$", RegexOption.IGNORE_CASE)
        var button: Int? = null
        repeat(10) {
            if (button == null) {
                button = svc.findClickable(sendLabel, "send")
                if (button == null) Thread.sleep(500)
            }
        }
        val b = button ?: return after("Chat mit ${hit.name} ist offen und der Text eingefüllt, aber ich finde den Senden-Knopf nicht. " +
            "Lies den Bildschirm und tippe selbst auf Senden.", 0)
        svc.tap(b)
        svc.waitSettled(2500)
        val left = svc.editText().orEmpty().trim()
        return if (left.isEmpty() || left != text.trim()) {
            ToolResult("WhatsApp an ${hit.name} (${hit.number}) gesendet: «$text»")
        } else {
            after("Auf Senden getippt, aber der Text steht noch im Feld – bitte prüfen.", 0)
        }
    }
}
