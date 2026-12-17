package ch.lirim.jarvis2

import android.app.Notification
import android.app.RemoteInput
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.MediaStore
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.KeyEvent
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

// =====================================================================================
// 1) Antworten direkt aus der Benachrichtigung – ohne die App zu öffnen (kein Pop-up nötig)
// =====================================================================================

object NotifReply {
    data class Hit(val pkg: String, val conv: String, val action: Notification.Action)

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Sucht die aktuelle Benachrichtigung dieses Chats, die eine «Antworten»-Aktion hat. */
    fun find(who: String, appHint: String?): Hit? {
        val l = NotificationListener.instance ?: return null
        val active = try { l.activeNotifications } catch (_: Exception) { null } ?: return null
        val q = norm(who)
        if (q.isEmpty()) return null
        val candidates = active.filter { sbn ->
            if (Safety.blocked(sbn.packageName)) return@filter false
            val hintOk = appHint.isNullOrBlank() || sbn.packageName.contains(appHint, true) ||
                Apps.labelFor(l, sbn.packageName).contains(appHint, true)
            hintOk && (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0)
        }.sortedByDescending { it.postTime }
        for (sbn in candidates) {
            val ex = sbn.notification.extras
            val conv = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))
                ?.toString()?.trim().orEmpty()
            val c = norm(conv)
            if (c.isEmpty()) continue
            val score = Fuzzy.score(q, c)
            if (c != q && !c.contains(q) && !q.contains(c) && score < 70) continue
            val action = sbn.notification.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: continue
            return Hit(sbn.packageName, conv, action)
        }
        return null
    }

    fun send(c: Context, hit: Hit, text: String): Boolean {
        val inputs = hit.action.remoteInputs ?: return false
        val intent = Intent()
        val results = Bundle()
        for (ri in inputs) results.putCharSequence(ri.resultKey, text)
        RemoteInput.addResultsToIntent(inputs, intent, results)
        return try {
            hit.action.actionIntent.send(c, 0, intent)
            true
        } catch (e: Exception) {
            ActionLog.add("Antwort aus Benachrichtigung fehlgeschlagen: ${e.message}")
            false
        }
    }
}

// =====================================================================================
// B) Kein doppeltes Senden: gleiche Nachricht an gleiche Person innert 10 Min. wird blockiert
// =====================================================================================

object SendGuard {
    private const val WINDOW_MS = 10 * 60_000L
    private val sent = HashMap<String, Long>()

    private fun key(to: String, text: String) = to.trim().lowercase() + "|" + text.trim().lowercase()

    /** null = darf senden; sonst Hinweis, dass genau das schon gesendet wurde. */
    fun check(to: String, text: String): String? {
        val t = synchronized(sent) { sent[key(to, text)] } ?: return null
        val ago = (SystemClock.elapsedRealtime() - t) / 1000
        if (ago * 1000 > WINDOW_MS) return null
        return "NICHT erneut gesendet: Genau diese Nachricht an «$to» wurde vor $ago Sekunden schon gesendet. " +
            "Falls Lirim sie wirklich nochmals will: mit nochmals=true aufrufen."
    }

    fun mark(to: String, text: String) = synchronized(sent) {
        sent[key(to, text)] = SystemClock.elapsedRealtime()
        sent.entries.removeAll { SystemClock.elapsedRealtime() - it.value > WINDOW_MS }
    }
}

// =====================================================================================
// 4) Handy-Funktionen: Status, Lautstärke, Musik, Handy klingeln lassen, Taschenlampe
// =====================================================================================

object PhoneControl {

