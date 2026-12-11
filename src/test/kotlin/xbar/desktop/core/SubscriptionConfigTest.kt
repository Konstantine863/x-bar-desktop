package xbar.desktop.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.data.Settings
import xbar.desktop.model.Managed
import xbar.desktop.model.Protocol
import xbar.desktop.model.Provider
import xbar.desktop.model.Server

/** База конфига и маршруты из параметров подписки (custom-tunnel-config, rawConfigs, per-app, exclude-*). */
class SubscriptionConfigTest {

    private val server = Server(
        name = "Германия",
        group = "Основные",
        address = "example.com",
        port = 443,
        uuid = "11111111-2222-3333-4444-555555555555",
        protocol = Protocol.VLESS,
        network = "ws",
        path = "/ws",
        sni = "example.com",
        tls = "tls",
    )

    private fun build(provider: Provider?, settings: Settings = Settings(), tun: Boolean = false): JsonObject =
        Json.parseToJsonElement(
            XrayConfig.buildConfig(listOf(server), settings, useTun = tun, provider = provider),
        ).jsonObject

    private fun rules(root: JsonObject): List<JsonObject> =
        root.getValue("routing").jsonObject.getValue("rules").jsonArray.map { it.jsonObject }

    private fun outboundTags(root: JsonObject): List<String> =
        root.getValue("outbounds").jsonArray.mapNotNull { it.jsonObject["tag"]?.jsonPrimitive?.content }

    private fun rawConfig(tag: String): String =
        """{"inbounds":[],"outbounds":[{"tag":"$tag","protocol":"freedom"}],"routing":{"rules":[]}}"""

    @Test
    fun customTunnelConfigIsUsedAsBase() {
        val provider = Provider(params = mapOf(Managed.CUSTOM_CONFIG to rawConfig("custom-out")))
        val tags = outboundTags(build(provider))
        assertTrue(tags.contains("custom-out"), "база должна прийти из custom-tunnel-config: $tags")
        assertFalse(tags.contains("proxy"), "сгенерированный конфиг не должен подмешиваться: $tags")
    }

    @Test
    fun rawConfigOfGroupIsUsedAsBase() {
        val provider = Provider(rawConfigs = mapOf("Основные" to rawConfig("raw-out")))
        val tags = outboundTags(build(provider))
        assertTrue(tags.contains("raw-out"), "база должна прийти из rawConfigs: $tags")
        assertFalse(tags.contains("proxy"))
    }

    @Test
    fun brokenCustomConfigFallsBackToGeneratedBase() {
        val provider = Provider(params = mapOf(Managed.CUSTOM_CONFIG to "not a json"))
        assertTrue(outboundTags(build(provider)).contains("proxy"))
    }

    @Test
    fun perAppFromSubscriptionIsInsertedIntoRules() {
        val provider = Provider(params = mapOf(
            Managed.PER_APP_MODE to "on",
            Managed.PER_APP_LIST to "chrome,telegram",
        ))
        val rule = rules(build(provider, Settings(perAppMode = "off"), tun = true))
            .firstOrNull { it["process"] != null }
        assertNotNull(rule)
        val keys = (rule!!.getValue("process") as JsonArray).map { it.jsonPrimitive.content }
        assertEquals(listOf("chrome", "telegram"), keys)
    }

    @Test
    fun manualPerAppChoiceOverridesSubscription() {
        val provider = Provider(params = mapOf(
            Managed.PER_APP_MODE to "on",
            Managed.PER_APP_LIST to "chrome",
        ))
        val settings = Settings(perAppMode = "on", perAppList = listOf("firefox"), perAppChosen = true)
        val rule = rules(build(provider, settings, tun = true)).firstOrNull { it["process"] != null }
        val keys = (requireNotNull(rule).getValue("process") as JsonArray).map { it.jsonPrimitive.content }
        assertEquals(listOf("firefox"), keys)
    }

    @Test
    fun excludeLocalAndExcludeRoutesBecomeDirectRule() {
        val provider = Provider(params = mapOf(
            Managed.EXCLUDE_LOCAL to "1",
            Managed.EXCLUDE_ROUTES to "192.168.50.0/24, fd00::/8, 10.9.9.9/33, мусор",
        ))
        val built = rules(build(provider, Settings(perAppMode = "off", perAppChosen = true), tun = true))
        val ipRule = built.firstOrNull { it["ip"] != null && it["outboundTag"]?.jsonPrimitive?.content == "direct" }
        assertNotNull(ipRule)
        val cidrs = (ipRule!!.getValue("ip") as JsonArray).map { it.jsonPrimitive.content }
        assertTrue(cidrs.containsAll(listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "192.168.50.0/24", "fd00::/8")), cidrs.toString())
        assertFalse(cidrs.any { it.contains("10.9.9.9") || it.contains("мусор") }, "невалидные CIDR отброшены: $cidrs")
        val geoIndex = built.indexOfFirst { rule ->
            rule["domain"]?.jsonArray?.any { it.jsonPrimitive.content == "geoip:private" } == true
        }
        assertTrue(geoIndex in 0 until built.indexOf(ipRule), "исключения идут после geoip:private")
    }

    @Test
    fun noExcludeParamsMeansNoExtraIpRule() {
        val provider = Provider(params = mapOf(Managed.PER_APP_MODE to "on", Managed.PER_APP_LIST to "chrome"))
        val built = rules(build(provider, tun = true))
        assertTrue(built.none { it["ip"] != null })
    }
}
