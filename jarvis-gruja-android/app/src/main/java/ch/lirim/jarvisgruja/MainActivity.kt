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

/** Einrichtung und Kontrolle (Albanisch): Status, Tunnel (ngrok), Connector-Link, Pause, Protokoll. */
class MainActivity : Activity() {

    private val orange = Color.parseColor("#FF6600")
    private val peach = Color.parseColor("#FAE2D3")
    private val dark = Color.parseColor("#1C1C1E")

    private lateinit var status: TextView
    private lateinit var connector: TextView
    private lateinit var tunnel: EditText
    private lateinit var startCmd: TextView
    private lateinit var pause: Switch
    private lateinit var log: TextView

    companion object {
        /** Einmalig: ngrok in Termux installieren (termux-chroot braucht proot + resolv-conf, sonst kein DNS). */
        const val INSTALL_CMD = "pkg install -y proot resolv-conf wget && wget https://bin.equinox.io/c/bNyj1mQVY4c/ngrok-v3-stable-linux-arm64.tgz && tar xzf ngrok-v3-stable-linux-arm64.tgz -C \$PREFIX/bin"
        const val TOKEN_CMD = "ngrok config add-authtoken "

        fun startCommand(tunnelUrl: String): String {
            val fixed = Regex("^https://[A-Za-z0-9.-]+$").matches(tunnelUrl) && tunnelUrl.contains("ngrok")
            return "termux-wake-lock; SSL_CERT_FILE=\$PREFIX/etc/tls/cert.pem termux-chroot ngrok http ${Prefs.PORT}" +
                (if (fixed) " --url=$tunnelUrl" else "") + " --log=stdout"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(40))
            setBackgroundColor(Color.WHITE)
        }
        val scroll = ScrollView(this).apply { addView(box); setBackgroundColor(Color.WHITE) }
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

