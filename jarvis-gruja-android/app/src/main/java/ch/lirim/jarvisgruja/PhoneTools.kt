package ch.lirim.jarvisgruja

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
        private const val WA_SENT = "WhatsApp u dërgua te"
        const val ACC_OFF = "Ndihma e qasjes e Jarvis është tani e FIKUR (p.sh. për TWINT). " +
            "Veprimet në ekran nuk punojnë – leximi (nachrichten_lesen, verlauf_abfragen, offene_unterhaltungen, kalender_lesen) " +
            "dhe briefing_speichern punojnë ende. Thuaji të prekë çelësin «Jarvis» në menunë e shpejtë."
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
        tool("apps_auflisten", "Lista e aplikacioneve", "Liston të gjitha aplikacionet në telefon me emër dhe emër paketi.", readOnly = true),
        tool("app_oeffnen", "Hap aplikacionin (telefon)", "Hap në telefon një aplikacion sipas emrit (p.sh. 'WhatsApp', 'Instagram', 'YouTube'). Pastaj kthen ekranin e ri. " +
            "Hapet si dritare e vogël mbi Claude, kur është e mundur. Në fund të detyrës: zurueck_zu_claude.",
            mapOf("name" to p("string", "Emri i aplikacionit ose emri i paketës"),
                "ekran_i_plote" to p("boolean", "true = hape në ekran të plotë (kur ajo do ta përdorë vetë: YouTube, navigim, kamera)")), listOf("name")),
        tool("zurueck_zu_claude", "Kthehu te Claude", "Mbyll dritaret e vogla dhe e sjell aplikacionin Claude përsëri përpara (e njëjta bisedë). " +
            "Thirre në fund të ÇDO detyre ku ke hapur ose përdorur aplikacione – përveç kur ajo do ta shikojë ose përdorë vetë aplikacionin " +
            "(YouTube, muzikë, navigim, kamera, thirrje) ose kur duhet të prekë vetë diçka (Dërgo, fjalëkalim, kod)."),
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
        tool("whatsapp_senden", "Dërgo WhatsApp (telefon)", "Dërgon një mesazh të VËRTETË WhatsApp nga telefoni te një kontakt (emër, p.sh. 'Lirim') ose numër. " +
            "Përdore gjithmonë kur thotë «dërgo/shkruaj X në WhatsApp» – në vend të një drafti. " +
            "Hap bisedën, shkruan tekstin dhe prek Dërgo. Me senden=false vetëm e përgatit.",
            mapOf("an" to p("string", "Emri i kontaktit ose numri i telefonit"), "text" to p("string", "Mesazhi"),
                "senden" to p("boolean", "Standard true; false = vetëm përgatit")), listOf("an", "text")),
        tool("kontaktbild_setzen", "Vendos foton e kontaktit (telefon)", "Vendos me një hap foton e profilit (foton e rrumbullakët) të një kontakti – " +
            "GJITHMONË në vend që të klikosh në aplikacionin e kontakteve. Merr foton MË TË RE të galerisë (opsionale vetëm nga një dosje, p.sh. 'WhatsApp'). " +
            "Për «merre foton e fundit nga X»: hap foton në WhatsApp, prek Ruaj lart (shigjeta), pastaj thirr këtë mjet. " +
            "Me nur_zeigen=true vetëm tregohet fotoja dhe nuk ndryshohet asgjë.",
            mapOf("kontakt" to p("string", "Emri i kontaktit"),
                "ordner" to p("string", "Opsional: vetëm fotot nga kjo dosje e galerisë, p.sh. 'WhatsApp'"),
                "nur_zeigen" to p("boolean", "true = vetëm parapamje, mos ndrysho asgjë")), listOf("kontakt")),
        tool("anrufen", "Telefono", "Nis një thirrje te një kontakt (emër) ose numër.",
            mapOf("wen" to p("string", "Emri i kontaktit ose numri")), listOf("wen")),
        tool("nachrichten_lesen", "Lexo njoftimet", "Lexon njoftimet më të reja (WhatsApp, e-mail, SMS, aplikacione të tjera) me dërguesin dhe tekstin.",
            mapOf("anzahl" to p("integer", "Sa, standard 15")), readOnly = true),
        tool("verlauf_abfragen", "Historiku", "Lexon historikun e regjistruar VAZHDIMISHT (pa hapur asnjë aplikacion, punon në sfond): " +
            "WhatsApp, SMS, Gmail, Outlook, Teams, aplikacioni i shkollës, myHelsana, mySWICA, My Swisscom, MySalt, Post, kujtues, kalendari. " +
            "Çdo rresht ka fushën privat/beruflich (privat/punë). Për briefing dhe «çfarë është e hapur?» përdor GJITHMONË këtë mjet në vend që të hapësh WhatsApp.",
            mapOf("stunden" to p("integer", "Sa orë mbrapa, standard 24, maks. 2000"),
                "bereich" to en("privat, beruflich (punë) ose alle (të gjitha)", "alle", "privat", "beruflich"),
                "app" to p("string", "Opsional: vetëm ky aplikacion, p.sh. 'WhatsApp'"),
                "max" to p("integer", "Numri maksimal i rreshtave, standard 150")), readOnly = true),
        tool("offene_unterhaltungen", "Bisedat pa përgjigje", "Bisedat (WhatsApp, SMS, Teams) ku dikush ka shkruar dhe ajo NUK është përgjigjur ende – " +
            "të ndara privat/punë, me mesazhin e fundit, plus detyrat e hapura. «gelesen» do të thotë: biseda u hap, por nuk u gjet përgjigje. Punon në sfond.",
            mapOf("tage" to p("integer", "Sa ditë mbrapa, standard 3")), readOnly = true),
        tool("kalender_lesen", "Lexo kalendarin", "Lexon takimet nga kalendari i telefonit (Samsung/Google dhe çdo gjë që sinkronizohet aty).",
            mapOf("tage" to p("integer", "Numri i ditëve nga sot, standard 1"), "ab_morgen" to p("boolean", "true = nga nesër në vend të sot")), readOnly = true),
        tool("briefing_speichern", "Ruaj briefing-un", "Ruan tekstin që Jarvis përdor te zgjuesi i ardhshëm i briefing-ut: tingull zgjimi, pastaj ajo e dëgjon tekstin në aplikacionin Claude. " +
            "NË SHQIP, gjuhë e folur, PA Markdown, pa pika liste, pa emoji, pa lidhje. Fillon me «Mirëmëngjes, si ke fjetur?» " +
            "(të dielën në mbrëmje: «Mirëmbrëma …» me një vështrim për javën). Fillimisht privat, pastaj punë. Rreth 1,5 deri 3 minuta të folura. " +
            "Në «todos» jep GJITHMONË edhe detyrat më të rëndësishme; ato shfaqen në Jarvis për t'u shënuar. Mos shto përsëri ato që janë tashmë të hapura në listë.",
            mapOf("text" to p("string", "Teksti për t'u lexuar"),
                "todos" to strings("Detyrat më të rëndësishme (maks. 5), secila një fjali e shkurtër")), listOf("text")),
        tool("todos_lesen", "Lexo detyrat", "Lexon detyrat e hapura nga Jarvis, me numër [id].", readOnly = true),
        tool("todos_hinzufuegen", "Shto detyra", "Shton detyra në listën e Jarvis.",
            mapOf("todos" to strings("Për çdo detyrë një fjali e shkurtër")), listOf("todos")),
        tool("todo_erledigt", "Shëno detyrën si të kryer", "Shënon një detyrë si të kryer. Vetëm kur ajo thotë që është kryer.",
            mapOf("id" to p("integer", "Numri nga todos_lesen")), listOf("id")),
        tool("aplikim_shto", "Shëno aplikimin (RAV)", "Shënon një aplikim për punë të dërguar (RAV kërkon 16 në muaj). " +
            "Përdore kur ajo thotë që ka dërguar një aplikim, ose kur sheh qartë në historik që është dërguar një aplikim (konfirmim nga firma, jobs.ch etj.) – atëherë pyet fillimisht.",
            mapOf("firma" to p("string", "Firma dhe/ose pozita, p.sh. 'Coop – shitëse'"),
                "data" to p("string", "Opsionale: data si DD.MM.YYYY nëse nuk është sot")), listOf("firma")),
        tool("aplikimet_lexo", "Aplikimet (RAV)", "Tregon sa aplikime janë dërguar këtë muaj nga 16, sa mbeten dhe listën. " +
            "Përfshije GJITHMONË në çdo briefing (një fjali), sidomos kur është prapa.",
            mapOf("muaji_kaluar" to p("boolean", "true = muaji i kaluar (p.sh. për formularin e RAV)")), readOnly = true),
        tool("aplikim_fshij", "Fshi aplikimin", "Fshin një aplikim të shënuar gabimisht.",
            mapOf("id" to p("integer", "Numri nga aplikimet_lexo")), listOf("id")),
        tool("dokumentet_lista", "Dokumentet për aplikime", "Liston dokumentet që ajo ka ngarkuar në Jarvis për aplikime: CV, dëftesa pune, diploma, certifikata. " +
            "Përdore para çdo aplikimi ose letre motivimi.", readOnly = true),
        tool("dokument_lexo", "Lexo dokumentin", "Kthen faqet e një dokumenti (PDF ose foto) si imazhe, që t'i lexosh: p.sh. CV-në për të shkruar një letër motivimi " +
            "me të dhënat e saj të vërteta (emri, adresa, përvoja, gjuhët). Mos shpik asgjë që nuk është në dokumente.",
            mapOf("emri" to p("string", "Emri i dokumentit ose pjesë e tij, p.sh. 'CV' ose 'Lebenslauf'"),
                "nga_faqja" to p("integer", "Nga cila faqe, standard 1"),
                "faqe" to p("integer", "Sa faqe, standard 3, maks. 5")), listOf("emri"), readOnly = true),
        tool("dokument_dergo", "Dërgo dokumentet (e-mail)", "Hap një e-mail të ri në telefon me dokumentet e zgjedhura si shtojca, marrësin, temën dhe tekstin. " +
            "NUK dërgohet automatikisht: pas kësaj lexo ekranin, tregoji përmbledhjen dhe pyete nëse ta dërgosh; vetëm pas «po» prek Dërgo. " +
            "Pas dërgimit shëno aplikimin me aplikim_shto.",
            mapOf("dokumentet" to strings("Emrat e dokumenteve nga dokumentet_lista"),
                "per" to p("string", "Adresa e e-mailit të marrësit"),
                "tema" to p("string", "Tema e e-mailit, p.sh. 'Bewerbung als Verkäuferin'"),
                "teksti" to p("string", "Teksti i e-mailit (zakonisht në gjermanisht për firmat në Zvicër)"),
                "app" to en("Aplikacioni i e-mailit (opsional)", "gmail", "outlook", "zgjidh")), listOf("dokumentet")),
        tool("dokumentet_ne_shkarkime", "Dokumentet për formularë online", "Kopjon dokumentet e aplikimit në dosjen Downloads › Jarvis-Aplikime, " +
            "që dritarja e ngarkimit të faqeve të punës (jobs.ch, faqet e firmave) t'i gjejë. Përdore para se të plotësosh një formular online.", emptyMap()),
        tool("termin_shto", "Shto takim në kalendar", "Shton një takim në kalendarin e telefonit (Samsung/Google), me kujtesë një ditë më parë " +
            "(dhe 2 orë më parë kur ka orë). Përdore për takime RAV, intervista pune, mjek, shkollë, afate (p.sh. dorëzimi i formularëve). " +
            "Para se ta ruash, përsërit shkurt titullin, datën dhe orën; pyet vetëm nëse diçka mungon.",
            mapOf("titulli" to p("string", "P.sh. 'RAV – bisedë me këshilltarin'"),
                "data" to p("string", "DD.MM.YYYY"),
                "ora" to p("string", "HH:MM; bosh = gjithë ditën (p.sh. afat)"),
                "kohezgjatja_min" to p("integer", "Sa minuta, standard 60"),
                "vendi" to p("string", "Adresa ose vendi (opsional)"),
                "shenim" to p("string", "Çka duhet marrë me vete ose përgatitur (opsional)"),
                "kujtese_dite" to p("integer", "Sa ditë më parë kujtesa, standard 1; 0 = pa")), listOf("titulli", "data")),
        tool("termin_fshij", "Fshi takimin", "Fshin një takim që e ka krijuar Jarvis (numri nga termin_shto).",
            mapOf("id" to p("integer", "Numri i takimit")), listOf("id")),
        tool("briefing_status", "Statusi i briefing-ut", "Tregon oraret e briefing-ut, briefing-un e ardhshëm dhe tekstin e ruajtur së fundi.", readOnly = true),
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
        if (Prefs.paused(ctx)) return ToolResult("Jarvis është në pauzë. Mund të ndizet përsëri në aplikacionin Jarvis.", isError = true)
        if (name in screenTools && JarvisService.instance == null) return ToolResult(ACC_OFF, isError = true)
        if (name == "whatsapp_senden" && JarvisService.instance == null) return ToolResult(ACC_OFF, isError = true)
        if (name in setOf("app_oeffnen", "url_oeffnen", "whatsapp_senden", "dokument_dergo") && JarvisService.instance != null) Return.begin()
        if (name in screenTools && name != "taste") {
            val fg = svc.foregroundPackage()
            if (Safety.blocked(fg)) return ToolResult(Safety.reason(Apps.labelFor(ctx, fg)), isError = true)
        }
        return when (name) {
            "apps_auflisten" -> ToolResult(Apps.list(ctx))
            "app_oeffnen" -> {
                val popup = !args.bool("ekran_i_plote") && Popup.wanted(ctx)
                val msg = Apps.open(ctx, args.str("name"), popup)
                if (msg.startsWith("Aplikacioni ") && msg.endsWith(" u hap.")) after(msg + popupNote(popup, Apps.lastOpened), 2000) else ToolResult(msg, isError = true)
            }
            "zurueck_zu_claude" -> {
                if (JarvisService.instance == null) ToolResult(ACC_OFF, isError = true)
                else { val msg = Return.finish(svc); ToolResult(msg, isError = msg.startsWith("Gabim")) }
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
                val popup = Popup.wanted(ctx)
                Popup.start(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(args.str("url"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), popup)
                after("Lidhja u hap." + popupNote(popup, null), 2000)
            }
            "kontakt_suchen" -> ToolResult(Contacts.describe(ctx, args.str("name")))
            "whatsapp_senden" -> {
                val r = whatsapp(args.str("an"), args.str("text"), args.bool("senden", true))
                // Gesendet: gleich zurück zu Claude, ohne dass Claude daran denken muss
                if (r.isError || !r.text.startsWith(WA_SENT)) r else ToolResult(r.text + "\n" + Return.finish(svc))
            }
            "kontaktbild_setzen" -> contactPhoto(args.str("kontakt"), args.str("ordner"), args.bool("nur_zeigen"))
            "anrufen" -> ToolResult(Contacts.call(ctx, args.str("wen")))
            "nachrichten_lesen" -> ToolResult(
                NotificationListener.asText(args.int("anzahl", 15).coerceIn(1, 60)) +
                    if (!NotificationListener.hasAccess(ctx)) "\n(Shënim: qasja te njoftimet nuk është lejuar – duhet lejuar në Jarvis.)" else ""
            )
            "verlauf_abfragen" -> verlauf(args)
            "offene_unterhaltungen" -> ToolResult(offene(args.int("tage", 3).coerceIn(1, 60)).text + "\n\n" + Store.get(ctx).todosText() +
                "\n\n" + RavGoal.sentence(Store.get(ctx).aplikimeMuaj().size, System.currentTimeMillis()))
            "kalender_lesen" -> ToolResult(DayInfo.eventsText(ctx, args.int("tage", 1), args.bool("ab_morgen")))
            "briefing_speichern" -> {
                val t = args.str("text").trim()
                if (t.length < 20) ToolResult("Gabim: teksti mungon ose është shumë i shkurtër.", isError = true)
                else {
                    val store = Store.get(ctx)
                    store.saveBriefing(t); Briefing.schedule(ctx)
                    args.strs("todos").take(5).forEach { store.addTodo(it) }
                    ToolResult("Briefing-u u ruajt (${t.length} shkronja). ${Briefing.nextText(ctx)}\n${store.todosText()}")
                }
            }
            "todos_lesen" -> ToolResult(Store.get(ctx).todosText())
            "todos_hinzufuegen" -> {
                val store = Store.get(ctx)
                val n = args.strs("todos").take(20).count { store.addTodo(it) }
                ToolResult("U shtuan $n detyra.\n${store.todosText()}")
            }
            "todo_erledigt" -> {
                val store = Store.get(ctx)
                val todo = store.openTodos().firstOrNull { it.id == args.long("id", -1) }
                if (todo == null) ToolResult("Gabim: nuk ka detyrë të hapur me këtë numër.\n${store.todosText()}", isError = true)
                else { store.setTodoDone(todo.id, true); ToolResult("U krye: ${todo.text}\n${store.todosText()}") }
            }
            "aplikim_shto" -> {
                val firma = args.str("firma").trim()
                if (firma.isEmpty() || firma == "null") ToolResult("Gabim: mungon firma.", isError = true)
                else {
                    val d = args.str("data").trim()
                    val time = Regex("^(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})$").find(d)?.destructured?.let { (dd, mm, yy) ->
                        java.util.Calendar.getInstance().apply { set(yy.toInt(), mm.toInt() - 1, dd.toInt(), 12, 0, 0) }.timeInMillis
                    } ?: System.currentTimeMillis()
                    val store = Store.get(ctx)
                    store.addAplikim(firma, time)
                    ActionLog.add("Aplikim: $firma")
                    ToolResult("U shënua: $firma.\n" + RavGoal.sentence(store.aplikimeMuaj().size, System.currentTimeMillis()))
                }
            }
            "aplikimet_lexo" -> ToolResult(aplikimeText(args.bool("muaji_kaluar")))
            "aplikim_fshij" -> {
                val ok = Store.get(ctx).removeAplikim(args.long("id", -1))
                if (!ok) ToolResult("Gabim: nuk ka aplikim me këtë numër.\n" + aplikimeText(false), isError = true)
                else ToolResult("U fshi.\n" + aplikimeText(false))
            }
            "dokumentet_lista" -> ToolResult(Docs.describe(ctx))
            "dokument_lexo" -> {
                val f = Docs.find(ctx, args.str("emri"))
                if (f == null) ToolResult("Gabim: dokumenti nuk u gjet.\n" + Docs.describe(ctx), isError = true)
                else try {
                    val from = args.int("nga_faqja", 1).coerceAtLeast(1)
                    val imgs = Docs.pages(f, from, args.int("faqe", 3).coerceIn(1, 5))
                    val total = if (Docs.isPdf(f)) Docs.pageCount(f) else 1
                    ToolResult("${f.name}: faqet $from–${from + imgs.size - 1} nga $total.", images = imgs)
                } catch (e: Exception) { ToolResult("Gabim: ${e.message}", isError = true) }
            }
            "dokument_dergo" -> {
                val names = args.strs("dokumentet")
                val files = names.mapNotNull { Docs.find(ctx, it) }.distinct()
                if (files.isEmpty()) ToolResult("Gabim: asnjë dokument nuk u gjet.\n" + Docs.describe(ctx), isError = true)
                else {
                    val pkg = when (args.str("app")) {
                        "gmail" -> "com.google.android.gm"
                        "outlook" -> "com.microsoft.office.outlook"
                        else -> null
                    }?.takeIf { ctx.packageManager.getLaunchIntentForPackage(it) != null }
                    ctx.startActivity(Docs.shareIntent(ctx, files, args.str("per"), args.str("tema"), args.str("teksti"), pkg))
                    after("E-maili u hap me shtojcat: ${files.joinToString(", ") { it.name }}" +
                        (if (files.size < names.size) " (disa emra nuk u gjetën)" else "") + ". Ende NUK është dërguar.", 2500)
                }
            }
            "dokumentet_ne_shkarkime" -> ToolResult(Docs.publishAll(ctx))
            "termin_shto" -> ToolResult(CalendarWrite.add(ctx, args.str("titulli"), args.str("data"), args.str("ora"),
                args.int("kohezgjatja_min", 60), args.str("vendi"), args.str("shenim"), args.int("kujtese_dite", 1).coerceIn(0, 14)))
            "termin_fshij" -> ToolResult(CalendarWrite.delete(ctx, args.long("id", -1)))
            "briefing_status" -> {
                val b = Store.get(ctx).briefing()
                ToolResult("Oraret: E hënë–e premte ${Prefs.briefWerktag(ctx).ifBlank { "fikur" }}, e shtunë ${Prefs.briefSamstag(ctx).ifBlank { "fikur" }}, " +
                    "e diel ${Prefs.briefSonntag(ctx).ifBlank { "fikur" }}.\n${Briefing.nextText(ctx)}\n" +
                    (if (b == null) "Ende nuk është ruajtur asnjë briefing." else "Ruajtur së fundi ${Store.t(b.first)}:\n${b.second}"))
            }
            "wecker_stellen" -> {
                ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, args.int("stunde"))
                    .putExtra(AlarmClock.EXTRA_MINUTES, args.int("minute"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Alarmi u vendos për %02d:%02d.".format(args.int("stunde"), args.int("minute")))
            }
            "timer_stellen" -> {
                ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, args.int("sekunden"))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, args.str("beschriftung", "Jarvis"))
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ToolResult("Kohëmatësi u vendos për ${args.int("sekunden")} sekonda.")
            }
            else -> ToolResult("Gabim: mjet i panjohur: $name", isError = true)
        }
    }

    private fun aplikimeText(lastMonth: Boolean): String {
        val now = System.currentTimeMillis()
        val ref = if (lastMonth) RavGoal.month(now).first - 1 else now
        val (from, to) = RavGoal.month(ref)
        val list = Store.get(ctx).aplikime(from, to)
        val fmt = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.GERMAN)
        val head = if (lastMonth) "Muaji i kaluar: ${list.size} nga ${RavGoal.TARGET} aplikime." else RavGoal.sentence(list.size, now)
        return head + if (list.isEmpty()) "" else "\n" + list.joinToString("\n") { "[${it.id}] ${fmt.format(java.util.Date(it.time))} · ${it.firma}" }
    }

    private fun verlauf(args: JMap): ToolResult {
        val h = args.int("stunden", 24).coerceIn(1, 2000)
        val bereich = args.str("bereich", "alle").ifBlank { "alle" }
        val app = args.str("app").takeIf { it.isNotBlank() && it != "null" }
        val store = Store.get(ctx)
        val list = store.since(System.currentTimeMillis() - h * 3_600_000L, bereich, app, args.int("max", 150).coerceIn(1, 500))
        val head = "Historiku i regjistruar i $h orëve të fundit (${if (bereich == "alle") "privat + punë" else bereich}" +
            (if (app != null) ", aplikacioni: $app" else "") + "), më të rejat së pari. Gjithsej të ruajtura: ${store.count()}." +
            (if (!NotificationListener.hasAccess(ctx)) "\nKUJDES: mungon qasja te njoftimet – nuk regjistrohet asgjë." else "")
        if (list.isEmpty()) return ToolResult("$head\nNuk ka asgjë.")
        return ToolResult(head + "\n" + list.joinToString("\n") {
            "${Store.t(it.time)} · ${it.bereich} · ${it.app}" + (if (it.conv.isNotBlank()) " · biseda «${it.conv}»" else "") +
                " · ${it.sender}: ${it.text.take(400)}"
        })
    }

    private fun offene(tage: Int): ToolResult {
        val o = Store.get(ctx).offen(System.currentTimeMillis() - tage * 86_400_000L)
        if (o.isEmpty()) return ToolResult("Nuk ka biseda pa përgjigje në $tage ditët e fundit (për aq sa u regjistrua).")
        val sb = StringBuilder("Biseda pa përgjigje në $tage ditët e fundit:\n")
        for (bereich in listOf(Watch.PRIVAT, Watch.BERUFLICH)) {
            val l = o.filter { it.bereich == bereich }
            if (l.isEmpty()) continue
            sb.append(bereich.uppercase()).append(":\n")
            l.forEach {
                sb.append("- ${it.app} · «${it.conv}» · ${it.anzahl} mesazh(e), i fundit ${Store.t(it.lastTime)}")
                    .append(if (it.gelesen) " (lexuar, pa përgjigje)" else " (pa lexuar)")
                    .append(": ${it.lastText.take(200)}\n")
            }
        }
        return ToolResult(sb.toString().trimEnd())
    }

    /** Nach einer Aktion: warten, bis der Bildschirm ruhig ist, und ihn mitschicken (ausser bei gesperrten Apps). */
    private fun after(msg: String, delayMs: Long = 900): ToolResult {
        if (JarvisService.instance == null) return ToolResult("$msg\n\n(Ndihma e qasjes e fikur – ekrani nuk mund të lexohet.)")
        if (delayMs > 0) svc.waitSettled(delayMs + 1500)
        val fg = svc.foregroundPackage()
        if (Safety.blocked(fg)) return ToolResult("$msg\n\n${Safety.reason(Apps.labelFor(ctx, fg))}")
        val failed = msg.startsWith("Gabim")
        return ToolResult("$msg\n\nEkrani aktual:\n${svc.readScreen()}", isError = failed)
    }

    /** Merkt sich, ob die App wirklich als kleines Fenster läuft, damit sie am Schluss geschlossen werden kann. */
    private fun popupNote(requested: Boolean, pkg: String?): String {
        if (!requested || JarvisService.instance == null) return ""
        svc.waitSettled(2500)
        val app = pkg?.takeIf { it.isNotBlank() } ?: svc.foregroundPackage()
        if (!svc.isPopup(app) || !svc.claudeVisible()) return " (Në ekran të plotë – në fund zurueck_zu_claude.)"
        Return.openedPopup(app)
        return " (Dritare e vogël mbi Claude – në fund zurueck_zu_claude.)"
    }

    private fun contactPhoto(who: String, folder: String, previewOnly: Boolean): ToolResult {
        if (who.isBlank()) return ToolResult("Gabim: mungon emri i kontaktit.", isError = true)
        if (!ContactPhoto.canReadImages(ctx) || !ContactPhoto.canWrite(ctx))
            return ToolResult("Gabim: Jarvis nuk ka ende leje për galerinë ose kontaktet. Në Jarvis prek përsëri «Lejo kontaktet dhe thirrjet» " +
                "dhe lejo «Fotot» dhe «Kontaktet».", isError = true)
        val (hit, err) = Contacts.resolve(ctx, who)
        if (hit == null || Contacts.looksLikeNumber(who)) return ToolResult(err ?: "Gabim: jep emrin e kontaktit, jo numrin.", isError = true)
        val img = ContactPhoto.newestImage(ctx, folder.takeIf { it.isNotBlank() && it != "null" })
            ?: return ToolResult("Gabim: nuk u gjet asnjë foto në galeri" + (if (folder.isNotBlank()) " (dosja «$folder»)." else "."), isError = true)
        val ageMin = (System.currentTimeMillis() / 1000 - img.addedSec) / 60
        val info = "Fotoja: ${img.name} (dosja ${img.folder}, ruajtur para $ageMin min.)"
        val thumb = try { ContactPhoto.preview(ctx, img.uri) } catch (_: Exception) { null }
        if (previewOnly) return ToolResult("Parapamje – nuk u ndryshua asgjë.\n$info", thumb)
        val (ok, e) = try { ContactPhoto.set(ctx, hit.name, img.uri) } catch (ex: Exception) { 0 to (ex.message ?: "Gabim") }
        return if (ok > 0) ToolResult("Fotoja e profilit të ${hit.name} u vendos.\n$info", thumb)
        else ToolResult(e ?: "Gabim: fotoja nuk mund të vendosej.", thumb, isError = true)
    }

    private fun whatsapp(to: String, text: String, send: Boolean): ToolResult {
        if (to.isBlank() || text.isBlank()) return ToolResult("Gabim: duhen marrësi dhe teksti.", isError = true)
        val (hit, err) = Contacts.resolve(ctx, to)
        if (hit == null) return ToolResult(err ?: "Gabim: kontakti nuk u gjet.", isError = true)
        val digits = Contacts.intlDigits(hit.number)
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            ctx.packageManager.getLaunchIntentForPackage(it) != null
        } ?: return ToolResult("Gabim: WhatsApp nuk është i instaluar.", isError = true)
        val uri = Uri.parse("https://wa.me/$digits?text=" + Uri.encode(text))
        val popup = Popup.wanted(ctx)
        Popup.start(ctx, Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), popup)
        svc.waitSettled(4000)
        if (popup && svc.isPopup(pkg)) Return.openedPopup(pkg)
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
            ToolResult("$WA_SENT ${hit.name} (${hit.number}): «$text»")
        } else {
            after("Gabim: u prek Dërgo, por teksti është ende në fushë – kontrollo.", 0)
        }
    }
}
