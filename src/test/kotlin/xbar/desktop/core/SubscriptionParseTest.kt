package xbar.desktop.core

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import xbar.desktop.model.Protocol
import java.util.Base64

class SubscriptionParseTest {

    private val vless = "vless://11111111-2222-3333-4444-555555555555@example.com:443?type=ws&security=tls&path=%2Fws&sni=example.com#Германия"

    @Test
    fun parsesBase64Subscription() = runBlocking {
        val body = Base64.getEncoder().encodeToString(vless.toByteArray(Charsets.UTF_8))
        val servers = SubscriptionManager().parseText(body)
        assertEquals(1, servers.size)
        val server = servers.single()
        assertEquals("example.com", server.address)
        assertEquals(443, server.port)
        assertEquals(Protocol.VLESS, server.protocol)
        assertEquals("11111111-2222-3333-4444-555555555555", server.uuid)
    }

    @Test
    fun parsesPlainUriList() = runBlocking {
        val servers = SubscriptionManager().parseText(vless + "\n" + vless.replace("Германия", "Польша").replace("example.com", "pl.example.com"))
        assertEquals(2, servers.size)
        assertEquals(listOf("example.com", "pl.example.com"), servers.map { it.address })
    }
}