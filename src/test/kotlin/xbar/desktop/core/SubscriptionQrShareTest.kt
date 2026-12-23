package xbar.desktop.core

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

class SubscriptionQrShareTest {

    @Test
    fun qrTextContainsIpPortTokenAndTimestamp() {
        val payload = SubscriptionQrShare.QrPayload("192.168.1.10", 51234, "abc123", 1700000000000L)
        assertEquals(
            "xbar-share://192.168.1.10:51234?token=abc123&ts=1700000000000",
            SubscriptionQrShare.qrText(payload),
        )
        assertEquals(64, SubscriptionQrShare.generateToken().length)
        assertNotEquals(SubscriptionQrShare.generateToken(), SubscriptionQrShare.generateToken())
    }

    @Test
    fun payloadExpiresAfterFifteenMinutes() {
        val now = 1_700_000_000_000L
        val payload = SubscriptionQrShare.QrPayload("10.0.0.2", 50000, "t", now)
        assertFalse(payload.isExpired(now))
        assertFalse(payload.isExpired(now + 15 * 60_000L))
        assertTrue(payload.isExpired(now + 15 * 60_000L + 1))
    }

    @Test
    fun onlyHttpLinksWithinLimitAreShareable() {
        assertTrue(SubscriptionQrShare.isShareableSubscription("https://example.com/sub?token=abc"))
        assertTrue(SubscriptionQrShare.isShareableSubscription("http://192.168.1.2:8080/sub"))
        assertFalse(SubscriptionQrShare.isShareableSubscription("ftp://example.com/sub"))
        assertFalse(SubscriptionQrShare.isShareableSubscription("vless://uuid@host:443"))
        assertFalse(SubscriptionQrShare.isShareableSubscription("https://"))
        assertFalse(SubscriptionQrShare.isShareableSubscription("https://example.com/" + "a".repeat(48 * 1024)))
    }

    @Test
    fun subscriptionJsonContainsOnlyUrl() {
        assertEquals(
            "{\"subscriptionUrl\":\"https://example.com/sub\"}",
            SubscriptionQrShare.generateSubscriptionJson("https://example.com/sub"),
        )
        assertNull(SubscriptionQrShare.parseRequest("{\"subscriptionUrl\":\"https://e.com\",\"extra\":1}"))
        assertNull(SubscriptionQrShare.parseRequest("not json"))
    }

    @Test
    fun receiveRejectsWrongTokenThenAcceptsValidSubscription() = runBlocking {
        val server = ServerSocket(0)
        val payload = SubscriptionQrShare.QrPayload(
            ip = "127.0.0.1",
            port = server.localPort,
            token = SubscriptionQrShare.generateToken(),
            timestamp = System.currentTimeMillis(),
        )
        val receiving = async(kotlinx.coroutines.Dispatchers.IO) {
            SubscriptionQrShare.receiveSubscription(server, payload)
        }
        try {
            Socket("127.0.0.1", payload.port).use { client ->
                client.soTimeout = 5000
                val writer = client.getOutputStream().writer(Charsets.UTF_8)
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                writer.write("{\"subscriptionUrl\":\"https://example.com/sub\",\"token\":\"wrong\"}\n")
                writer.flush()
                assertEquals(SubscriptionQrShare.RESPONSE_ERROR.trim(), reader.readLine())
            }
            Socket("127.0.0.1", payload.port).use { client ->
                client.soTimeout = 5000
                val writer = client.getOutputStream().writer(Charsets.UTF_8)
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                writer.write(
                    "{\"subscriptionUrl\":\"https://example.com/sub\",\"token\":\"" +
                        payload.token + "\"}\n",
                )
                writer.flush()
                assertEquals(SubscriptionQrShare.RESPONSE_OK.trim(), reader.readLine())
            }
            val (result, url) = receiving.await()
            assertEquals(SubscriptionQrShare.ReceiveResult.RECEIVED, result)
            assertEquals("https://example.com/sub", url)
        } finally {
            runCatching { server.close() }
        }
    }

    @Test
    fun expiredPayloadStopsServerImmediately() = runBlocking {
        val server = ServerSocket(0)
        val now = 1_700_000_000_000L
        val payload = SubscriptionQrShare.QrPayload("127.0.0.1", server.localPort, "tok", now - 16 * 60_000L)
        val (result, url) = SubscriptionQrShare.receiveSubscription(server, payload) { now }
        assertEquals(SubscriptionQrShare.ReceiveResult.EXPIRED, result)
        assertNull(url)
        server.close()
    }

    @Test
    fun oversizedWireRequestIsRejectedAtLimit() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val acceptedFuture = async(kotlinx.coroutines.Dispatchers.IO) { server.accept() }
        val clientThread = thread {
            Socket("127.0.0.1", port).use { client ->
                runCatching {
                    val bytes = ByteArray(SubscriptionQrShare.MAX_WIRE_BYTES + 100) { 'a'.code.toByte() }
                    client.getOutputStream().write(bytes)
                    client.getOutputStream().flush()
                }
            }
        }
        val accepted = acceptedFuture.await()
        try {
            assertNull(SubscriptionQrShare.readRequestLine(accepted))
        } finally {
            runCatching { accepted.close() }
            clientThread.join(3000)
            runCatching { server.close() }
        }
    }
}
