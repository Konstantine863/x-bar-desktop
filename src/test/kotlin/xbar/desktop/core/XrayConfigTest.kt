package xbar.desktop.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

class XrayConfigTest {

    private val server = Server(
        name = "Германия",
        address = "example.com",
        port = 443,
        uuid = "11111111-2222-3333-4444-555555555555",
        protocol = Protocol.VLESS,
        network = "ws",
        path = "/ws",
        sni = "example.com",
        tls = "tls",
    )

    @Test
    fun buildsSingleServerConfigWithStatsApi() {
        val json = XrayConfig.buildConfig(listOf(server), Settings(), useTun = false)
        val root = Json.parseToJsonElement(json).jsonObject
        val protocols = root.getValue("outbounds").jsonArray.map { it.jsonObject.getValue("protocol").jsonPrimitive.content }
        assertTrue(protocols.contains("vless"), "нет vless-outbound: " + protocols)
        assertTrue(json.contains("\"api\""), "нет api-инбаунда статистики")
        assertTrue(json.contains("10085"), "нет порта статистики")
    }

    @Test
    fun buildsGroupConfigWithBalancer() {
        val second = server.copy(name = "Польша", address = "pl.example.com")
        val json = XrayConfig.buildConfig(listOf(server, second), Settings(), useTun = false)
        assertTrue(json.contains("balancer"), "группа должна давать balancer")
        assertTrue(json.contains("pl.example.com"), "второй узел потерян")
    }
}