    fun status(c: Context): String {
        val bm = c.getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = bm.isCharging
        val am = c.getSystemService(AudioManager::class.java)
        fun vol(s: Int) = (am.getStreamVolume(s) * 100 / am.getStreamMaxVolume(s).coerceAtLeast(1))
        val mode = when (am.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "lautlos"; AudioManager.RINGER_MODE_VIBRATE -> "Vibration"; else -> "Ton an" }
        val net = try {
            val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "kein Internet"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "WLAN"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobilfunk"
                else -> "verbunden"
            }
        } catch (_: Exception) { "unbekannt" }
        val st = StatFs(Environment.getDataDirectory().path)
        val freeGb = st.availableBytes / 1_000_000_000.0
        val totalGb = st.totalBytes / 1_000_000_000.0
        return "Akku $pct %${if (charging) " (lädt)" else ""}. Netz: $net. Klingelmodus: $mode. " +
            "Lautstärke: Medien ${vol(AudioManager.STREAM_MUSIC)} %, Klingelton ${vol(AudioManager.STREAM_RING)} %, Wecker ${vol(AudioManager.STREAM_ALARM)} %. " +
            "Speicher: %.0f von %.0f GB frei.".format(java.util.Locale.US, freeGb, totalGb)
    }

    fun volume(c: Context, stream: String, percent: Int): String {
        val am = c.getSystemService(AudioManager::class.java)
        val s = when (stream.lowercase()) {
            "klingelton", "klingel", "ring" -> AudioManager.STREAM_RING
            "wecker", "alarm" -> AudioManager.STREAM_ALARM
            "anruf", "gespraech", "gespräch" -> AudioManager.STREAM_VOICE_CALL
            else -> AudioManager.STREAM_MUSIC
        }
        val max = am.getStreamMaxVolume(s)
        val v = (percent.coerceIn(0, 100) * max + 50) / 100
        return try {
            am.setStreamVolume(s, v, 0)
            "Lautstärke ${stream.ifBlank { "Medien" }} auf ${percent.coerceIn(0, 100)} % gestellt."
        } catch (e: SecurityException) {
            "Lautstärke nicht geändert: Bei «Nicht stören» erlaubt Android das nur mit Sonderrecht."
        }
    }

    fun media(c: Context, what: String): String {
        val code = when (what.lowercase()) {
            "pause", "stopp", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play", "abspielen", "weiter_spielen" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "weiter", "naechstes", "nächstes", "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "zurueck", "zurück", "vorheriges", "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = c.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "Musik: «$what» gesendet."
    }

    /** Lässt das Handy laut klingeln und vibrieren (auch bei lautlos), damit Lirim es findet. */
    fun ring(c: Context, seconds: Int): String {
        val secs = seconds.coerceIn(5, 60)
        Thread({
            try {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val r = RingtoneManager.getRingtone(c, uri)
                r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                r.isLooping = true
                r.play()
                val vm = c.getSystemService(VibratorManager::class.java)
                vm.defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0))
                Thread.sleep(secs * 1000L)
                r.stop()
                vm.defaultVibrator.cancel()
            } catch (e: Exception) {
                ActionLog.add("Klingeln fehlgeschlagen: ${e.message}")
            }
        }, "jarvis2-klingeln").apply { isDaemon = true }.start()
        return "Handy klingelt jetzt $secs Sekunden (Wecker-Lautstärke)."
    }

    fun torch(c: Context, on: Boolean): String = try {
        val cm = c.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: return "Keine Taschenlampe gefunden."
        cm.setTorchMode(id, on)
        "Taschenlampe ${if (on) "an" else "aus"}."
    } catch (e: Exception) {
        "Taschenlampe nicht möglich: ${e.message}"
    }
}

// =====================================================================================
// 5) Datei aus dem Internet herunterladen – nur https, nur in «Downloads/Jarvis», max. 50 MB
// =====================================================================================

object Downloader {
    private const val MAX = 50L * 1024 * 1024