        section(box, "1  Lejo qasjen")
        box.addView(button("Ndiz ndihmën e qasjes (Bedienungshilfe)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            toast("Aplikacionet e instaluara → Jarvis → ndize. Gri? Shih shënimin më poshtë.")
        })
        box.addView(button("Lejo kontaktet dhe thirrjet") {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE), 1)
        })
        box.addView(button("Lejo leximin e njoftimeve") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        box.addView(hint("Çelësi është gri («cilësim i kufizuar»)? Cilësimet → Aplikacionet → Jarvis → ⋮ lart djathtas → «Lejo cilësimet e kufizuara». Pastaj provo përsëri."))

        section(box, "2  Tuneli (Termux + ngrok)")
        box.addView(hint("A) Vetëm një herë: instalo ngrok në Termux. Kopjo komandën, ngjite në Termux te ~ $ dhe shtyp Enter:"))
        box.addView(code(INSTALL_CMD))
        box.addView(button("Kopjo komandën dhe hap Termux") { copyAndTermux(INSTALL_CMD) })
        box.addView(hint("B) Vetëm një herë: në Termux shkruaj komandën më poshtë, pas saj ngjit Authtoken-in tënd nga dashboard.ngrok.com dhe shtyp Enter:"))
        box.addView(code(TOKEN_CMD + "AUTHTOKEN_YT"))
        box.addView(button("Kopjo fillimin e komandës", secondary = true) { copy("ngrok", TOKEN_CMD); toast("U kopjua. Ngjite në Termux, pastaj ngjit Authtoken-in.") })
        box.addView(hint("C) Adresa jote fikse nga ngrok (dashboard.ngrok.com → Domains), p.sh. https://emri-yt.ngrok-free.dev:"))
        tunnel = EditText(this).apply {
            hint = "https://….ngrok-free.dev"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(Prefs.tunnelUrl(this@MainActivity))
        }
        box.addView(tunnel)
        box.addView(button("Ruaj adresën") {
            var v = tunnel.text.toString().trim().trimEnd('/')
            if (v.isNotEmpty() && !v.startsWith("http")) v = "https://$v"
            if (v.isNotEmpty() && !v.startsWith("https://")) {
                toast("Adresa duhet të fillojë me https://")
            } else {
                Prefs.setTunnelUrl(this, v)
                tunnel.setText(v)
                refresh()
                toast("U ruajt.")
            }
        })
        box.addView(hint("D) Nis tunelin (çdo herë pas rindezjes së telefonit). Kur shfaqet «started tunnel», tuneli punon. Termux duhet të mbetet i hapur në sfond – mos e mbyll."))
        startCmd = code("")
        box.addView(startCmd)
        box.addView(button("Kopjo komandën e nisjes dhe hap Termux") { copyAndTermux(startCommand(Prefs.tunnelUrl(this))) })

        section(box, "3  Lidhu me Claude")
        box.addView(hint("Në claude.ai: Cilësimet (Einstellungen) → Konektorët (Konnektoren) → «Shto konektor të personalizuar» (Benutzerdefinierten Konnektor hinzufügen). Emri: Jarvis. URL: lidhja më poshtë. Autentifikimi: «Pa hyrje» (Keine Anmeldung)."))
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
            if (url.isEmpty()) toast("Ruaj fillimisht adresën e ngrok (hapi 2C).") else { copy("Jarvis", url); toast("Lidhja u kopjua.") }
        })
        box.addView(hint("Lidhja përmban një çelës sekret. Mos ia jep askujt."))

        section(box, "Kontrolli")
        pause = Switch(this).apply {
            text = "Vendos Jarvis në pauzë (Claude nuk mund të bëjë asgjë)"
            textSize = 15f
            isChecked = Prefs.paused(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Prefs.setPaused(this@MainActivity, on); ActionLog.add(if (on) "Në pauzë" else "Vazhdon"); refresh() }
        }
        box.addView(pause)
        box.addView(button("Krijo çelës të ri sekret", secondary = true) {
            AlertDialog.Builder(this)
                .setTitle("Të krijohet çelës i ri?")
                .setMessage("Lidhja e vjetër nuk do të punojë më. Duhet ta vendosësh lidhjen e re në Claude.")
                .setPositiveButton("Krijo") { _, _ -> Prefs.newToken(this); ActionLog.add("U krijua çelës i ri"); refresh() }
                .setNegativeButton("Anulo", null)
                .show()
        })
        box.addView(hint("Të bllokuara për Claude: aplikacionet e bankës dhe pagesave (TWINT, PostFinance, UBS, Raiffeisen, Revolut, Wallet …), fjalëkalimet, cilësimet e Android dhe vetë Jarvis. Për të ndalur gjithçka menjëherë: fik ndihmën e qasjes."))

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
        JarvisService.instance?.startMcp()
        refresh()
    }

    override fun onPause() {
        ActionLog.listener = null
        super.onPause()
    }

    private fun refresh() {
        val svc = JarvisService.instance
        val server = svc?.mcp?.running == true
        val hasTunnel = Prefs.tunnelUrl(this).isNotEmpty()
        fun mark(ok: Boolean) = if (ok) "✅" else "⚪"
        val lines = listOf(
            "${mark(svc != null)} Ndihma e qasjes ${if (svc != null) "e ndezur" else "e fikur – ndize te hapi 1"}",
            "${mark(server)} Serveri ${if (server) "punon (porta ${Prefs.PORT})" else "nuk punon"}",
            "${mark(hasTunnel)} Adresa e ngrok ${if (hasTunnel) "e ruajtur" else "mungon – hapi 2C"}",
            "${mark(Contacts.canRead(this))} Kontaktet",
            "${mark(NotificationListener.hasAccess(this))} Njoftimet",
            if (Prefs.paused(this)) "⏸ NË PAUZË – Claude nuk mund të bëjë asgjë" else "▶ Gati për urdhrat nga Claude",
        )
        status.text = lines.joinToString("\n")
        val url = Prefs.connectorUrl(this)
        connector.text = if (url.isEmpty()) "(shfaqet pasi të ruash adresën e ngrok)" else url
        startCmd.text = if (hasTunnel) startCommand(Prefs.tunnelUrl(this)) else "(shfaqet pasi të ruash adresën e ngrok)"
        log.text = ActionLog.text()
    }

    private fun code(t: String) = TextView(this).apply {
        text = t
        typeface = Typeface.MONOSPACE
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = rounded(dark)
        setTextIsSelectable(true)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) }
    }

    private fun copyAndTermux(cmd: String) {
        if (cmd.contains("ngrok http") && Prefs.tunnelUrl(this).isEmpty()) {
            toast("Ruaj fillimisht adresën e ngrok (hapi 2C).")
            return
        }
        copy("Termux", cmd)
        val i = packageManager.getLaunchIntentForPackage("com.termux")
        if (i != null) { startActivity(i); toast("U kopjua. Në Termux: shtyp gjatë → Paste → Enter.") }
        else toast("U kopjua. Termux nuk është ende i instaluar.")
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
