package ch.lirim.jarvisgruja

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Einrichtung und Kontrolle: Status, Tunnel, Connector-Link, Pause, Protokoll. */
class MainActivity : Activity() {

    private val orange = Color.parseColor("#FF6600")
    private val peach = Color.parseColor("#FAE2D3")
    private val dark = Color.parseColor("#1C1C1E")

    private lateinit var status: TextView
    private lateinit var connector: TextView
    private lateinit var tunnel: EditText
    private lateinit var pause: Switch
    private lateinit var log: TextView
    private lateinit var bWerk: EditText
    private lateinit var bSa: EditText
    private lateinit var bSo: EditText

    private lateinit var todoBox: LinearLayout
    private lateinit var ravText: TextView
    private lateinit var docsText: TextView
    private lateinit var tunnelCmd: TextView

    private fun cmd() = TunnelRules.setupCommand(Prefs.tunnelUrl(this), Prefs.PORT)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(40))
            setBackgroundColor(Color.WHITE)
        }
        val scroll = ScrollView(this).apply { addView(box); setBackgroundColor(Color.WHITE); fitsSystemWindows = true }
        setContentView(scroll)

        box.addView(TextView(this).apply {
            text = "Jarvis"
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(dark)
        })
        box.addView(TextView(this).apply {
            text = "Ti flet me Claude – Jarvis e kryen në telefon."
            textSize = 15f
            setTextColor(orange)
            setPadding(0, 0, 0, dp(14))
        })

        status = TextView(this).apply {
            textSize = 15f
            setTextColor(dark)
            setLineSpacing(0f, 1.25f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(peach)
        }
        box.addView(status)
        box.addView(button("Kontrollo tunelin tani", secondary = true) { checkTunnel(); toast("Po kontrolloj tunelin …") })

        section(box, "Detyrat e mia")
        todoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(todoBox)

        section(box, "Aplikimet për RAV (16 në muaj)")
        ravText = TextView(this).apply { textSize = 15f; setTextColor(dark); setPadding(0, dp(2), 0, dp(6)) }
        box.addView(ravText)
        val ravFirma = EditText(this).apply { hint = "Firma / pozita, p.sh. Coop – shitëse"; setSingleLine() }
        box.addView(ravFirma)
        box.addView(button("+ Shëno aplikimin e dërguar") {
            val f = ravFirma.text.toString().trim()
            if (f.isEmpty()) { toast("Shkruaj firmën ose pozitën."); return@button }
            Store.get(this).addAplikim(f); ActionLog.add("Aplikim: $f")
            ravFirma.setText(""); refresh(); toast("U shënua.")
        })
        box.addView(hint("Mund t'i thuash edhe Claude-it: «Sot dërgova një aplikim te Migros.» Claude e shënon vetë dhe të kujton në briefing sa mbeten."))

        section(box, "Dokumentet për aplikime")
        box.addView(hint("Ngarko një herë CV-në (Lebenslauf), dëftesat e punës (Arbeitszeugnisse), diplomat dhe certifikatat (PDF ose foto). Claude i lexon kur shkruan një letër motivimi dhe i bashkëngjit kur dërgon aplikimin. Ruhen vetëm në telefon."))
        docsText = TextView(this).apply { textSize = 14f; setTextColor(dark); setPadding(0, dp(2), 0, dp(6)) }
        box.addView(docsText)
        box.addView(button("Ngarko dokumente") {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            @Suppress("DEPRECATION") startActivityForResult(i, 77)
        })
        box.addView(button("Fshi një dokument", secondary = true) {
            val l = Docs.list(this)
            if (l.isEmpty()) { toast("Nuk ka dokumente."); return@button }
            AlertDialog.Builder(this).setTitle("Cilin dokument ta fshij?")
                .setItems(l.map { it.name }.toTypedArray()) { _, i ->
                    AlertDialog.Builder(this).setMessage("Ta fshij «${l[i].name}»?")
                        .setPositiveButton("Fshi") { _, _ -> l[i].delete(); ActionLog.add("U fshi: ${l[i].name}"); refresh() }
                        .setNegativeButton("Anulo", null).show()
                }.setNegativeButton("Anulo", null).show()
        })

        section(box, "1  Lejo qasjen")
        box.addView(button("Ndiz ndihmën e qasjes (Bedienungshilfe)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Aplikacionet e instaluara → Jarvis → ndize. Gri? Shih shënimin më poshtë.")
        })
        box.addView(button("Lejo kontaktet dhe thirrjet") {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_MEDIA_IMAGES), 1)
        })
        box.addView(button("Lejo leximin e njoftimeve") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        box.addView(hint("Çelësi është gri («cilësim i kufizuar»)? Cilësimet → Aplikacionet → Jarvis → ⋮ lart djathtas → «Lejo cilësimet e kufizuara». Pastaj provo përsëri."))

        section(box, "2  Nis tunelin (Termux)")
        box.addView(hint("Që Claude të arrijë telefonin, tuneli ngrok duhet të punojë në Termux. VETËM NJË HERË: 1) prek «Lejo rinisjen automatike», 2) kopjo komandën, 3) në Termux prek CTRL dhe pastaj c, ngjite komandën dhe shtyp Enter. Kur shfaqet «Jarvis: tuneli po punon», është gati. Pastaj Jarvis e rinis tunelin vetë:"))
        tunnelCmd = TextView(this).apply {
            text = cmd()
            typeface = Typeface.MONOSPACE
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(dark)
            setTextIsSelectable(true)
        }
        box.addView(tunnelCmd)
        box.addView(button("Lejo rinisjen automatike") {
            if (TunnelStarter.allowed(this)) toast("Është lejuar tashmë ✅")
            else requestPermissions(arrayOf(TunnelStarter.PERMISSION), 3)
        })
        box.addView(button("Kopjo komandën dhe hap Termux") {
            copy("Komanda", cmd())
            val i = packageManager.getLaunchIntentForPackage("com.termux")
            if (i != null) startActivity(i) else toast("U kopjua. Termux nuk është ende i instaluar.")
        })
        box.addView(button("Rinis tunelin tani", secondary = true) {
            if (!TunnelStarter.allowed(this)) { toast("Prek fillimisht «Lejo rinisjen automatike»."); return@button }
            toast("Po e rinis tunelin … rreth 20 sekonda.")
            Thread {
                TunnelStarter.restart(this, force = true)
                Thread.sleep(18_000)
                checkTunnel()
            }.start()
        })
        box.addView(hint("Termux duhet të mbetet i hapur në sfond: mos e fshi, mos prek «Exit», bateria e Termux «Pa kufizim». Adresa jote fikse e ngrok (zakonisht nuk ndryshon):"))
        tunnel = EditText(this).apply {
            hint = "https://….ngrok-free.dev"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(Prefs.tunnelUrl(this@MainActivity))
        }
        box.addView(tunnel)
        box.addView(button("Ruaj adresën") {
            val v = tunnel.text.toString().trim()
            if (v.isNotEmpty() && !v.startsWith("https://")) {
                toast("Adresa duhet të fillojë me https://")
            } else {
                Prefs.setTunnelUrl(this, v)
                TunnelCheck.reset(this)
                refresh(); checkTunnel()
                toast("U ruajt.")
            }
        })

        section(box, "3  Lidhu me Claude")
        box.addView(hint("Në claude.ai: Cilësimet → Konektorët → «Shto konektor të personalizuar». Emri: Jarvis. URL: lidhja më poshtë. Autentifikimi: «Pa hyrje» (Keine Anmeldung)."))
        connector = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(dark)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(peach)
            setTextIsSelectable(true)
        }
        box.addView(connector)
        box.addView(button("Kopjo lidhjen për Claude") {
            val url = Prefs.connectorUrl(this)
            if (url.isEmpty()) toast("Ruaj fillimisht adresën e ngrok.") else { copy("Jarvis", url); toast("Lidhja u kopjua.") }
        })
        box.addView(hint("Lidhja përmban një çelës sekret. Mos ia jep askujt."))

        section(box, "4  Zgjuesi me briefing")
        box.addView(hint("Jarvis të zgjon me një tingull të shkurtër. Briefing-un e dëgjon pastaj në aplikacionin Claude («Dëgjoje në Claude»). Ora si HH:MM, bosh = fikur."))
        bWerk = timeField("E hënë–e premte", Prefs.briefWerktag(this)); box.addView(row("Hë–Pr", bWerk))
        bSa = timeField("E shtunë", Prefs.briefSamstag(this)); box.addView(row("E shtunë", bSa))
        bSo = timeField("E diel", Prefs.briefSonntag(this)); box.addView(row("E diel", bSo))
        box.addView(button("Ruaj oraret") {
            val ok = listOf(bWerk, bSa, bSo).all { it.text.isBlank() || Regex("^\\d{1,2}[:.]\\d{2}$").matches(it.text.trim()) }
            if (!ok) toast("Shkruaj si HH:MM, p.sh. 07:30 – ose lëre bosh.")
            else {
                Prefs.setBriefTimes(this, bWerk.text.toString(), bSa.text.toString(), bSo.text.toString())
                Briefing.schedule(this); refresh(); toast(Briefing.nextText(this))
            }
        })
        box.addView(hint("Gjithmonë e njëjta bisedë në Claude: hap bisedën në claude.ai në shfletues dhe kopjo adresën nga shiriti i adresës (https://claude.ai/chat/…). Mos përdor «Ndaj». Bosh = hap aplikacionin Claude normalisht."))
        val chat = EditText(this).apply { hint = "https://claude.ai/chat/…"; setText(Prefs.claudeChat(this@MainActivity)); setSingleLine() }
        box.addView(chat)
        box.addView(button("Ruaj bisedën") {
            val v = chat.text.toString().trim()
            if (v.isNotEmpty() && !TunnelRules.validChatLink(v)) toast("Lidhja duhet të fillojë me https://claude.ai/chat/")
            else { Prefs.setClaudeChat(this, v); toast(if (v.isEmpty()) "Pa bisedë fikse." else "U ruajt. Provoje me «Provo briefing-un tani».") }
        })
        box.addView(button("Lejo kalendarin dhe njoftimet") {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.POST_NOTIFICATIONS), 2)
        })
        if (android.os.Build.VERSION.SDK_INT >= 34) box.addView(button("Lejo zgjuesin në ekranin e kyçur") {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:$packageName")))
        })
        box.addView(button("Bateria: mos e kufizo Jarvis") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
        })
        box.addView(button("Provo briefing-un tani", secondary = true) {
            startActivity(Intent(this, BriefingActivity::class.java))
        })
        box.addView(hint("Regjistrohen vetëm: WhatsApp, SMS, Gmail, Outlook, Teams, aplikacioni i shkollës, myHelsana, mySWICA, My Swisscom, MySalt, Post, kujtuesit, kalendari. Vetëm tekst, asgjë nuk fshihet."))

        section(box, "TWINT dhe pagesat")
        box.addView(hint("TWINT dhe aplikacionet e bankës nuk punojnë sa kohë ndihma e qasjes e Jarvis është e ndezur. Tërhiq menunë e shpejtë plotësisht poshtë → laps (Ndrysho) → shto çelësin «Jarvis». " +
            "Para TWINT prek = fiket, pastaj prek = hapen cilësimet dhe e ndez përsëri. Regjistrimi dhe briefing vazhdojnë; pas 15 min. Jarvis të kujton."))

        section(box, "Kontrolli")
        pause = Switch(this).apply {
            text = "Vendos Jarvis në pauzë (Claude nuk mund të bëjë asgjë)"
            textSize = 15f
            isChecked = Prefs.paused(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setPaused(this@MainActivity, on); ActionLog.add(if (on) "Në pauzë" else "Vazhdon"); refresh() }
        }
        box.addView(pause)
        box.addView(Switch(this).apply {
            text = "Hapi aplikacionet si dritare e vogël mbi Claude"
            textSize = 15f
            isChecked = Prefs.popup(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setPopup(this@MainActivity, on) }
        })
        box.addView(button("Krijo çelës të ri sekret", secondary = true) {
            AlertDialog.Builder(this)
                .setTitle("Të krijohet çelës i ri?")
                .setMessage("Lidhja e vjetër nuk do të punojë më. Duhet ta vendosësh lidhjen e re në Claude.")
                .setPositiveButton("Krijo") { _, _ -> Prefs.newToken(this); ActionLog.add("U krijua çelës i ri"); refresh() }
                .setNegativeButton("Abbrechen", null)
                .show()
        })
        box.addView(hint("Të bllokuara për Claude: aplikacionet e bankës dhe pagesave (TWINT, PostFinance, UBS, Raiffeisen, Revolut, Wallet …), fjalëkalimet, cilësimet e Android dhe vetë Jarvis. Për të ndalur gjithçka: fik ndihmën e qasjes."))

        section(box, "Protokolli")
        log = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(dark)
            setTextIsSelectable(true)
        }
        box.addView(log)
    }

    override fun onResume() {
        super.onResume()
        ActionLog.listener = { refresh() }
        McpHub.ensure(this); Briefing.schedule(this)
        refresh()
        checkTunnel()
    }

    private fun checkTunnel() {
        Thread {
            try { TunnelCheck.run(this) } catch (e: Exception) { ActionLog.add("Kontrolli i tunelit: ${e.message}") }
            runOnUiThread { if (!isDestroyed) refresh() }
        }.start()
    }

    /** Offene To-dos und die heute erledigten (durchgestrichen, lassen sich zurückholen). */
    private fun showTodos() {
        val store = Store.get(this)
        val list = store.openTodos() + store.doneSince(DayInfo.startOfDay(System.currentTimeMillis()))
        todoBox.removeAllViews()
        if (list.isEmpty()) todoBox.addView(hint("Asgjë e hapur. Claude i shton këtu detyrat më të rëndësishme nga briefing-u."))
        list.forEach { t ->
            todoBox.addView(android.widget.CheckBox(this).apply {
                text = t.text
                textSize = 16f
                setTextColor(if (t.done > 0) Color.parseColor("#777777") else dark)
                if (t.done > 0) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                isChecked = t.done > 0
                setOnCheckedChangeListener { _, on -> store.setTodoDone(t.id, on); todoBox.post { showTodos() } }
            })
        }
    }

    override fun onPause() {
        ActionLog.listener = null
        super.onPause()
    }

    private fun refresh() {
        val svc = JarvisService.instance
        val server = McpHub.running
        fun mark(ok: Boolean) = if (ok) "✅" else "⚪"
        val lines = listOf(
            "${mark(svc != null)} Ndihma e qasjes ${if (svc != null) "e ndezur" else "e fikur – ndize te hapi 1"}",
            "${mark(server)} Serveri ${if (server) "punon (porta ${Prefs.PORT})" else "nuk punon"}",
            TunnelCheck.statusLine(this),
            "${mark(TunnelStarter.allowed(this))} Rinisja automatike e tunelit${if (TunnelStarter.allowed(this)) "" else " – lejo te hapi 2"}",
            "${mark(Contacts.canRead(this))} Kontaktet",
            "${mark(ContactPhoto.canWrite(this) && ContactPhoto.canReadImages(this))} Fotot e kontakteve (foto + kontakte)",
            "${mark(NotificationListener.hasAccess(this))} Njoftimet (të regjistruara: ${try { Store.get(this).count() } catch (_: Exception) { 0 }})",
            "${mark(DayInfo.canReadCalendar(this) && CalendarWrite.canWrite(this))} Kalendari (lexim + shkrim)",
            "⏰ ${Briefing.nextText(this)}",
            when {
                Prefs.paused(this) -> "⏸ NË PAUZË – Claude nuk mund të bëjë asgjë"
                server && TunnelCheck.state(this) == TunnelRules.State.OK -> "▶ Gati për urdhrat nga Claude"
                else -> "⚠ Ende jo gati – Claude nuk e arrin telefonin"
            },
            "Versioni ${Apps.versionName(this)}",
        )
        status.text = lines.joinToString("\n")
        tunnelCmd.text = cmd()
        showTodos()
        val url = Prefs.connectorUrl(this)
        connector.text = if (url.isEmpty()) "(shfaqet pasi të ruash adresën e ngrok)" else url
        ravText.text = try {
            val l = Store.get(this).aplikimeMuaj()
            RavGoal.sentence(l.size, System.currentTimeMillis()) +
                (if (l.isEmpty()) "" else "\n" + l.take(5).joinToString("\n") { "• " + it.firma })
        } catch (_: Exception) { "" }
        docsText.text = Docs.list(this).let { l -> if (l.isEmpty()) "Ende nuk ka dokumente." else l.joinToString("\n") { "📄 " + it.name } }
        log.text = ActionLog.text()
    }

    // ------------------------------------------------------------------ Bausteine

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(10).toFloat() }

    private fun section(box: LinearLayout, title: String) {
        box.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(dark)
            setPadding(0, dp(22), 0, dp(6))
        })
    }

    private var voiceTts: android.speech.tts.TextToSpeech? = null

    /** Schritt 1: Sprachausgabe wählen (Google, Marmalade, Sherpa …). Schritt 2: Stimme mit Hörprobe. */
    private fun pickVoice() {
        voiceTts?.shutdown()
        var probe: android.speech.tts.TextToSpeech? = null
        probe = android.speech.tts.TextToSpeech(this) {
            val engines = probe?.engines.orEmpty()
            probe?.shutdown()
            runOnUiThread {
                if (engines.isEmpty()) { toast("Keine Sprachausgabe gefunden."); return@runOnUiThread }
                val current = engines.indexOfFirst { it.name == Prefs.engine(this) }
                AlertDialog.Builder(this)
                    .setTitle("Sprachausgabe wählen")
                    .setSingleChoiceItems(engines.map { it.label + if (it.name == Voice.GOOGLE) " (Google)" else "" }.toTypedArray(), current) { d, i ->
                        d.dismiss(); pickVoiceOf(engines[i].name, engines[i].label)
                    }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
        }
    }

    private fun pickVoiceOf(engine: String, label: String) {
        var t: android.speech.tts.TextToSpeech? = null
        val sample = "Guten Morgen Lirim, hast du gut geschlafen? Heute wird es sonnig, und um neun hast du einen Termin."
        t = Voice.create(this, { status ->
            val e = t ?: return@create
            if (status != android.speech.tts.TextToSpeech.SUCCESS) { runOnUiThread { toast("$label startet nicht.") }; return@create }
            if (e.setLanguage(java.util.Locale.GERMANY) < android.speech.tts.TextToSpeech.LANG_AVAILABLE) e.language = java.util.Locale.GERMAN
            val list = Voice.germanVoices(e)
            runOnUiThread {
                val names = if (list.isEmpty()) arrayOf("Standardstimme von $label") else list.map { Voice.label(it) }.toTypedArray()
                var chosen = list.indexOfFirst { it.name == Prefs.voice(this) }.coerceAtLeast(0)
                AlertDialog.Builder(this)
                    .setTitle("Stimme ($label) – antippen = Hörprobe")
                    .setSingleChoiceItems(names, chosen) { _, i ->
                        chosen = i
                        if (list.isNotEmpty()) e.voice = list[i]
                        e.speak(sample, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "probe")
                    }
                    .setPositiveButton("Übernehmen") { _, _ ->
                        Prefs.setEngine(this, engine)
                        Prefs.setVoice(this, if (list.isEmpty()) "" else list[chosen].name)
                        toast("Gespeichert: $label"); e.shutdown()
                    }
                    .setNegativeButton("Abbrechen") { _, _ -> e.shutdown() }
                    .show()
            }
        }, engine)
        voiceTts = t
    }

    private fun timeField(h: String, v: String) = EditText(this).apply {
        hint = h; setText(v); setSingleLine(); inputType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun row(label: String, field: EditText) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(TextView(this@MainActivity).apply {
            text = label; textSize = 15f; setTextColor(dark)
            layoutParams = LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        addView(field)
    }

    private fun hint(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(Color.parseColor("#555555"))
        setPadding(0, dp(4), 0, dp(6))
    }

    private fun button(label: String, secondary: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(if (secondary) orange else Color.WHITE)
        background = if (secondary) GradientDrawable().apply {
            setColor(Color.WHITE); setStroke(dp(2), orange); cornerRadius = dp(10).toFloat()
        } else rounded(orange)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) }
        setOnClickListener(View.OnClickListener { onClick() })
    }

    private fun copy(label: String, text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 77 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<android.net.Uri>()
        data.clipData?.let { c -> for (i in 0 until c.itemCount) uris.add(c.getItemAt(i).uri) } ?: data.data?.let { uris.add(it) }
        var ok = 0
        for (u in uris) {
            try { val n = Docs.import(this, u); ActionLog.add("Dokument: $n"); ok++
                try { Docs.find(this, n)?.let { Docs.publish(this, it) } } catch (_: Exception) {} }
            catch (e: Exception) { toast(e.message ?: "Gabim") }
        }
        if (ok > 0) toast("U ngarkuan $ok dokument(e).")
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }
}
