package xbar.desktop.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

/**
 * T024 / FR-014: systemProxy=true && useTun=false требует HTTP-inbound 127.0.0.1:10809
 * в run.json — системный прокси указывает на него; TUN-режим HTTP-inbound не добавляет.
 */
class XrayConfigHttpInboundTest {

    private fun server() = Server(
        id = "s1",
        name = "server",
        address = "example.com",
        port = 443,
        protocol = Protocol.VLESS,
        uuid = "11111111-1111-1111-1111-111111111111",
    )

    private fun build(settings: Settings, useTun: Boolean): List<JsonObject> =
        Json.parseToJsonElement(XrayConfig.buildConfig(listOf(server()), settings, useTun))
            .jsonObject["inbounds"]!!.jsonArray
            .map { it.jsonObject }

    private fun List<JsonObject>.httpInbound(): JsonObject? =
        firstOrNull { it["tag"]?.jsonPrimitive?.content == "http-in" }

    @Test
    fun systemProxyWithoutTunAddsHttpInboundOn10809() {
        val inbounds = build(Settings(systemProxy = true, httpInbound = false, useTun = false), useTun = false)
        val http = assertNotNull(inbounds.httpInbound(), "нет inbound http-in: " + inbounds.map { it["tag"] })
        assertEquals("127.0.0.1", http["listen"]?.jsonPrimitive?.content)
        assertEquals(10809, http["port"]!!.jsonPrimitive.int)
        assertEquals("http", http["protocol"]?.jsonPrimitive?.content)
    }

    @Test
    fun customHttpPortIsRespected() {
        val inbounds = build(Settings(systemProxy = true, httpPort = 18089), useTun = false)
        assertEquals(18089, assertNotNull(inbounds.httpInbound())["port"]!!.jsonPrimitive.int)
    }

    @Test
    fun noHttpInboundWithoutSystemProxy() {
        val inbounds = build(Settings(systemProxy = false, httpInbound = false, useTun = false), useTun = false)
        assertNull(inbounds.httpInbound())
    }

    @Test
    fun explicitHttpInboundWorksWithoutSystemProxy() {
        val inbounds = build(Settings(systemProxy = false, httpInbound = true), useTun = false)
        assertEquals(10809, assertNotNull(inbounds.httpInbound())["port"]!!.jsonPrimitive.int)
    }

    @Test
    fun tunModeDoesNotAddHttpInbound() {
        val inbounds = build(Settings(systemProxy = true, httpInbound = false, useTun = true), useTun = true)
        assertNull(inbounds.httpInbound(), "в TUN-режиме HTTP-inbound не нужен")
        assertTrue(
            inbounds.any { it["protocol"]?.jsonPrimitive?.content == "tun" },
            "ожидался TUN inbound: " + inbounds.map { it["protocol"] },
        )
    }

    @Test
    fun customApiPortIsWrittenToStatsInbound() {
        val inbounds = Json.parseToJsonElement(
            XrayConfig.buildConfig(listOf(server()), Settings(), useTun = false, apiPort = 10099)
        ).jsonObject["inbounds"]!!.jsonArray.map { it.jsonObject }
        val api = inbounds.firstOrNull { it["tag"]?.jsonPrimitive?.content == "api" }
        assertEquals(10099, assertNotNull(api)["port"]!!.jsonPrimitive.int)
    }
}
