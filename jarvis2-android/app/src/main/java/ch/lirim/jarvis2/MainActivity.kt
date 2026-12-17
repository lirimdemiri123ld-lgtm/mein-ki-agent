package ch.lirim.jarvis2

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
    private lateinit var tunnelCmd: TextView

    private fun cmd() = TunnelRules.command(Prefs.tunnelUrl(this), Prefs.PORT)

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
            text = "Jarvis 2.0"
            textSize = 30f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(dark)
        })
        box.addView(TextView(this).apply {
            text = "Du sprichst mit Claude – Jarvis 2.0 führt auf dem Handy aus."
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
        box.addView(button("Tunnel jetzt prüfen", secondary = true) { checkTunnel(); toast("Prüfe Tunnel …") })

        section(box, "Meine To-dos")
        todoBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(todoBox)

        section(box, "1  Zugriff erlauben")
        box.addView(button("Bedienungshilfe einschalten") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Installierte Apps → Jarvis 2.0 → einschalten. Grau? Siehe Hinweis unten.")
        })
        box.addView(button("Kontakte & Anrufe erlauben") {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_MEDIA_IMAGES), 1)
        })
        box.addView(button("Benachrichtigungen lesen erlauben") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        box.addView(button("Dateien erlauben (PDFs teilen und lesen)") {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
            toast("«Zugriff auf alle Dateien» für Jarvis 2.0 einschalten, dann zurück.")
        })
        box.addView(hint("Ist der Schalter grau («Eingeschränkte Einstellung»)? Einstellungen → Apps → Jarvis 2.0 → ⋮ oben rechts → «Eingeschränkte Einstellungen zulassen». Dann nochmals versuchen."))

        section(box, "2  Tunnel starten (Termux)")
        box.addView(hint("Damit Claude dein Handy erreicht, muss in Termux der ngrok-Tunnel laufen. Steht oben «Tunnel ist AUS», kopiere diesen Befehl, füge ihn in Termux bei ~ $ ein und drücke Enter. Erscheint «started tunnel», läuft er:"))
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
        box.addView(button("Befehl kopieren und Termux öffnen") {
            copy("Tunnel-Befehl", cmd())
            val i = packageManager.getLaunchIntentForPackage("com.termux")
            if (i != null) startActivity(i) else toast("Befehl kopiert. Termux ist noch nicht installiert.")
        })
        box.addView(hint("Termux muss im Hintergrund offen bleiben: nicht wegwischen, nicht «Exit» antippen, Akku für Termux auf «Nicht eingeschränkt». Deine feste ngrok-Adresse (ändert sich normalerweise nicht):"))
        tunnel = EditText(this).apply {
            hint = "https://….ngrok-free.dev"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(Prefs.tunnelUrl(this@MainActivity))
        }
        box.addView(tunnel)
        box.addView(button("Tunnel-Adresse speichern") {
            val v = tunnel.text.toString().trim()
            if (v.isNotEmpty() && !v.startsWith("https://")) {
                toast("Die Adresse muss mit https:// beginnen.")
            } else {
                Prefs.setTunnelUrl(this, v)
                TunnelCheck.reset(this)
                refresh(); checkTunnel()
                toast("Gespeichert.")
            }
        })

        section(box, "3  Mit Claude verbinden")
        box.addView(hint("Auf claude.ai (am besten am PC): Einstellungen → Connectors → «Eigenen Connector hinzufügen». Name: Jarvis 2.0, URL: der Link unten. Danach ist er auch in der Claude-App auf dem Handy verfügbar."))
        connector = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextColor(dark)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(peach)
            setTextIsSelectable(true)
        }
        box.addView(connector)
        box.addView(button("Connector-Link kopieren") {
            val url = Prefs.connectorUrl(this)
            if (url.isEmpty()) toast("Zuerst die Tunnel-Adresse speichern.") else { copy("Jarvis 2.0 Connector", url); toast("Link kopiert.") }
        })
        box.addView(hint("Der Link enthält einen geheimen Schlüssel. Teile ihn mit niemandem."))

        section(box, "4  Briefing-Wecker")
        box.addView(hint("Jarvis weckt dich mit einem kurzen Weckton. Dein Briefing hörst du danach in der Claude-App («In Claude anhören»). Zeit als HH:MM, leer = aus."))
        bWerk = timeField("Mo–Fr", Prefs.briefWerktag(this)); box.addView(row("Mo–Fr", bWerk))
        bSa = timeField("Samstag", Prefs.briefSamstag(this)); box.addView(row("Samstag", bSa))
        bSo = timeField("Sonntag", Prefs.briefSonntag(this)); box.addView(row("Sonntag", bSo))
        box.addView(button("Zeiten speichern") {
            val ok = listOf(bWerk, bSa, bSo).all { it.text.isBlank() || Regex("^\\d{1,2}[:.]\\d{2}$").matches(it.text.trim()) }
            if (!ok) toast("Bitte als HH:MM eingeben, z. B. 07:30 – oder leer lassen.")
            else {
                Prefs.setBriefTimes(this, bWerk.text.toString(), bSa.text.toString(), bSo.text.toString())
                Briefing.schedule(this); refresh(); toast(Briefing.nextText(this))
            }
        })
        box.addView(hint("Immer derselbe Claude-Chat: Öffne den gewünschten Chat auf claude.ai im Browser und kopiere die Adresse aus der Adresszeile (https://claude.ai/chat/…). Nicht «Teilen» benutzen. Leer = Claude-App normal öffnen."))
        val chat = EditText(this).apply { hint = "https://claude.ai/chat/…"; setText(Prefs.claudeChat(this@MainActivity)); setSingleLine() }
        box.addView(chat)
        box.addView(button("Chat speichern") {
            val v = chat.text.toString().trim()
            if (v.isNotEmpty() && !TunnelRules.validChatLink(v)) toast("Der Link muss mit https://claude.ai/chat/ beginnen.")
            else { Prefs.setClaudeChat(this, v); toast(if (v.isEmpty()) "Kein fester Chat." else "Gespeichert. Mit «Briefing jetzt testen» ausprobieren.") }
        })
        box.addView(button("Kalender & Mitteilungen erlauben") {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR, Manifest.permission.POST_NOTIFICATIONS), 2)
        })
        if (android.os.Build.VERSION.SDK_INT >= 34) box.addView(button("Wecker auf Sperrbildschirm erlauben") {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, android.net.Uri.parse("package:$packageName")))
        })
        box.addView(button("Akku: Jarvis nicht einschränken") {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:$packageName")))
        })
        section(box, "5  ElevenLabs-Stimme")
        box.addView(hint("API-Schlüssel (elevenlabs.io → Entwickler → API-Schlüssel; Rechte: «Text zu Sprache: Zugriff» und «Stimmen: Gelesen») und den Namen der Stimme aus «Meine Stimmen», z. B. Felix. Ist das Guthaben aufgebraucht, gilt die Einstellung unter «Handy-Stimme». Leer lassen = nur Weckton."))
        val elKey = EditText(this).apply { hint = "ElevenLabs API-Schlüssel"; setText(Prefs.elKey(this@MainActivity)); setSingleLine() }
        val elVoice = EditText(this).apply { hint = "Stimmen-ID oder Name, z. B. Felix"; setText(Prefs.elVoice(this@MainActivity)); setSingleLine() }
        box.addView(elKey); box.addView(elVoice)
        box.addView(button("Speichern und Probe anhören") {
            Prefs.setEleven(this, elKey.text.toString(), elVoice.text.toString())
            if (!ElevenVoice.configured(this)) { toast("Schlüssel und Stimmen-ID nötig."); return@button }
            toast("Hole Probe von ElevenLabs …")
            Thread {
                try {
                    val f = ElevenVoice.synth(this, "Guten Morgen Lirim, hast du gut geschlafen? Heute wird es sonnig.", file = "probe_el.mp3")
                    runOnUiThread { try { AzureVoice.play(f) {} } catch (e: Exception) { toast("Abspielen fehlgeschlagen: ${e.message}") } }
                } catch (e: Exception) { runOnUiThread { toast(e.message ?: "Fehler") } }
            }.start()
        })

        section(box, "6  Profi-Stimme (Microsoft Azure)")
        box.addView(hint("Natürliche Cloud-Stimme. Schlüssel 1 und Region aus dem Azure-Portal (Speech-Dienste → Schlüssel und Endpunkt) einfügen. Ohne Internet nimmt Jarvis automatisch die Handy-Stimme."))
        val azKey = EditText(this).apply { hint = "Schlüssel 1"; setText(Prefs.azureKey(this@MainActivity)); setSingleLine() }
        val azRegion = EditText(this).apply { hint = "Region, z. B. switzerlandnorth"; setText(Prefs.azureRegion(this@MainActivity)); setSingleLine() }
        box.addView(azKey); box.addView(azRegion)
        var azVoice = Prefs.azureVoice(this)
        val azVoiceBtn = button("Stimme: " + (AzureVoice.VOICES.firstOrNull { it.first == azVoice }?.second ?: azVoice)) {}
        azVoiceBtn.setOnClickListener {
            val idx = AzureVoice.VOICES.indexOfFirst { it.first == azVoice }
            AlertDialog.Builder(this).setTitle("Azure-Stimme")
                .setSingleChoiceItems(AzureVoice.VOICES.map { it.second }.toTypedArray(), idx) { d, i ->
                    azVoice = AzureVoice.VOICES[i].first; azVoiceBtn.text = "Stimme: " + AzureVoice.VOICES[i].second; d.dismiss()
                }.show()
        }
        box.addView(azVoiceBtn)
        box.addView(button("Speichern und Probe anhören") {
            Prefs.setAzure(this, azKey.text.toString(), azRegion.text.toString(), azVoice)
            if (!AzureVoice.configured(this)) { toast("Schlüssel fehlt."); return@button }
            toast("Hole Probe von Azure …")
            Thread {
                try {
                    val f = AzureVoice.synth(this, "Guten Morgen Lirim, hast du gut geschlafen? Heute wird es sonnig, und um neun Uhr hast du einen Termin in Regensdorf.")
                    runOnUiThread { try { AzureVoice.play(f) {} } catch (e: Exception) { toast("Abspielen fehlgeschlagen: ${e.message}") } }
                } catch (e: Exception) { runOnUiThread { toast(e.message ?: "Fehler") } }
            }.start()
        })

        section(box, "Handy-Stimme (Ersatz)")
        box.addView(android.widget.CheckBox(this).apply {
            text = "Handy-Stimme soll vorlesen (sonst: Weckton, Briefing in der Claude-App anhören)"
            isChecked = Prefs.deviceVoice(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setDeviceVoice(this@MainActivity, v) }
        })
        box.addView(button("Stimme wählen (mit Hörprobe)") { pickVoice() })
        box.addView(hint("Klingt die Stimme roboterhaft? Installiere «Sprachausgabe von Google» (Play Store) oder Marmalade TTS / SherpaTTS (F-Droid). Danach hier Sprachausgabe und Stimme wählen."))
        box.addView(button("Briefing jetzt testen", secondary = true) {
            startActivity(Intent(this, BriefingActivity::class.java))
        })
        box.addView(hint("Mitgeschrieben werden nur: WhatsApp, SMS, Gmail, Outlook, Teams, Schul-App, myHelsana, mySWICA, My Swisscom, MySalt, Post, My Citroën, Reminder, Kalender. Nur Text, nichts wird gelöscht."))

        section(box, "Freihändig (Auto)")
        box.addView(hint("Sprichst du im Sprachmodus mit Claude, öffnet Jarvis Apps als kleines Pop-up über Claude, damit das Gespräch weiterläuft. " +
            "Bricht der Sprachmodus trotzdem ab, sagt Jarvis kurz, was erledigt ist, und startet das Mikrofon in Claude neu. " +
            "Für möglichst viele Apps: Einstellungen → Erweiterte Funktionen → Labs → «Multi Window für alle Apps» einschalten."))
        box.addView(android.widget.CheckBox(this).apply {
            text = "Apps als Pop-up über Claude öffnen"
            isChecked = Prefs.popup(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setPopup(this@MainActivity, v) }
        })
        box.addView(android.widget.CheckBox(this).apply {
            text = "Nach dem Auftrag: Ergebnis ansagen und Mikrofon neu starten, falls der Sprachmodus abbricht"
            isChecked = Prefs.handsfree(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setHandsfree(this@MainActivity, v) }
        })
        box.addView(button("Ansage testen", secondary = true) {
            Thread { Speaker.say(applicationContext, "Hallo Lirim, so klingt die Ansage von Jarvis.") }.start()
        })

        section(box, "TWINT & Bezahlen")
        box.addView(hint("TWINT und Banking-Apps laufen nicht, solange die Jarvis-Bedienungshilfe an ist. Wisch das Schnellmenü ganz herunter → Stift (Bearbeiten) → Schalter «Jarvis» hinzufügen. " +
            "Vor TWINT antippen = aus, danach antippen = Einstellungen öffnen und wieder einschalten. Mitschreiben und Briefing laufen auch dann weiter; nach 15 Min. erinnert Jarvis dich."))

        section(box, "Passwort-Tresor")
        box.addView(hint("Registriert Claude dich irgendwo, erzeugt Jarvis das Passwort, speichert es verschlüsselt hier im Handy und tippt es selbst ein. " +
            "Claude sieht es nie. Anschauen, kopieren, ändern oder löschen kannst nur du – mit Fingerabdruck oder Handy-PIN."))
        box.addView(button("Passwörter anzeigen") { unlockVault() })

        section(box, "Kontrolle")
        pause = Switch(this).apply {
            text = "Jarvis 2.0 pausieren (Claude kann nichts tun)"
            textSize = 15f
            isChecked = Prefs.paused(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setPaused(this@MainActivity, on); ActionLog.add(if (on) "Pausiert" else "Fortgesetzt"); refresh() }
        }
        box.addView(pause)
        box.addView(button("Neuen geheimen Schlüssel erzeugen", secondary = true) {
            AlertDialog.Builder(this)
                .setTitle("Neuen Schlüssel erzeugen?")
                .setMessage("Der alte Connector-Link funktioniert danach nicht mehr. Du musst den neuen Link in Claude eintragen.")
                .setPositiveButton("Erzeugen") { _, _ -> Prefs.newToken(this); ActionLog.add("Neuer Schlüssel erzeugt"); refresh() }
                .setNegativeButton("Abbrechen", null)
                .show()
        })
        box.addView(hint("Gesperrt für Claude: Banking- und Bezahl-Apps (TWINT, PostFinance, UBS, Raiffeisen, BLKB, Revolut, Wallets …), Passwort-Apps, Android-Einstellungen und Jarvis 2.0 selbst. Sofort alles stoppen: Bedienungshilfe ausschalten."))

        section(box, "Protokoll")
        log = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(dark)
            setTextIsSelectable(true)
        }
        box.addView(log)
    }

    /** Tresor nur nach Fingerabdruck/PIN öffnen. */
    private fun unlockVault() {
        try {
            val prompt = android.hardware.biometrics.BiometricPrompt.Builder(this)
                .setTitle("Passwort-Tresor öffnen")
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(android.os.CancellationSignal(), mainExecutor,
                object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) { showVault() }
                    override fun onAuthenticationError(code: Int, msg: CharSequence?) { toast(msg?.toString() ?: "Abgebrochen") }
                })
        } catch (e: Exception) {
            toast("Entsperren nicht möglich: ${e.message}")
        }
    }

    private fun showVault() {
        val list = Vault.list(this)
        if (list.isEmpty()) { toast("Noch keine Passwörter gespeichert."); return }
        val labels = list.map { it.site + if (it.user.isNotBlank()) "  ·  ${it.user}" else "" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Gespeicherte Zugänge")
            .setItems(labels) { _, i -> showEntry(list[i]) }
            .setNegativeButton("Schliessen", null).show()
    }

    private fun showEntry(e: Vault.Entry) {
        val pw = Vault.password(this, e.site) ?: "(nicht lesbar)"
        val field = EditText(this).apply {
            setText(pw); textSize = 16f; typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@MainActivity).apply { text = "Benutzer: ${e.user.ifBlank { "–" }}\nÄndern: neues Passwort eintippen und «Speichern»." })
            addView(field)
        }
        AlertDialog.Builder(this).setTitle(e.site).setView(wrap)
            .setPositiveButton("Speichern") { _, _ ->
                val v = field.text.toString()
                if (v.isNotBlank() && v != pw) { Vault.save(this, e.site, e.user, v); ActionLog.add("Passwort geändert für ${e.site}"); toast("Gespeichert.") }
            }
            .setNeutralButton("Kopieren") { _, _ ->
                copy("Passwort", field.text.toString())
                // Zwischenablage nach 60 Sekunden wieder leeren
                android.os.Handler(mainLooper).postDelayed({
                    try { getSystemService(ClipboardManager::class.java).clearPrimaryClip() } catch (_: Exception) {}
                }, 60_000)
            }
            .setNegativeButton("Löschen") { _, _ ->
                AlertDialog.Builder(this).setTitle("${e.site} löschen?").setMessage("Das Passwort ist danach weg.")
                    .setPositiveButton("Löschen") { _, _ -> Vault.delete(this, e.site); ActionLog.add("Passwort gelöscht für ${e.site}") }
                    .setNegativeButton("Abbrechen", null).show()
            }.show()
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
            try { TunnelCheck.run(this) } catch (e: Exception) { ActionLog.add("Tunnel-Prüfung: ${e.message}") }
            runOnUiThread { if (!isDestroyed) refresh() }
        }.start()
    }

    /** Offene To-dos und die heute erledigten (durchgestrichen, lassen sich zurückholen). */
    private fun showTodos() {
        val store = Store.get(this)
        val list = store.openTodos() + store.doneSince(DayInfo.startOfDay(System.currentTimeMillis()))
        todoBox.removeAllViews()
        if (list.isEmpty()) todoBox.addView(hint("Nichts offen. Claude trägt hier die wichtigsten To-dos aus dem Briefing ein."))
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
            "${mark(svc != null)} Bedienungshilfe ${if (svc != null) "eingeschaltet" else "aus – unter 1 einschalten"}",
            "${mark(server)} MCP-Server ${if (server) "läuft (Port ${Prefs.PORT})" else "läuft nicht"}",
            TunnelCheck.statusLine(this),
            "${mark(Contacts.canRead(this))} Kontakte",
            "${mark(ContactPhoto.canWrite(this) && ContactPhoto.canReadImages(this))} Kontaktbilder ändern (Fotos + Kontakte)",
            "${mark(NotificationListener.hasAccess(this))} Benachrichtigungen (Mitschreiben: ${try { Store.get(this).count() } catch (_: Exception) { 0 }} gespeichert)",
            "${mark(DayInfo.canReadCalendar(this) && CalendarWrite.canWrite(this))} Kalender (lesen + schreiben)",
            "⏰ ${Briefing.nextText(this)}",
            when {
                Prefs.paused(this) -> "⏸ PAUSIERT – Claude kann nichts tun"
                server && TunnelCheck.state(this) == TunnelRules.State.OK -> "▶ Bereit für Aufträge von Claude"
                else -> "⚠ Noch nicht bereit – Claude erreicht dein Handy nicht"
            },
            "Version ${Apps.versionName(this)}",
        )
        status.text = lines.joinToString("\n")
        tunnelCmd.text = cmd()
        showTodos()
        val url = Prefs.connectorUrl(this)
        connector.text = if (url.isEmpty()) "(erscheint, sobald die Tunnel-Adresse gespeichert ist)" else url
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }
}
