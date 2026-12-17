package ch.lirim.jarvis2

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Die "Hände und Augen" von Jarvis 2.0: liest den Bildschirm und bedient Apps
 * (Bedienungshilfe / AccessibilityService). Startet ausserdem den MCP-Server für Claude.
 */
class JarvisService : AccessibilityService() {

    companion object {
        @Volatile var instance: JarvisService? = null
        private const val MAX_NODES = 160
    }

    /** Der MCP-Server läuft jetzt im [McpHub] – auch wenn die Bedienungshilfe aus ist. */
    val mcp: McpServer? get() = McpHub.server

    private val nodes = HashMap<Int, AccessibilityNodeInfo>()
    var lastShotInfo: String = ""
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        startMcp()
        Handsfree.init(this)
        ActionLog.add("Bedienungshilfe eingeschaltet")
        AccReminder.cancel(this)
        JarvisTile.refresh(this)
    }

    fun startMcp() = McpHub.ensure(this)

    /** Paketname der App im Vordergrund (ein Pop-up über Claude zählt als Vordergrund). */
    fun foregroundPackage(): String = topApp() ?: rootInActiveWindow?.packageName?.toString() ?: ""

    // ---------------------------------------------------------------- Fenster (Pop-up über Claude)

    private class AppWin(val pkg: String, val bounds: Rect, val focused: Boolean, val root: AccessibilityNodeInfo)

    /** Alle App-Fenster auf dem Bildschirm, vorderstes zuerst. */
    private fun appWindows(): List<AppWin> {
        val out = mutableListOf<AppWin>()
        try {
            for (w in windows) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = w.root ?: continue
                val b = Rect()
                w.getBoundsInScreen(b)
                out.add(AppWin(r.packageName?.toString() ?: "", b, w.isFocused || w.isActive, r))
            }
        } catch (_: Exception) {}
        return out
    }

    private fun screenArea(): Long = resources.displayMetrics.let { it.widthPixels.toLong() * it.heightPixels }

    private fun isBig(b: Rect) = b.width().toLong() * b.height() >= screenArea() * 15 / 100

    private fun isWindowed(b: Rect): Boolean {
        val dm = resources.displayMetrics
        return b.width() < dm.widthPixels * 0.95 || b.height() < dm.heightPixels * 0.85
    }

    /** Vorderste App; liegt ein anderes App-Fenster über Claude, zählt dieses. */
    private fun topApp(): String? {
        val wins = appWindows()
        if (wins.isEmpty()) return null
        return (wins.firstOrNull { it.pkg != Popup.CLAUDE && it.pkg != packageName && isBig(it.bounds) } ?: wins.first()).pkg
    }

    /** Ist die Claude-App gerade (auch teilweise) auf dem Bildschirm? */
    fun claudeVisible(): Boolean = appWindows().any { it.pkg == Popup.CLAUDE }

    /** Claude sichtbar und kein anderes App-Fenster davor. */
    fun claudeOnTop(): Boolean {
        val wins = appWindows()
        return wins.any { it.pkg == Popup.CLAUDE } && wins.none { it.pkg != Popup.CLAUDE && isBig(it.bounds) }
    }

    /** Läuft diese App gerade als kleines Fenster (Pop-up)? */
    fun isPopup(pkg: String): Boolean = appWindows().any { it.pkg == pkg && isWindowed(it.bounds) }

    /** Ein Pop-up hat erst nach einer Berührung den Fokus: harmlose Stelle im Fenster antippen (Titeltext, nie die Griffleiste oben). */
    private fun focusPopup(w: AppWin) {
        var target: Rect? = null
        fun find(n: AccessibilityNodeInfo, depth: Int) {
            if (target != null || depth > 40) return
            if (n.isVisibleToUser && !n.isClickable && !n.isEditable && !n.text.isNullOrBlank()) {
                val r = Rect(); n.getBoundsInScreen(r)
                if (r.top > w.bounds.top + w.bounds.height() * 0.06 && r.bottom < w.bounds.top + w.bounds.height() * 0.30) { target = r; return }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { find(it, depth + 1) }
        }
        find(w.root, 0)
        val t = target
        if (t != null) tapXY(t.centerX().toFloat(), t.centerY().toFloat())
        else tapXY((w.bounds.left + w.bounds.width() * 0.08).toFloat(), (w.bounds.top + w.bounds.height() * 0.12).toFloat())
        Thread.sleep(350)
    }

    /** Schliesst die Pop-up-Fenster dieser Apps mit «Zurück». true = alle weg. */
    fun closePopups(pkgs: Collection<String>): Boolean {
        repeat(10) {
            val open = appWindows().filter { it.pkg in pkgs && isWindowed(it.bounds) }
            if (open.isEmpty()) return true
            // «Zurück» geht an das aktive Fenster – zuerst das Pop-up antippen, damit es Claude nicht trifft
            val w = open.first()
            if (!w.focused) focusPopup(w)
            val again = appWindows().firstOrNull { it.pkg == w.pkg && isWindowed(it.bounds) } ?: return@repeat
            if (!again.focused && appWindows().any { it.pkg == Popup.CLAUDE && it.focused }) return false
            performGlobalAction(GLOBAL_ACTION_BACK)
            Thread.sleep(600)
        }
        return appWindows().none { it.pkg in pkgs && isWindowed(it.bounds) }
    }

    /**
     * Startet in der Claude-App den Sprachmodus, indem der passende Knopf angetippt wird.
     * [wish] = Beschriftung des Knopfs (wird gemerkt); sonst gemerkte Beschriftung oder automatische Suche.
     */
    fun startClaudeVoice(wish: String?): String {
        val root = appWindows().firstOrNull { it.pkg == Popup.CLAUDE }?.root
            ?: return "Sprachmodus: Claude ist nicht auf dem Bildschirm."
        val found = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        fun collect(n: AccessibilityNodeInfo, depth: Int) {
            if (found.size > 80 || depth > 60) return
            if (n.isVisibleToUser && n.isClickable && n.isEnabled) {
                val l = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "").toString()).trim()
                if (l.isNotEmpty()) found.add(l to n)
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { collect(it, depth + 1) }
        }
        collect(root, 0)
        val stop = Regex("beenden|stopp|stop|schliess|close|\\bend\\b|abbrechen|cancel", RegexOption.IGNORE_CASE)
        val exact = Regex("sprachmodus|voice mode|sprachchat|voice chat|sprachunterhaltung|sprachgespräch|start voice|mit claude sprechen|talk to claude", RegexOption.IGNORE_CASE)
        val loose = Regex("voice|sprach|stimme", RegexOption.IGNORE_CASE)
        val notDictation = Regex("dikt|dictat|eingabe|transkri|nachricht|message", RegexOption.IGNORE_CASE)
        val wanted = (wish?.takeIf { it.isNotBlank() } ?: Prefs.voiceButton(this)).trim()
        val ok = found.filter { !stop.containsMatchIn(it.first) }
        val hit = (if (wanted.isNotEmpty()) ok.firstOrNull { it.first.contains(wanted, ignoreCase = true) } else null)
            ?: ok.firstOrNull { exact.containsMatchIn(it.first) }
            ?: ok.firstOrNull { loose.containsMatchIn(it.first) && !notDictation.containsMatchIn(it.first) }
        if (hit == null) {
            return "Sprachmodus: Knopf nicht gefunden. Knöpfe in Claude: " +
                found.joinToString(" | ") { it.first.take(30) }.take(500)
        }
        if (!wish.isNullOrBlank()) Prefs.setVoiceButton(this, wish)
        return if (hit.second.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "Sprachmodus gestartet (Knopf «${hit.first.take(40)}»)."
        else "Sprachmodus: Tippen auf «${hit.first.take(40)}» fehlgeschlagen."
    }

    @Volatile private var lastEvent = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastEvent = android.os.SystemClock.uptimeMillis()
        val e = event ?: return
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && e.packageName?.toString()?.startsWith("com.whatsapp") == true) {
            try { recordWhatsAppSend(e) } catch (_: Exception) {}
        }
    }

    /** Lirim tippt in WhatsApp auf «Senden» → dieser Chat gilt als beantwortet. */
    private fun recordWhatsAppSend(e: AccessibilityEvent) {
        val src = e.source
        val id = src?.viewIdResourceName.orEmpty()
        val desc = (e.contentDescription ?: src?.contentDescription ?: "").toString()
        if (!id.endsWith("/send") && !Regex("^(senden|send)$", RegexOption.IGNORE_CASE).matches(desc.trim())) return
        val root = rootInActiveWindow ?: return
        val pkg = e.packageName.toString()
        val name = root.findAccessibilityNodeInfosByViewId("$pkg:id/conversation_contact_name").firstOrNull()?.text?.toString()?.trim()
        if (!name.isNullOrEmpty()) Store.get(this).mark(pkg, name, "antwort")
    }

    /** Wartet, bis sich der Bildschirm beruhigt hat (statt fester Pausen): schneller und zuverlässiger. */
    fun waitSettled(maxMs: Long = 2500, quietMs: Long = 450) {
        val start = android.os.SystemClock.uptimeMillis()
        Thread.sleep(250)
        while (android.os.SystemClock.uptimeMillis() - start < maxMs) {
            if (android.os.SystemClock.uptimeMillis() - lastEvent >= quietMs) return
            Thread.sleep(60)
        }
    }

    /** Klickbares Element, dessen Beschriftung auf das Muster passt (oder dessen ID so endet). */
    fun findClickable(label: Regex, idSuffix: String = ""): Int? {
        readScreen()
        synchronized(nodes) {
            return nodes.entries.sortedBy { it.key }.firstOrNull { (_, n) ->
                val l = ((n.contentDescription ?: "").toString() + " " + (n.text ?: "").toString()).trim()
                val idOk = idSuffix.isNotEmpty() && (n.viewIdResourceName ?: "").endsWith("/$idSuffix")
                n.isClickable && n.isEnabled && ((l.isNotEmpty() && label.containsMatchIn(l)) || idOk)
            }?.key
        }
    }

    /** Inhalt des (ersten) Eingabefelds auf dem Bildschirm. */
    fun editText(): String? {
        readScreen()
        synchronized(nodes) {
            return nodes.entries.sortedBy { it.key }.firstOrNull { it.value.isEditable }?.value?.text?.toString()
        }
    }
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        switchedOff()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        switchedOff()
        super.onDestroy()
    }

    /** Bedienungshilfe aus (z. B. für TWINT): Server läuft weiter, nach 15 Min. kommt eine Erinnerung. */
    private fun switchedOff() {
        if (instance == null) return
        instance = null
        ActionLog.add("Bedienungshilfe ausgeschaltet – Mitschreiben und Briefing laufen weiter")
        AccReminder.schedule(this)
        JarvisTile.refresh(this)
    }

    // ---------------------------------------------------------------- Bildschirm lesen

    fun readScreen(): String {
        val sb = StringBuilder()
        synchronized(nodes) {
            nodes.clear()
            val roots = mutableListOf<AccessibilityNodeInfo>()
            var keyboard = false
            val top = topApp()
            // Liegt ein Pop-up über Claude, wird nur das Pop-up gelesen (Claude dahinter bleibt offen)
            val overClaude = top != null && top != Popup.CLAUDE && claudeVisible()
            try {
                for (w in windows) {
                    // Die Tastatur (≈ 40 Tasten) wird nicht mitgeschickt – spart bei jedem Schritt viele Tokens
                    if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) { keyboard = true; continue }
                    val keep = when (w.type) {
                        AccessibilityWindowInfo.TYPE_APPLICATION -> true
                        AccessibilityWindowInfo.TYPE_SYSTEM -> w.isActive || w.isFocused
                        else -> false
                    }
                    if (!keep) continue
                    val wr = w.root ?: continue
                    if (overClaude && w.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                        wr.packageName?.toString() == Popup.CLAUDE) continue
                    roots.add(wr)
                }
            } catch (e: Exception) {
                // ignorieren, Fallback unten
            }
            if (roots.isEmpty()) rootInActiveWindow?.let { roots.add(it) }

            val pkg = top ?: rootInActiveWindow?.packageName?.toString() ?: "?"
            val dm = resources.displayMetrics
            sb.append("App im Vordergrund: ").append(Apps.labelFor(this, pkg))
                .append(" (").append(pkg).append(")")
                .append(", Bildschirm ").append(dm.widthPixels).append("x").append(dm.heightPixels).append(" px\n")
            if (overClaude) sb.append("(Pop-up-Fenster über Claude – Claude bleibt dahinter offen)\n")

            for (r in roots) {
                val rp = r.packageName?.toString() ?: ""
                if (rp != pkg) sb.append("--- Fenster: ").append(Apps.labelFor(this, rp)).append(" ---\n")
                walk(r, sb)
            }
            if (keyboard) sb.append("(Tastatur ist offen)\n")
            if (nodes.isEmpty()) {
                sb.append("(Keine lesbaren Elemente. Nutze screenshot und tippen_xy.)\n")
            } else if (nodes.size >= MAX_NODES) {
                sb.append("(Liste gekürzt – evtl. scrollen.)\n")
            }
        }
        return sb.toString()
    }

    private fun walk(n: AccessibilityNodeInfo, sb: StringBuilder) {
        if (nodes.size >= MAX_NODES) return
        if (!n.isVisibleToUser) return
        val text = n.text?.toString()?.trim()?.replace("\n", " ").orEmpty()
        val desc = n.contentDescription?.toString()?.trim()?.replace("\n", " ").orEmpty()
        val hint = n.hintText?.toString()?.trim().orEmpty()
        val interesting = text.isNotEmpty() || desc.isNotEmpty() || n.isClickable ||
            n.isEditable || n.isScrollable || n.isCheckable || n.isLongClickable

        if (interesting) {
            val id = nodes.size + 1
            nodes[id] = n
            val r = Rect()
            n.getBoundsInScreen(r)
            // Kompakt (spart Tokens): Klassenname nur bei Eingabefeldern, Koordinaten nur ohne Text
            sb.append('[').append(id).append(']')
            if (n.isEditable) sb.append(if (n.isPassword) " Passwortfeld" else " Eingabe")
            if (n.isPassword) { if (text.isNotEmpty()) sb.append(" \"(ausgefüllt)\"") }
            else if (text.isNotEmpty()) sb.append(" \"").append(text.take(80)).append('"')
            if (desc.isNotEmpty() && desc != text) sb.append(" (").append(desc.take(60)).append(')')
            if (hint.isNotEmpty() && hint != text) sb.append(" {").append(hint.take(40)).append('}')
            val flags = mutableListOf<String>()
            if (n.isClickable && !n.isEditable) flags.add("k")
            if (n.isScrollable) flags.add("scroll")
            if (n.isCheckable) flags.add(if (n.isChecked) "AN" else "AUS")
            if (n.isSelected) flags.add("gewählt")
            if (n.isFocused) flags.add("fokus")
            if (!n.isEnabled) flags.add("aus")
            if (flags.isNotEmpty()) sb.append(" ").append(flags.joinToString(","))
            if (text.isEmpty() && desc.isEmpty()) sb.append(" @").append(r.centerX()).append(',').append(r.centerY())
            sb.append('\n')
        }
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, sb)
        }
    }

    private fun node(id: Int): AccessibilityNodeInfo? = synchronized(nodes) { nodes[id] }

    /** Sichtbarer Text eines Elements (für das Lernen von Abläufen). */
    fun labelOf(id: Int): String? {
        val n = node(id) ?: return null
        val t = n.text?.toString()?.trim().orEmpty()
        if (t.isNotEmpty() && !n.isEditable) return t
        val d = n.contentDescription?.toString()?.trim().orEmpty()
        if (d.isNotEmpty()) return d
        // Klickbarer Container ohne Text: ersten Text eines Kindes nehmen
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            val ct = c.text?.toString()?.trim().orEmpty().ifEmpty { c.contentDescription?.toString()?.trim().orEmpty() }
            if (ct.isNotEmpty()) return ct
        }
        return null
    }

    /** Bildschirm-Position eines Elements (per Nummer oder sichtbarem Text) – für «zeigen». */
    fun boundsOf(id: Int?, text: String?): Rect? {
        if (id != null) {
            val n = node(id) ?: return null
            return Rect().also { n.getBoundsInScreen(it) }
        }
        val q = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        readScreen()
        fun label(n: AccessibilityNodeInfo) =
            ((n.text?.toString() ?: "") + " " + (n.contentDescription?.toString() ?: "")).lowercase()
        val all = synchronized(nodes) { nodes.entries.toList() }
        val hit = all.map { it to Fuzzy.score(q, label(it.value)) }.filter { it.second >= 55 }.maxByOrNull { it.second }?.first
            ?: return null
        return Rect().also { hit.value.getBoundsInScreen(it) }
    }

    /** Text in das passende Eingabefeld schreiben (für abgespielte Abläufe). */
    fun typeAny(text: String, submit: Boolean): String {
        if (findFocus(AccessibilityNodeInfo.FOCUS_INPUT) != null) return typeText(null, text, submit)
        readScreen()
        val edit = synchronized(nodes) { nodes.entries.sortedBy { it.key }.firstOrNull { it.value.isEditable }?.key }
        return typeText(edit, text, submit)
    }

    // ---------------------------------------------------------------- Aktionen

    fun tap(id: Int): String {
        val n = node(id) ?: return "Fehler: Element $id nicht gefunden – Bildschirm neu lesen."
        var c: AccessibilityNodeInfo? = n
        while (c != null && !c.isClickable) c = c.parent
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Auf [$id] getippt."
        val r = Rect()
        n.getBoundsInScreen(r)
        return if (tapXY(r.centerX().toFloat(), r.centerY().toFloat())) "Auf [$id] getippt (per Koordinaten)."
        else "Tippen auf [$id] fehlgeschlagen."
    }

    /** Tippt auf das Element mit diesem sichtbaren Text (oder Beschreibung). */
    fun tapText(query: String): String {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return "Fehler: Kein Text angegeben."
        if (nodes.isEmpty()) readScreen()
        fun label(n: AccessibilityNodeInfo) =
            ((n.text?.toString() ?: "") + " " + (n.contentDescription?.toString() ?: "")).lowercase()
        val all = synchronized(nodes) { nodes.entries.toList() }
        val hit = all.map { it to Fuzzy.score(q, label(it.value)) }
            .filter { it.second >= 55 }.maxByOrNull { it.second }?.first
        if (hit != null) return tap(hit.key).replace("[${hit.key}]", "«${query.trim()}» [${hit.key}]")
        val found = rootInActiveWindow?.findAccessibilityNodeInfosByText(query.trim())?.firstOrNull()
            ?: return "Kein Element mit «${query.trim()}» auf dem Bildschirm. Evtl. scrollen oder suchen."
        var c: AccessibilityNodeInfo? = found
        while (c != null && !c.isClickable) c = c.parent
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Auf «${query.trim()}» getippt."
        val r = Rect(); found.getBoundsInScreen(r)
        return if (tapXY(r.centerX().toFloat(), r.centerY().toFloat())) "Auf «${query.trim()}» getippt." else "Tippen auf «${query.trim()}» fehlgeschlagen."
    }

    fun longPress(id: Int): String {
        val n = node(id) ?: return "Fehler: Element $id nicht gefunden."
        var c: AccessibilityNodeInfo? = n
        while (c != null && !c.isLongClickable) c = c.parent
        if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return "Lange auf [$id] gedrückt."
        val r = Rect()
        n.getBoundsInScreen(r)
        return if (gesture(linePath(r.centerX().toFloat(), r.centerY().toFloat(), r.centerX().toFloat(), r.centerY().toFloat()), 900))
            "Lange auf [$id] gedrückt (per Koordinaten)." else "Langes Drücken fehlgeschlagen."
    }

    fun tapXY(x: Float, y: Float): Boolean = gesture(linePath(x, y, x, y), 60)

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): Boolean =
        gesture(linePath(x1, y1, x2, y2), ms.coerceIn(50, 3000))

    private fun linePath(x1: Float, y1: Float, x2: Float, y2: Float): Path = Path().apply {
        moveTo(x1, y1)
        if (x1 != x2 || y1 != y2) lineTo(x2, y2)
    }

    private fun gesture(path: Path, duration: Long): Boolean {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val dispatched = dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                ok = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                latch.countDown()
            }
        }, null)
        if (!dispatched) return false
        latch.await(duration + 3000, TimeUnit.MILLISECONDS)
        return ok
    }

    /**
     * Tippt ein Geheimnis (Passwort) ins Feld, ohne dass es in einer Antwort oder im Protokoll erscheint.
     * Ziel: Feld [id], sonst fokussiertes Feld, sonst das erste Passwortfeld auf dem Bildschirm.
     */
    fun typeSecret(id: Int?, secret: String): String {
        var t: AccessibilityNodeInfo? = (if (id != null) node(id) else null) ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (t == null || !t.isEditable) {
            readScreen()
            t = synchronized(nodes) { nodes.entries.sortedBy { it.key }.firstOrNull { it.value.isPassword && it.value.isEditable }?.value }
        }
        val f = t ?: return "Fehler: Kein Passwortfeld gefunden. Tippe zuerst auf das Feld."
        f.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        f.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, secret)
        if (f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "Passwort eingesetzt" + if (f.isPassword) "." else " (Achtung: Feld ist kein Passwortfeld)."
        // Notlösung: einfügen und Zwischenablage sofort wieder leeren
        return try {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm.setPrimaryClip(android.content.ClipData.newPlainText("jarvis", secret))
            val ok = f.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            Thread.sleep(300)
            cm.clearPrimaryClip()
            if (ok) "Passwort eingesetzt." else "Fehler: Passwort konnte nicht eingesetzt werden."
        } catch (_: Exception) { "Fehler: Passwort konnte nicht eingesetzt werden." }
    }

    fun typeText(id: Int?, text: String, submit: Boolean): String {
        val first: AccessibilityNodeInfo = (if (id != null) node(id) else null)
            ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return "Fehler: Kein Eingabefeld gefunden. Tippe zuerst auf das Feld."

        var t: AccessibilityNodeInfo = first
        if (!first.isEditable) {
            first.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Thread.sleep(500)
            val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null) t = focused
        }
        t.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        var ok = t.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            // Webseiten melden manchmal Erfolg, übernehmen den Text aber nicht -> prüfen
            Thread.sleep(250)
            t.refresh()
            val now = t.text?.toString() ?: ""
            if (text.isNotEmpty() && !now.contains(text.take(20))) ok = false
        }
        if (!ok) {
            var pasted = false
            try {
                val cm = getSystemService(android.content.ClipboardManager::class.java)
                cm.setPrimaryClip(android.content.ClipData.newPlainText("jarvis", text))
                t.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val sel = Bundle()
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, t.text?.length ?: 0)
                t.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
                pasted = t.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            } catch (_: Exception) {}
            if (!pasted) return "Fehler: Text konnte nicht eingegeben werden. Versuch: Feld mit tippen/tippen_xy antippen, dann text_eingeben ohne id. " +
                "Der Text liegt in der Zwischenablage (lange drücken → Einfügen)."
        }
        if (submit) {
            Thread.sleep(300)
            t.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return "Text eingegeben" + if (submit) " und bestätigt." else "."
    }

    /** Holt die Claude-App wieder in den Vordergrund (gleicher Chat). */
    fun backToClaude(): Boolean {
        val i = packageManager.getLaunchIntentForPackage("com.anthropic.claude") ?: return false
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        startActivity(i)
        return true
    }

    fun scroll(direction: String, id: Int?): String {
        if (id != null) {
            var c: AccessibilityNodeInfo? = node(id)
            while (c != null && !c.isScrollable) c = c.parent
            if (c != null) {
                val action = when (direction) {
                    "hoch", "links" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                    else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                }
                if (c.performAction(action)) return "Gescrollt ($direction)."
            }
        }
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val ok = when (direction) {
            "hoch" -> swipe(w / 2, h * 0.30f, w / 2, h * 0.75f, 400)
            "links" -> swipe(w * 0.15f, h / 2, w * 0.85f, h / 2, 350)
            "rechts" -> swipe(w * 0.85f, h / 2, w * 0.15f, h / 2, 350)
            else -> swipe(w / 2, h * 0.75f, w / 2, h * 0.30f, 400)
        }
        return if (ok) "Gescrollt ($direction)." else "Scrollen fehlgeschlagen."
    }

    fun press(key: String): String {
        val ok = when (key) {
            "zurueck" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "letzte_apps" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "benachrichtigungen" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "schnelleinstellungen" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "enter" -> findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                ?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id) ?: false
            else -> return "Unbekannte Taste '$key'."
        }
        return if (ok) "Taste '$key' gedrückt." else "Taste '$key' fehlgeschlagen."
    }

    // ---------------------------------------------------------------- Screenshot

    fun screenshot(): String? {
        val latch = CountDownLatch(1)
        var result: String? = null
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(shot: ScreenshotResult) {
                    try {
                        val hb = shot.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hb, shot.colorSpace)
                        if (bmp != null) {
                            val soft = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            val targetW = 720
                            val factor = soft.width.toFloat() / targetW
                            val targetH = (soft.height / factor).toInt()
                            val scaled = Bitmap.createScaledBitmap(soft, targetW, targetH, true)
                            val bos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 60, bos)
                            result = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                            lastShotInfo = "Screenshot ${targetW}x$targetH px. Echter Bildschirm ${soft.width}x${soft.height} px. " +
                                String.format(java.util.Locale.US, "Für tippen_xy die Bild-Koordinaten mit %.2f multiplizieren.", factor)
                        }
                        hb.close()
                    } catch (e: Exception) {
                        result = null
                    }
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    latch.countDown()
                }
            })
        } catch (e: Exception) {
            return null
        }
        latch.await(6, TimeUnit.SECONDS)
        return result
    }
}
