package xbar.desktop.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

/** FR-018: список приложений превращается в правила `process` только в режиме TUN. */
class PerAppRoutingTest {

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

    private fun rules(settings: Settings, servers: List<Server> = listOf(server), tun: Boolean = true): List<JsonObject> {
        val json = XrayConfig.buildConfig(servers, settings, useTun = tun)
        return Json.parseToJsonElement(json).jsonObject.getValue("routing").jsonObject
            .getValue("rules").jsonArray.map { it.jsonObject }
    }

    private fun processRule(rules: List<JsonObject>): JsonObject? = rules.firstOrNull { it["process"] != null }

    private fun processKeys(rule: JsonObject): List<String> =
        (rule.getValue("process") as JsonArray).map { it.jsonPrimitive.content }

    private fun directTunIndex(rules: List<JsonObject>): Int = rules.indexOfFirst { rule ->
        rule["process"] == null &&
            rule["outboundTag"]?.jsonPrimitive?.content == "direct" &&
            rule["inboundTag"]?.jsonArray?.any { it.jsonPrimitive.content == "tun" } == true
    }

    /** Правило «остальной TUN — через узел»: без process, с balancerTag. */
    private fun balancerTunIndex(rules: List<JsonObject>): Int = rules.indexOfFirst { rule ->
        rule["process"] == null && rule["balancerTag"] != null
    }

    private fun geoPrivateIndex(rules: List<JsonObject>): Int = rules.indexOfFirst { rule ->
        rule["domain"]?.jsonArray?.any { it.jsonPrimitive.content == "geoip:private" } == true
    }

    @Test
    fun onModeSendsCheckedThroughProxyAndRestDirect() {
        val settings = Settings(perAppMode = "on", perAppList = listOf("chrome", "telegram"))
        val built = rules(settings)
        val rule = requireNotNull(processRule(built))
        assertEquals(listOf("chrome", "telegram"), processKeys(rule))
        assertEquals("proxy", rule.getValue("outboundTag").jsonPrimitive.content)
        val processIndex = built.indexOf(rule)
        val directIndex = directTunIndex(built)
        assertTrue(processIndex >= 0 && directIndex > processIndex, "правило direct должно идти после process")
        val geoIndex = geoPrivateIndex(built)
        assertTrue(geoIndex in 0 until processIndex, "geoip:private должен идти до правил process")
    }

    @Test
    fun bypassModeSendsCheckedDirect() {
        val settings = Settings(perAppMode = "bypass", perAppList = listOf("chrome"))
        // Группа из двух узлов: остальной TUN идёт через балансер, и это правило видно в конфиге.
        val built = rules(settings, servers = listOf(server, server.copy(name = "Польша", address = "pl.example.com")))
        val rule = processRule(built)!!
        assertEquals("direct", rule.getValue("outboundTag").jsonPrimitive.content)
        assertEquals(-1, directTunIndex(built), "в обходе отдельного direct нет: остальное идёт через узел")
        assertTrue(balancerTunIndex(built) > built.indexOf(rule), "остальной TUN должен идти через узел")
    }

    @Test
    fun invertSwapsBranches() {
        val settings = Settings(perAppMode = "on", perAppInvert = true, perAppList = listOf("chrome"))
        val built = rules(settings)
        val rule = requireNotNull(processRule(built))
        assertEquals("direct", rule.getValue("outboundTag").jsonPrimitive.content)
        assertEquals(-1, directTunIndex(built), "при инверсии отдельного direct для остальных нет")
    }

    @Test
    fun offModeAddsNoProcessRules() {
        val settings = Settings(perAppMode = "off", perAppList = listOf("chrome"))
        assertEquals(null, processRule(rules(settings)))
    }

    @Test
    fun proxyModeKeepsListButAddsNoProcessRules() {
        val settings = Settings(perAppMode = "on", perAppList = listOf("chrome"))
        val built = rules(settings, tun = false)
        assertEquals(null, processRule(built))
    }

    @Test
    fun groupUsesBalancerTag() {
        val second = server.copy(name = "Польша", address = "pl.example.com")
        val settings = Settings(perAppMode = "on", perAppList = listOf("chrome"))
        val rule = processRule(rules(settings, servers = listOf(server, second)))!!
        val balancer = rule["balancerTag"]?.jsonPrimitive?.content
        assertNotNull(balancer, "для группы правило должно идти в balancerTag")
        assertEquals(null, rule["outboundTag"])
    }

    @Test
    fun onModeWithEmptyListSendsAllTunDirect() {
        val rules = rules(Settings(perAppMode = "on"))
        assertEquals(null, processRule(rules))
        assertEquals("direct", rules[directTunIndex(rules)].getValue("outboundTag").jsonPrimitive.content)
    }
}
