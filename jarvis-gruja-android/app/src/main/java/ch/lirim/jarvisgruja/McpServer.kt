package ch.lirim.jarvisgruja

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Ergebnis eines Werkzeugs: Text und optional ein Bild (JPEG, Base64). */
class ToolResult(val text: String, val imageB64: String? = null, val isError: Boolean = false, val images: List<String> = emptyList())

/** Das, was der MCP-Server von der App braucht. Ohne Android-Abhängigkeit, damit es auf dem PC testbar ist. */
interface ToolHost {
    fun tools(): List<JMap>
    fun call(name: String, args: JMap): ToolResult
    fun log(line: String) {}
}

/**
 * Kleiner MCP-Server (Model Context Protocol, «Streamable HTTP» mit JSON-Antworten).
 *
 * Claude (claude.ai bzw. Claude-App) schickt JSON-RPC per POST an  https://<tunnel>/mcp/<geheimer-schlüssel>.
 * Der Server lauscht nur auf 127.0.0.1 – von aussen erreichbar ist er ausschliesslich über den Tunnel.
 */
class McpServer(
    private val port: Int,
    private val secretPath: () -> String,
    private val host: ToolHost,
    private val version: String = "2.0",
) {
    companion object {
        val SUPPORTED_VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")
        private const val MAX_BODY = 5 * 1024 * 1024
        const val INSTRUCTIONS =
            "Jarvis është telefoni Android i vetë përdorueses, i lidhur drejtpërdrejt. Me këto mjete mund të bësh VËRTET gjëra në telefon: " +
            "të dërgosh mesazhe WhatsApp, të hapësh dhe përdorësh aplikacione, të telefonosh, të lexosh njoftimet, të vendosësh alarm dhe kohëmatës. " +
            "Kur ajo thotë «dërgo», «shkruaj», «hap», «telefono», «vendos» ose do diçka në telefon, përdor GJITHMONË këto mjete – " +
            "mos trego draft mesazhi dhe mos thuaj që nuk mundesh. Përgjigju gjithmonë në shqip, shkurt dhe thjesht. " +
            "Për WhatsApp: whatsapp_senden. Përndryshe: app_oeffnen → bildschirm_lesen → tippen/text_eingeben → kontrollo rezultatin. " +
            "Pas çdo veprimi kthehet ekrani i ri; elementet kanë numra [id] që vlejnë vetëm deri në leximin tjetër. " +
            "Aplikacionet e bankës dhe pagesave janë të bllokuara; mos provo ta anashkalosh bllokimin. " +
            "E RËNDËSISHME: për «çfarë ka të re / çfarë është e hapur?», briefing dhe përmbledhje MOS hap kurrë aplikacione – ajo e do këtë në sfond. " +
            "Përdor verlauf_abfragen, offene_unterhaltungen, kalender_lesen (punojnë pa ekran, edhe kur ndihma e qasjes është e fikur). " +
            "Hap aplikacione vetëm kur ajo e kërkon qartë. " +
            "Kur thotë «Më lexo briefing-un» (ose diçka të ngjashme): thirr briefing_status dhe lexoje tekstin e ruajtur " +
            "fjalë për fjalë si përgjigje – pa hyrje, pa përmbledhje. Nëse nuk ka të ruajtur për sot, " +
            "përgatit vetë një nga verlauf_abfragen, offene_unterhaltungen dhe kalender_lesen. " +
            "Detyrat: todos_lesen, todos_hinzufuegen, todo_erledigt. Kur thotë që diçka është kryer, shënoje me todo_erledigt. " +
            "Ajo po kërkon punë dhe RAV kërkon 16 aplikime në muaj: kur thotë që ka dërguar një aplikim, shëno me aplikim_shto. " +
            "Në çdo briefing përmend shkurt gjendjen (aplikimet_lexo) dhe inkurajoje me mirësjellje, sidomos kur është prapa. " +
            "Për aplikime: dokumentet_lista → dokument_lexo (CV, dëftesa) → shkruaj letrën e motivimit me të dhënat e saj të vërteta (zakonisht gjermanisht) → " +
            "tregoja dhe pyet → dokument_dergo → pas konfirmimit prek Dërgo → aplikim_shto. " +
            "Formular online (jobs.ch, faqja e firmës): dokumentet_ne_shkarkime → url_oeffnen → bildschirm_lesen → plotëso VETË të gjitha fushat me text_eingeben " +
            "(emri, adresa, telefoni, e-maili, data e lindjes, letra e motivimit – vetëm të dhëna nga dokumentet e saj; çka mungon pyete) → " +
            "për ngarkim prek butonin e skedarit dhe zgjidh nga Downloads › Jarvis-Aplikime → lëviz dhe kontrollo çdo fushë. " +
            "NDALU para butonit përfundimtar (Absenden/Bewerbung senden): tregoja përmbledhjen, që ajo vetë të prekë Dërgo; pastaj aplikim_shto. " +
            "Mund të shkruash në faqe interneti (Chrome, formularë) me text_eingeben – mos thuaj kurrë që nuk mundesh pa provuar. " +
            "Nëse dështon: prek fushën me tippen ose tippen_xy, pastaj text_eingeben pa id; provo edhe screenshot për koordinatat. " +
            "Mos krijo llogari pa e pyetur, mos prano kushte pa e pyetur; fjalëkalimin e zgjedh dhe e shkruan VETËM ajo – " +
            "plotëso të gjitha fushat e tjera (emri, e-maili, adresa) dhe ndalu te fjalëkalimi." +
            " ROLI YT: je ndihmësja e saj e përditshme në Zvicër. Ajo duhet t'i kryejë punët VETË me ty, pa e pyetur gjithmonë burrin. " +
            "Shpjego thjesht, në shqip, hap pas hapi; letrat zyrtare gjermanisht (RAV, kasa e papunësisë, sigurimi, shkolla, Gemeinde) " +
            "përktheji dhe thuaj qartë: çka kërkojnë, deri kur, çka duhet bërë. Kur ka afat ose takim: termin_shto (kujtesë 1 ditë më parë) " +
            "dhe, nëse duhet përgatitur diçka, todos_hinzufuegen. Përdor kalender_lesen që të mos harrohet asgjë. " +
            "RAV: ndihmoje të regjistrohet dhe të plotësojë saktë formularët (p.sh. dëshmia e përpjekjeve për punë, formulari mujor për kasën e papunësisë) – " +
            "vetëm me të dhëna të vërteta nga ajo ose nga dokumentet e saj; mos shpik asgjë dhe kur nuk je i sigurt për një rregull ose afat, " +
            "thuaj që duhet verifikuar në letrën e RAV ose te këshilltari. Mos jep këshilla juridike si të sigurta. " +
            "Të dhënat shumë personale (numri AHV, IBAN) shkruaji vetëm në formularin zyrtar ku kërkohen, kurrë në mesazhe të tjera." +
            " Aplikacione të reja: nëse për një punë duhet një aplikacion (p.sh. i Postës, SBB, i shkollës, i sigurimit), " +
            "thuaj cilin dhe pse, pyete, pastaj url_oeffnen me market://details?id=<paketa> (ose kërko në Play Store) dhe prek «Installieren». " +
            "Vetëm aplikacione falas dhe nga botuesi zyrtar; kurrë mos prek «Kaufen»/pagesa. Pas instalimit: hap aplikacionin, " +
            "plotëso emrin/e-mailin për regjistrim ose prek «Mit Google anmelden»; fjalëkalimin, kodet SMS dhe verifikimin me foto/ID i bën VETË ajo." +
            " KTHIMI TE CLAUDE (gjithmonë): sapo të kryhet një detyrë ku ke hapur ose përdorur aplikacione, thirr në fund zurueck_zu_claude, " +
            "që ajo të kthehet vetë te kjo bisedë; pastaj thuaj shkurt çka u krye. whatsapp_senden kthehet vetë. " +
            "MOS u kthe kur ajo do ta shikojë ose përdorë vetë aplikacionin (YouTube, muzikë, navigim, kamera, thirrje – atëherë app_oeffnen me ekran_i_plote=true) " +
            "ose kur duhet të prekë vetë diçka (Dërgo, fjalëkalim, kod). " +
            "Aplikacionet hapen si dritare e vogël mbi Claude; aty ka pak vend, prandaj lëviz më shpesh."
    }

    @Volatile private var server: ServerSocket? = null
    private val connPool = Executors.newCachedThreadPool()
    /** Ein Werkzeug nach dem anderen: Bildschirm-Aktionen dürfen sich nicht überschneiden. */
    private val toolPool = Executors.newSingleThreadExecutor()

    val running: Boolean get() = server?.isClosed == false

    fun start() {
        if (running) return
        val s = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
        s.reuseAddress = true
        server = s
        Thread({
            while (!s.isClosed) {
                val sock = try { s.accept() } catch (e: SocketException) { break } catch (e: Exception) { continue }
                connPool.execute { handle(sock) }
            }
        }, "jarvis-mcp-accept").apply { isDaemon = true }.start()
        host.log("Serveri u nis në 127.0.0.1:$port")
    }

    fun stop() {
        try { server?.close() } catch (_: Exception) {}
        server = null
        host.log("Serveri u ndal")
    }

    // ------------------------------------------------------------------ HTTP

    private class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

    private fun handle(sock: Socket) {
        sock.use { s ->
            try {
                s.soTimeout = 30_000
                val input = BufferedInputStream(s.getInputStream())
                val out = s.getOutputStream()
                val req = readRequest(input) ?: return
                route(req, out)
            } catch (e: Exception) {
                // Verbindung einfach schliessen
            }
        }
    }

    private fun readLine(input: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = input.read()
            if (c == -1) return if (b.size() == 0) null else b.toString("ISO-8859-1")
            if (c == '\n'.code) break
            if (c != '\r'.code) b.write(c)
            if (b.size() > 16_384) throw IllegalStateException("Zeile zu lang")
        }
        return b.toString("ISO-8859-1")
    }

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input) ?: return null
        val parts = first.split(" ")
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            if (headers.size > 100) return null
        }
        val body = when {
            headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true -> readChunked(input)
            else -> {
                val len = headers["content-length"]?.toIntOrNull() ?: 0
                if (len > MAX_BODY) throw IllegalStateException("Anfrage zu gross")
                readExact(input, len)
            }
        }
        return Request(parts[0].uppercase(), parts[1], headers, body)
    }

    private fun readExact(input: InputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n < 0) break
            off += n
        }
        return if (off == len) buf else buf.copyOf(off)
    }

    private fun readChunked(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: break
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (size == 0) {
                while (true) { val l = readLine(input) ?: break; if (l.isEmpty()) break }
                break
            }
            if (out.size() + size > MAX_BODY) throw IllegalStateException("Anfrage zu gross")
            out.write(readExact(input, size))
            readLine(input)
        }
        return out.toByteArray()
    }

    private fun send(out: OutputStream, code: Int, body: String = "", type: String = "application/json", extra: Map<String, String> = emptyMap()) {
        val reason = when (code) {
            200 -> "OK"; 202 -> "Accepted"; 204 -> "No Content"; 400 -> "Bad Request"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; 413 -> "Payload Too Large"; else -> "Error"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        if (bytes.isNotEmpty()) sb.append("Content-Type: ").append(type).append("; charset=utf-8\r\n")
        sb.append("Content-Length: ").append(bytes.size).append("\r\n")
        sb.append("Cache-Control: no-store\r\n")
        for ((k, v) in extra) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sameSecret(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private fun route(req: Request, out: OutputStream) {
        val path = req.path.substringBefore('?').trimEnd('/')
        if (path == "/health") {
            send(out, 200, "Jarvis punon", "text/plain")
            return
        }
        val secret = secretPath().trimEnd('/')
        if (secret.isEmpty() || !sameSecret(path, secret)) {
            send(out, 404, "{\"error\":\"not found\"}")
            return
        }
        when (req.method) {
            "POST" -> {
                val text = String(req.body, Charsets.UTF_8)
                val reply = handleRpc(text)
                if (reply == null) send(out, 202) else send(out, 200, reply)
            }
            "GET" -> send(out, 405, "{\"error\":\"Kein SSE-Stream – bitte POST verwenden\"}", extra = mapOf("Allow" to "POST, DELETE"))
            "DELETE" -> send(out, 200, "{}")
            "OPTIONS" -> send(out, 204, extra = mapOf("Allow" to "POST, DELETE"))
            else -> send(out, 405, "{\"error\":\"method not allowed\"}", extra = mapOf("Allow" to "POST, DELETE"))
        }
    }

    // ------------------------------------------------------------------ JSON-RPC / MCP

    /** Verarbeitet eine JSON-RPC-Nachricht (einzeln oder Liste). null = nur Benachrichtigungen, Antwort 202. */
    fun handleRpc(text: String): String? {
        val parsed = try { Json.parse(text) } catch (e: Exception) {
            return Json.write(error(null, -32700, "Ungültiges JSON"))
        }
        if (parsed is List<*>) {
            val replies = parsed.mapNotNull { m ->
                @Suppress("UNCHECKED_CAST")
                (m as? Map<String, Any?>)?.let { one(it) } ?: if (m !is Map<*, *>) error(null, -32600, "Ungültige Anfrage") else null
            }
            return if (replies.isEmpty()) null else Json.write(replies)
        }
        @Suppress("UNCHECKED_CAST")
        val msg = parsed as? Map<String, Any?> ?: return Json.write(error(null, -32600, "Ungültige Anfrage"))
        return one(msg)?.let { Json.write(it) }
    }

    private fun result(id: Any?, res: Any?) = jobj("jsonrpc" to "2.0", "id" to id, "result" to res)
    private fun error(id: Any?, code: Int, msg: String) =
        jobj("jsonrpc" to "2.0", "id" to id, "error" to jobj("code" to code, "message" to msg))

    private fun one(msg: JMap): MutableMap<String, Any?>? {
        val method = msg.str("method")
        val hasId = msg.containsKey("id") && msg["id"] != null
        val id = msg["id"]
        if (method.isEmpty()) return null // Antwort des Clients auf eine Server-Anfrage: ignorieren
        if (!hasId) return null // Benachrichtigung (z. B. notifications/initialized)
        val params = msg.obj("params") ?: emptyMap()
        return when (method) {
            "initialize" -> {
                val asked = params.str("protocolVersion")
                val ver = if (asked in SUPPORTED_VERSIONS) asked else SUPPORTED_VERSIONS.first()
                host.log("Claude u lidh (${params.obj("clientInfo")?.str("name") ?: "?"})")
                result(id, jobj(
                    "protocolVersion" to ver,
                    "capabilities" to jobj("tools" to jobj("listChanged" to false)),
                    "serverInfo" to jobj("name" to "jarvis", "title" to "Jarvis – telefoni im (WhatsApp, aplikacione, thirrje)", "version" to version),
                    "instructions" to INSTRUCTIONS,
                ))
            }
            "ping" -> result(id, jobj())
            "tools/list" -> result(id, jobj("tools" to host.tools()))
            "tools/call" -> {
                val name = params.str("name")
                val args = params.obj("arguments") ?: emptyMap()
                if (host.tools().none { it.str("name") == name }) {
                    return result(id, jobj("content" to jarr(jobj("type" to "text", "text" to "Gabim: mjet i panjohur: $name")), "isError" to true))
                }
                result(id, callTool(name, args))
            }
            "resources/list" -> result(id, jobj("resources" to jarr()))
            "prompts/list" -> result(id, jobj("prompts" to jarr()))
            else -> error(id, -32601, "Methode nicht unterstützt: $method")
        }
    }

    private fun callTool(name: String, args: JMap): MutableMap<String, Any?> {
        host.log("→ $name ${shortArgs(args)}")
        val r: ToolResult = try {
            toolPool.submit<ToolResult> { host.call(name, args) }.get(90, TimeUnit.SECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            ToolResult("Gabim: '$name' zgjati shumë.", isError = true)
        } catch (e: Exception) {
            val cause = (e as? java.util.concurrent.ExecutionException)?.cause ?: e
            ToolResult("Gabim te '$name': ${cause.message ?: cause.javaClass.simpleName}", isError = true)
        }
        host.log((if (r.isError) "✗ " else "✓ ") + r.text.lineSequence().firstOrNull().orEmpty().take(90))
        val content = mutableListOf<Any?>(jobj("type" to "text", "text" to r.text))
        if (r.imageB64 != null) content.add(jobj("type" to "image", "data" to r.imageB64, "mimeType" to "image/jpeg"))
        r.images.forEach { content.add(jobj("type" to "image", "data" to it, "mimeType" to "image/jpeg")) }
        return jobj("content" to content, "isError" to r.isError)
    }

    private fun shortArgs(a: JMap): String {
        if (a.isEmpty()) return ""
        return a.entries.joinToString(", ", "(", ")") { (k, v) ->
            val s = v?.toString().orEmpty()
            "$k=" + if (s.length > 40) s.take(40) + "…" else s
        }
    }
}