    fun fetch(c: Context, url: String, wish: String?): String {
        val u = try { URL(url.trim()) } catch (_: Exception) { return "Fehler: Ungültige Adresse." }
        if (u.protocol != "https") return "Fehler: Nur sichere Adressen (https://) sind erlaubt."
        val con = (u.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 60_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Jarvis2")
        }
        val code = con.responseCode
        if (code !in 200..299) return "Fehler: Server antwortet mit $code."
        if (con.contentLengthLong > MAX) return "Fehler: Datei ist grösser als 50 MB."
        val mime = con.contentType?.substringBefore(';')?.trim().orEmpty().ifBlank { "application/octet-stream" }
        val fromUrl = u.path.substringAfterLast('/').substringBefore('?')
        var name = (wish?.takeIf { it.isNotBlank() && it != "null" } ?: fromUrl).ifBlank { "download" }
            .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(80)
        if (!name.contains('.')) {
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (ext != null) name += ".$ext"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Jarvis")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val res = c.contentResolver
        val target = res.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return "Fehler: Datei konnte nicht angelegt werden."
        var total = 0L
        try {
            con.inputStream.use { inp ->
                res.openOutputStream(target)!!.use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX) throw IllegalStateException("Datei ist grösser als 50 MB.")
                        out.write(buf, 0, n)
                    }
                }
            }
            values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
            res.update(target, values, null, null)
        } catch (e: Exception) {
            try { res.delete(target, null, null) } catch (_: Exception) {}
            return "Fehler beim Herunterladen: ${e.message}"
        }
        return "Heruntergeladen: Downloads/Jarvis/$name (${total / 1024} KB, $mime). Mit datei_teilen oder medien_lesen weiterverwenden."
    }
}

// =====================================================================================
// C) Passwort-Tresor: Jarvis erzeugt, speichert und tippt Passwörter – Claude sieht sie nie
// =====================================================================================

object Vault {
    private const val ALIAS = "jarvis2_tresor"
    private fun p(c: Context) = c.getSharedPreferences("jarvis2_tresor", Context.MODE_PRIVATE)

    data class Entry(val site: String, val user: String, val created: Long)

    fun key(site: String) = site.trim().lowercase()
        .removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore('/').trim()

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return gen.generateKey()
    }

    private fun enc(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, secretKey())
        val out = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun dec(s: String): String {
        val (iv, data) = s.split(":", limit = 2)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    /** Starkes Passwort: 16 Zeichen mit Gross-/Kleinbuchstaben, Ziffern und Sonderzeichen (ohne verwechselbare Zeichen). */
    fun generate(): String {
        val lower = "abcdefghijkmnpqrstuvwxyz"; val upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        val digits = "23456789"; val special = "!?#%+-_="
        val all = lower + upper + digits + special
        val r = SecureRandom()
        val chars = mutableListOf(lower[r.nextInt(lower.length)], upper[r.nextInt(upper.length)],
            digits[r.nextInt(digits.length)], special[r.nextInt(special.length)])
        while (chars.size < 16) chars.add(all[r.nextInt(all.length)])
        chars.shuffle(r)
        return chars.joinToString("")
    }

    fun save(c: Context, site: String, user: String, password: String) {
        p(c).edit().putString("pw:" + key(site), enc(password))
            .putString("user:" + key(site), user.trim())
            .putLong("time:" + key(site), System.currentTimeMillis()).apply()
    }

    fun password(c: Context, site: String): String? = p(c).getString("pw:" + key(site), null)?.let {
        try { dec(it) } catch (_: Exception) { null }
    }

    fun has(c: Context, site: String) = p(c).contains("pw:" + key(site))

    fun delete(c: Context, site: String) = p(c).edit().remove("pw:" + key(site)).remove("user:" + key(site)).remove("time:" + key(site)).apply()

    fun list(c: Context): List<Entry> = p(c).all.keys.filter { it.startsWith("pw:") }.map { k ->
        val s = k.removePrefix("pw:")
        Entry(s, p(c).getString("user:$s", "") ?: "", p(c).getLong("time:$s", 0))
    }.sortedBy { it.site }
}
