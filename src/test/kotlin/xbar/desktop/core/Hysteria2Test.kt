package xbar.desktop.core

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

class Hysteria2Test {

    @Test
    fun parsesHysteriaUri() = runBlocking {
        val link = "hysteria2://secret@hy.example.com:8443?sni=hy.example.com&insecure=1" +
            "&obfs=salamander&obfs-password=mask#Швеция"
        val server = SubscriptionManager().parseText(link).single()
        assertEquals(Protocol.Hysteria2, server.protocol)
        assertEquals("hy.example.com", server.address)
        assertEquals(8443, server.port)
        assertEquals("secret", server.password)
        assertEquals("hysteria", server.network)
        assertEquals("tls", server.tls)
        assertEquals("hy.example.com", server.sni)
        assertTrue(server.allowInsecure)
        assertEquals("salamander", server.obfs)
        assertEquals("mask", server.obfsPassword)
    }

    @Test
    fun parsesVlessTypeHysteria() = runBlocking {
        val link = "vless://11111111-2222-3333-4444-555555555555@hy.example.com:443?type=hysteria" +
            "&security=tls&sni=hy.example.com#Панель"
        val server = SubscriptionManager().parseText(link).single()
        assertEquals(Protocol.Hysteria2, server.protocol)
        assertEquals("11111111-2222-3333-4444-555555555555", server.password)
        assertEquals("tls", server.tls)
    }

    @Test
    fun readsHysteriaFromJsonConfig() {
        val config = """
            {"outbounds":[{"tag":"hy-node","protocol":"hysteria","settings":{"version":2,
              "address":"hy.example.com","port":8443},
              "streamSettings":{"network":"hysteria","security":"tls",
                "tlsSettings":{"serverName":"hy.example.com"},
                "hysteriaSettings":{"version":2,"auth":"secret"},
                "finalmask":{"udp":[{"type":"salamander","settings":{"password":"mask"}}]}}}]}
        """.trimIndent()
        val (servers, _) = SubscriptionManager().parseJsonConfigs("[" + config + "]")
        val server = servers.single()
        assertEquals(Protocol.Hysteria2, server.protocol)
        assertEquals("secret", server.password)
        assertEquals("mask", server.obfsPassword)
        assertEquals("hysteria", server.network)
    }

    @Test
    fun buildsHysteriaOutboundAndStream() {
        val server = Server(
            protocol = Protocol.Hysteria2,
            address = "hy.example.com",
            port = 8443,
            password = "secret",
            network = "hysteria",
            tls = "tls",
            sni = "hy.example.com",
            alpn = "h3",
            obfs = "salamander",
            obfsPassword = "mask",
        )
        val root = Json.parseToJsonElement(XrayCore.buildConfig(server)).jsonObject
        val outbound = root["outbounds"]!!.jsonArray
            .map { it.jsonObject }
            .first { it["protocol"]?.jsonPrimitive?.content == "hysteria" }
        assertEquals("hy.example.com", outbound["settings"]!!.jsonObject["address"]!!.jsonPrimitive.content)
        val stream = outbound["streamSettings"]!!.jsonObject
        assertEquals("hysteria", stream["network"]!!.jsonPrimitive.content)
        assertEquals("secret", stream["hysteriaSettings"]!!.jsonObject["auth"]!!.jsonPrimitive.content)
        val mask = stream["finalmask"]!!.jsonObject["udp"]!!.jsonArray.single().jsonObject
        assertEquals("salamander", mask["type"]!!.jsonPrimitive.content)
    }
}
