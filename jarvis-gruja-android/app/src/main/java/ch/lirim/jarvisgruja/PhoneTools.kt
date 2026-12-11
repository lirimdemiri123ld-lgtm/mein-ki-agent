package ch.lirim.jarvisgruja

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock

/**
 * Die Werkzeuge, die Claude über MCP auf dem Handy aufrufen kann.
 * Jarvis denkt nicht selbst – es führt nur aus, was Claude schickt.
 */
class PhoneTools(private val svc: JarvisService) : ToolHost {

    override fun log(line: String) = ActionLog.add(line)

    // ------------------------------------------------------------------ Beschreibung für Claude

    private fun p(type: String, desc: String) = jobj("type" to type, "description" to desc)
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
        tool("apps_auflisten", "Lista e aplikacioneve", "Liston të gjitha aplikacionet në telefonin e përdoruesit me emër dhe emër paketi.", readOnly = true),
        tool("app_oeffnen", "Hap aplikacionin (telefon)", "Hap në telefonin e përdoruesit një aplikacion sipas emrit (p.sh. 'WhatsApp', 'Instagram', 'YouTube'). Pastaj kthen ekranin e ri.",
            mapOf("name" to p("string", "Emri i aplikacionit ose emri i paketës")), listOf("name")),
        tool("bildschirm_lesen", "Lexo ekranin", "Lexon ekranin aktual të telefonit si listë elementesh me numra [id], me tekst dhe veti (k = mund të preket).", readOnly = true),
        tool("screenshot", "Screenshot", "Bën një foto të ekranit. Përdore kur lista e elementeve është bosh ose e paqartë (p.sh. lojëra, harta, fotografi).", readOnly = true),
        tool("tippen", "Prek", "Prek një element: me numër (id) nga bildschirm_lesen OSE me tekstin e dukshëm.",
            mapOf("id" to p("integer", "Numri i elementit"), "text" to p("string", "teksti i dukshëm, p.sh. emri i një bisede"))),
        tool("tippen_xy", "Prek në koordinata", "Prek ekranin në koordinata (piksela të vërtetë).",
            mapOf("x" to p("number", "x në px"), "y" to p("number", "y në px")), listOf("x", "y")),
        tool("lange_druecken", "Shtyp gjatë", "Shtyp gjatë mbi një element (p.sh. për menu).",
            mapOf("id" to p("integer", "Numri i elementit")), listOf("id")),
        tool("text_eingeben", "Shkruaj tekst", "Shkruan tekst në një fushë (zëvendëson përmbajtjen). Pa id: fusha aktive.",
            mapOf("text" to p("string", "Teksti"), "id" to p("integer", "Numri i fushës (opsional)"),
                "absenden" to p("boolean", "Pastaj shtyp Enter/Kërko")), listOf("text")),
        tool("scrollen", "Lëviz", "Lëviz përmbajtjen (runter = poshtë, hoch = lart, links = majtas, rechts = djathtas).",
            mapOf("richtung" to en("Drejtimi", "runter", "hoch", "links", "rechts"), "id" to p("integer", "Opsional: elementi që lëviz")),
            listOf("richtung")),
        tool("wischen", "Rrëshqit", "Rrëshqet gishtin nga (x1,y1) te (x2,y2) në piksela.",
            mapOf("x1" to p("number", ""), "y1" to p("number", ""), "x2" to p("number", ""), "y2" to p("number", ""),
                "dauer_ms" to p("integer", "Kohëzgjatja, standard 300")), listOf("x1", "y1", "x2", "y2")),
        tool("taste", "Tast i sistemit", "Shtyp një tast të sistemit (zurueck = mbrapa, home = ekrani kryesor, letzte_apps = aplikacionet e fundit, benachrichtigungen = njoftimet, schnelleinstellungen = cilësimet e shpejta, enter).",
            mapOf("taste" to en("Tasti", "zurueck", "home", "letzte_apps", "benachrichtigungen", "schnelleinstellungen", "enter")), listOf("taste")),
        tool("warten", "Prit", "Pret disa sekonda (p.sh. derisa të ngarkohet diçka) dhe pastaj lexon ekranin.",
            mapOf("sekunden" to p("integer", "1–15")), listOf("sekunden"), readOnly = true),
        tool("url_oeffnen", "Hap lidhjen", "Hap një adresë interneti ose lidhje (https:, geo:, mailto:, tel:).",
            mapOf("url" to p("string", "Adresa")), listOf("url")),
        tool("kontakt_suchen", "Kërko kontakt", "Kërkon një kontakt në telefon (emri → numri). Gjen edhe shkrime të përafërta.",
            mapOf("name" to p("string", "Emri ose pjesë e tij")), listOf("name"), readOnly = true),
        tool("whatsapp_senden", "Dërgo WhatsApp (telefon)", "Dërgon një mesazh të VËRTETË WhatsApp nga telefoni i përdoruesit te një kontakt (emër) ose numër. " +
            "Përdore gjithmonë kur përdoruesi thotë «dërgo/shkruaj X në WhatsApp» – në vend të një drafti. " +
            "Hap bisedën, shkruan tekstin dhe prek Dërgo. Me senden=false vetëm e përgatit.",
            mapOf("an" to p("string", "Emri i kontaktit ose numri i telefonit"), "text" to p("string", "Mesazhi"),
                "senden" to p("boolean", "Standard true; false = vetëm përgatit")), listOf("an", "text")),
        tool("anrufen", "Telefono", "Nis në telefonin e përdoruesit një thirrje te një kontakt (emër) ose numër.",
            mapOf("wen" to p("string", "Emri i kontaktit ose numri")), listOf("wen")),
        tool("nachrichten_lesen", "Lexo njoftimet", "Lexon njoftimet më të reja (WhatsApp, e-mail, SMS, aplikacione të tjera) me dërguesin dhe tekstin.",
            mapOf("anzahl" to p("integer", "Sa, standard 15")), readOnly = true),
        tool("wecker_stellen", "Vendos alarmin", "Vendos një alarm (zgjues).",
            mapOf("stunde" to p("integer", "0–23"), "minute" to p("integer", "0–59"), "beschriftung" to p("string", "opsional")),
            listOf("stunde", "minute")),
        tool("timer_stellen", "Vendos kohëmatësin", "Vendos një kohëmatës (timer).",
            mapOf("sekunden" to p("integer", "Kohëzgjatja në sekonda"), "beschriftung" to p("string", "opsional")), listOf("sekunden")),
    )

    override fun tools(): List<JMap> = defs

    // ------------------------------------------------------------------ Ausführen

    private val screenTools = setOf("bildschirm_lesen", "screenshot", "tippen", "tippen_xy", "lange_druecken",
        "text_eingeben", "scrollen", "wischen", "taste", "warten")

    override fun call(name: String, args: JMap): ToolResult {
        if (Prefs.paused(svc)) return ToolResult("Jarvis është në pauzë. Mund të ndizet përsëri në aplikacionin Jarvis.", isError = true)
        if (name in screenTools && name != "taste") {
            val fg = svc.foregroundPackage()
            if (Safety.blocked(fg)) return ToolResult(Safety.reason(Apps.labelFor(svc, fg)), isError = true)
        }
        return when (name) {
            "apps_auflisten" -> ToolResult(Apps.list(svc))
            "app_oeffnen" -> {
                val msg = Apps.open(svc, args.str("name"))
                if (msg.startsWith("Aplikacioni ") && msg.endsWith(" u hap.")) after(msg, 2000) else ToolResult(msg, isError = true)
            }
            "bildschirm_lesen" -> ToolResult(svc.readScreen())
            "screenshot" -> {
                val img = svc.screenshot()
                if (img == null) ToolResult("Gabim: screenshot nuk është i mundur (ky aplikacion i bllokon fotot e ekranit).", isError = true)
                else ToolResult(svc.lastShotInfo, img)
            }
            "tippen" -> {
                val id = if (args.has("id")) args.int("id", -1).takeIf { it > 0 } else null
                val txt = args.str("text").takeIf { it.isNotBlank() && it != "null" }
                when {
                    id != null -> after(svc.tap(id))
                    txt != null -> after(svc.tapText(txt))
                    else -> ToolResult("Gabim: jep id (numrin nga lista) ose text (tekstin e dukshëm).", isError = true)
                }
            }
            "tippen_xy" -> after(if (svc.tapXY(args.dbl("x").toFloat(), args.dbl("y").toFloat())) "U prek." else "Gabim: prekja dështoi.")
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
                        args.long("dauer_ms", 300))) "U rrëshqit." else "Gabim: rrëshqitja dështoi.", 600)
            "taste" -> after(svc.press(args.str("taste")))
            "warten" -> {
                Thread.sleep(args.int("sekunden", 2).coerceIn(1, 15) * 1000L)
                after("U prit.", 0)
            }
            "url_oeffnen" -> {
                svc.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(args.str("url"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                after("Lidhja u hap.", 2000)
            }
            "kontakt_suchen" -> ToolResult(Contacts.describe(svc, args.str("name")))
            "whatsapp_senden" -> whatsapp(args.str("an"), args.str("text"), args.bool("senden", true))
            "anrufen" -> ToolResult(Contacts.call(svc, args.str("wen")))
            "nachrichten_lesen" -> ToolResult(
                NotificationListener.asText(args.int("anzahl", 15).coerceIn(1, 60)) +
                    if (!NotificationListener.hasAccess(svc)) "\n(Shënim: qasja te njoftimet nuk është lejuar – duhet lejuar në aplikacionin Jarvis.)" else ""
            )
            "wecker_stellen" -> {
                svc.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, args.int("stunde"))
                    .putExtra(AlarmClock.EXTRA_MINUTES, args.int("minute"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Alarmi u vendos për %02d:%02d.".format(args.int("stunde"), args.int("minute")))
            }
            "timer_stellen" -> {
                svc.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, args.int("sekunden"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Kohëmatësi u vendos për ${args.int("sekunden")} sekonda.")
            }
            else -> ToolResult("Gabim: mjet i panjohur: $name", isError = true)
        }
    }

    /** Nach einer Aktion: warten, bis der Bildschirm ruhig ist, und ihn mitschicken (ausser bei gesperrten Apps). */
    private fun after(msg: String, delayMs: Long = 900): ToolResult {
        if (delayMs > 0) svc.waitSettled(delayMs + 1500)
        val fg = svc.foregroundPackage()
        if (Safety.blocked(fg)) return ToolResult("$msg\n\n${Safety.reason(Apps.labelFor(svc, fg))}")
        val failed = msg.startsWith("Gabim")
        return ToolResult("$msg\n\nEkrani aktual:\n${svc.readScreen()}", isError = failed)
    }

    private fun whatsapp(to: String, text: String, send: Boolean): ToolResult {
        if (to.isBlank() || text.isBlank()) return ToolResult("Gabim: duhen marrësi dhe teksti.", isError = true)
        val (hit, err) = Contacts.resolve(svc, to)
        if (hit == null) return ToolResult(err ?: "Gabim: kontakti nuk u gjet.", isError = true)
        val digits = Contacts.intlDigits(hit.number)
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            svc.packageManager.getLaunchIntentForPackage(it) != null
        } ?: return ToolResult("Gabim: WhatsApp nuk është i instaluar.", isError = true)
        val uri = Uri.parse("https://wa.me/$digits?text=" + Uri.encode(text))
        svc.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        svc.waitSettled(4000)
        if (!send) return after("Biseda me ${hit.name} (${hit.number}) u hap, teksti u shkrua – ende NUK është dërguar.", 0)

        val sendLabel = Regex("^(senden|send|envoyer|dërgo)$", RegexOption.IGNORE_CASE)
        var button: Int? = null
        repeat(10) {
            if (button == null) {
                button = svc.findClickable(sendLabel, "send")
                if (button == null) Thread.sleep(500)
            }
        }
        val b = button ?: return after("Gabim: biseda me ${hit.name} është e hapur dhe teksti u shkrua, por butoni Dërgo nuk u gjet. " +
            "Lexo ekranin dhe prek vetë Dërgo.", 0)
        svc.tap(b)
        svc.waitSettled(2500)
        val left = svc.editText().orEmpty().trim()
        return if (left.isEmpty() || left != text.trim()) {
            ToolResult("WhatsApp u dërgua te ${hit.name} (${hit.number}): «$text»")
        } else {
            after("Gabim: u prek Dërgo, por teksti është ende në fushë – kontrollo.", 0)
        }
    }
}
