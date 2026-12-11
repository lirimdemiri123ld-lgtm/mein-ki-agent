package ch.lirim.jarvisgruja

import ch.lirim.jarvisgruja.TunnelRules.Alert
import ch.lirim.jarvisgruja.TunnelRules.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TunnelRulesTest {
    private fun at(h: Int, m: Int) = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 8, h, m, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun onlyJarvisCountsAsOk() {
        assertEquals(State.OK, TunnelRules.classify(200, "Jarvis punon"))
        assertEquals(State.AUS, TunnelRules.classify(404, "The endpoint is offline. (ERR_NGROK_3200)"))
        assertEquals(State.AUS, TunnelRules.classify(200, "<html>Visit Site</html>"))
    }

    @Test fun warnsOnSecondFailureAndInTheEvening() {
        assertEquals(Alert.KEINE, TunnelRules.alert(State.AUS, 1, false))
        assertEquals(Alert.KEINE, TunnelRules.alert(State.AUS, 1, true))
        assertEquals(Alert.TUNNEL_AUS, TunnelRules.alert(State.AUS, 2, false))
        assertEquals(Alert.KEINE, TunnelRules.alert(State.AUS, 9, false))
        assertEquals(Alert.TUNNEL_AUS, TunnelRules.alert(State.AUS, 9, true))
        assertEquals(Alert.KEINE, TunnelRules.alert(State.OFFLINE, 0, false))
        assertEquals(Alert.KEIN_INTERNET, TunnelRules.alert(State.OFFLINE, 0, true))
        assertEquals(Alert.KEINE, TunnelRules.alert(State.OK, 0, true))
    }

    @Test fun nextCheckHitsTheEvening() {
        assertEquals(at(12, 30), TunnelRules.nextCheck(at(12, 0), 0))
        assertEquals(at(12, 5), TunnelRules.nextCheck(at(12, 0), 1))
        assertEquals(at(21, 0), TunnelRules.nextCheck(at(20, 45), 0))
        assertEquals(at(21, 30), TunnelRules.nextCheck(at(21, 0), 0))
    }

    @Test fun chatLink() {
        assertTrue(TunnelRules.validChatLink("https://claude.ai/chat/1234-abcd"))
        assertFalse(TunnelRules.validChatLink("https://claude.ai/share/1234-abcd"))
        assertFalse(TunnelRules.validChatLink("https://example.com/chat/1"))
    }

    @Test fun quietAtNight() {
        assertTrue(TunnelRules.quiet(23)); assertTrue(TunnelRules.quiet(6))
        assertFalse(TunnelRules.quiet(21)); assertFalse(TunnelRules.quiet(7))
    }

    @Test fun commandUsesFixedNgrokAddressOnly() {
        assertEquals("termux-wake-lock; SSL_CERT_FILE=\$PREFIX/etc/tls/cert.pem termux-chroot ngrok http 8765 --url=https://a-b.ngrok-free.dev --log=stdout",
            TunnelRules.command("https://a-b.ngrok-free.dev", 8765))
        assertFalse(TunnelRules.command("", 8765).contains("--url"))
        assertFalse(TunnelRules.command("https://x.ngrok.dev; rm -rf ~", 8765).contains("rm -rf"))
    }
}
