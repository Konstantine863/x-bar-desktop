package xbar.desktop.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Сборка run.json: порядок инъекций и ключевые поля для ядра xray. */
class ConfigBuilderTest {

    // VLESS + ws + tls — линия stable-link.
    private val vlessWs = Server(
        name = "stable-link-1",
        group = "G",
        protocol = Protocol.VLESS,
        address = "1.2.3.4",
        port = 443,
        uuid = "11111111-1111-1111-1111-111111111111",
        network = "ws",
        path = "/ws",
        host = "cdn.example",
        tls = "tls",
        sni = "cdn.example",
    )

    // VMess + tcp — линия white-link.
    private val vmessTcp = Server(
        name = "white-link-1",
        group = "G",
        protocol = Protocol.VMess,
        address = "5.6.7.8",
        port = 443,
        uuid = "22222222-2222-2222-2222-222222222222",
        alterId = 0,
        network = "tcp",
        tls = "none",
    )

    // Trojan + grpc + tls — линия cdn-link.
    private val trojanGrpc = Server(
        name = "cdn-link-1",
        group = "G",
        protocol = Protocol.Trojan,
        address = "9.9.9.9",
        port = 443,
        password = "pw",
        network = "grpc",
        serviceName = "svc",
        tls = "tls",
        sni = "t.example",
    )

    // VMess + tcp вне известных линий — попадает в balancer_other.
    private val otherNode = Server(
        name = "misc-1",
        group = "G",
        protocol = Protocol.VMess,
        address = "7.7.7.7",
        port = 443,
        uuid = "33333333-3333-3333-3333-333333333333",
    )

    private fun config(
        vararg servers: Server,
        settings: Settings = Settings(),
        useTun: Boolean = false,
        user: String = "",
        pass: String = "",
    ): JsonObject = Json.parseToJsonElement(
        XrayConfig.buildConfig(servers.toList(), settings, useTun, user, pass)
    ).jsonObject

    private fun JsonObject.inbounds(): JsonArray = this["inbounds"]!!.jsonArray
    private fun JsonObject.outbounds(): JsonArray = this["outbounds"]!!.jsonArray

    private fun JsonArray.byTag(tag: String): JsonObject = first {
        (it as JsonObject)["tag"]?.jsonPrimitive?.content == tag
    } as JsonObject

    private fun JsonArray.tags(): List<String> = map { it.jsonObject["tag"]!!.jsonPrimitive.content }

    @Test
    fun statsAndApiInboundPresent() {
        val root = config(vlessWs)
        assertTrue(root["stats"] is JsonObject, "блок stats{} нужен для счётчиков")
        val api = root.inbounds().byTag("api")
        assertEquals("dokodemo-door", api["protocol"]!!.jsonPrimitive.content)
        assertEquals("127.0.0.1", api["listen"]!!.jsonPrimitive.content)
        assertEquals(10085, api["port"]!!.jsonPrimitive.int)
        assertEquals("127.0.0.1", api["settings"]!!.jsonObject["address"]!!.jsonPrimitive.content)
        val section = root["api"]!!.jsonObject
        assertEquals("api", section["tag"]!!.jsonPrimitive.content)
        assertEquals(listOf("StatsService"), section["services"]!!.jsonArray.map { it.jsonPrimitive.content })
        // правило api первым в routing.rules
        val rule = root["routing"]!!.jsonObject["rules"]!!.jsonArray.first().jsonObject
        assertEquals(listOf("api"), rule["inboundTag"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("api", rule["outboundTag"]!!.jsonPrimitive.content)
    }

    @Test
    fun muxQuicModesMapToXrayValues() {
        val expected = mapOf("accept" to "allow", "reject" to "reject", "skip" to "skip")
        for ((input, xrayValue) in expected) {
            val mux = config(vlessWs, settings = Settings(muxQuic = input)).outbounds()
                .byTag("proxy")["mux"]!!.jsonObject
            assertEquals(true, mux["enabled"]!!.jsonPrimitive.boolean, "mux-quic=$input")
            assertEquals(8, mux["concurrency"]!!.jsonPrimitive.int, "mux-quic=$input")
            assertEquals(8, mux["xudpConcurrency"]!!.jsonPrimitive.int, "mux-quic=$input")
            assertEquals(xrayValue, mux["xudpProxyUDP443"]!!.jsonPrimitive.content, "mux-quic=$input")
        }
        val off = config(vlessWs, settings = Settings(mux = false)).outbounds().byTag("proxy")
        assertNull(off["mux"], "выключенный mux не добавляет блок")
    }

    @Test
    fun fragmentOutboundAndDialerProxy() {
        val root = config(vlessWs, settings = Settings(fragment = true))
        val fragment = root.outbounds().byTag("fragment")
        assertEquals("freedom", fragment["protocol"]!!.jsonPrimitive.content)
        val params = fragment["settings"]!!.jsonObject["fragment"]!!.jsonObject
        assertEquals("tlshello", params["packets"]!!.jsonPrimitive.content)
        val sockopt = root.outbounds().byTag("proxy")["streamSettings"]!!.jsonObject["sockopt"]!!.jsonObject
        assertEquals("fragment", sockopt["dialerProxy"]!!.jsonPrimitive.content)
    }

    @Test
    fun sniffingRouteOnly() {
        val sniff = config(vlessWs).inbounds().byTag("socks-in")["sniffing"]!!.jsonObject
        assertEquals(true, sniff["enabled"]!!.jsonPrimitive.boolean)
        assertEquals(true, sniff["routeOnly"]!!.jsonPrimitive.boolean)
        assertEquals(
            listOf("http", "tls", "quic"),
            sniff["destOverride"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        val off = config(vlessWs, settings = Settings(sniffing = false)).inbounds().byTag("socks-in")
        assertNull(off["sniffing"])
    }

    @Test
    fun groupConfigBuildsCascadeBalancers() {
        val root = config(vlessWs, vmessTcp, trojanGrpc, otherNode)
        val tags = root.outbounds().tags()
        assertTrue(tags.containsAll(listOf("node-0", "node-1", "node-2", "node-3")), "узлы: $tags")
        val balancers = root["routing"]!!.jsonObject["balancers"]!!.jsonArray.map { it.jsonObject }
        val byTag = balancers.associateBy { it["tag"]!!.jsonPrimitive.content }
        assertEquals("leastPing", byTag.getValue("balancer_stable")["strategy"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("balancer_white", byTag.getValue("balancer_stable")["fallbackTag"]!!.jsonPrimitive.content)
        assertEquals("balancer_cdn", byTag.getValue("balancer_white")["fallbackTag"]!!.jsonPrimitive.content)
        assertEquals("balancer_other", byTag.getValue("balancer_cdn")["fallbackTag"]!!.jsonPrimitive.content)
        assertEquals("block", byTag.getValue("balancer_other")["fallbackTag"]!!.jsonPrimitive.content)
        assertEquals(
            listOf("node-0"),
            byTag.getValue("balancer_stable")["selector"]!!.jsonArray.map { it.jsonPrimitive.content }
        )
        val observatory = root["burstObservatory"]!!.jsonObject
        assertEquals(4, observatory["subjectSelector"]!!.jsonArray.size)
        val ping = observatory["pingConfig"]!!.jsonObject
        assertEquals("180s", ping["interval"]!!.jsonPrimitive.content)
        assertEquals("5s", ping["timeout"]!!.jsonPrimitive.content)
        val rule = root["routing"]!!.jsonObject["rules"]!!.jsonArray
            .map { it.jsonObject }
            .first { it["balancerTag"] != null }
        assertEquals(1, rule["inboundTag"]!!.jsonArray.size)
        assertEquals("balancer_stable", rule["balancerTag"]!!.jsonPrimitive.content)
    }

    @Test
    fun tunInboundWhenUseTun() {
        val root = config(vlessWs, useTun = true)
        val tun = root.inbounds().byTag("tun")
        assertEquals("tun", tun["protocol"]!!.jsonPrimitive.content)
        val s = tun["settings"]!!.jsonObject
        assertEquals("X-BAR", s["name"]!!.jsonPrimitive.content)
        assertEquals(8500, s["mtu"]!!.jsonPrimitive.int)
        assertEquals(listOf("10.1.10.1/30"), s["gateway"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("0.0.0.0/0"), s["autoSystemRoutingTable"]!!.jsonArray.map { it.jsonPrimitive.content })
        val dns = s["dns"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("1.1.1.1", dns.first())
        // api-аутбаунд добавляется после tun-блоков, поэтому проверяем по тегу
        assertEquals("freedom", root.outbounds().byTag("direct")["protocol"]!!.jsonPrimitive.content)
        assertEquals("blackhole", root.outbounds().byTag("block")["protocol"]!!.jsonPrimitive.content)
        val privateRule = root["routing"]!!.jsonObject["rules"]!!.jsonArray.map { it.jsonObject }
            .first { it["outboundTag"]?.jsonPrimitive?.content == "direct" }
        assertEquals(listOf("geoip:private"), privateRule["domain"]!!.jsonArray.map { it.jsonPrimitive.content })
        // без TUN инбаунда нет
        val plain = config(vlessWs).inbounds()
        assertTrue(plain.none { (it as JsonObject)["tag"]?.jsonPrimitive?.content == "tun" })
    }

    @Test
    fun socksInboundAuth() {
        val socks = config(vlessWs).inbounds().byTag("socks-in")
        assertEquals("127.0.0.1", socks["listen"]!!.jsonPrimitive.content)
        assertEquals(10808, socks["port"]!!.jsonPrimitive.int)
        val settings = socks["settings"]!!.jsonObject
        assertEquals("noauth", settings["auth"]!!.jsonPrimitive.content)
        assertEquals(true, settings["udp"]!!.jsonPrimitive.boolean)

        val authSettings = Settings(socksAuth = true, socksUser = "u", socksPassword = "p")
        val auth = config(vlessWs, settings = authSettings).inbounds().byTag("socks-in")["settings"]!!.jsonObject
        assertEquals("password", auth["auth"]!!.jsonPrimitive.content)
        val account = auth["accounts"]!!.jsonArray.single().jsonObject
        assertEquals("u", account["user"]!!.jsonPrimitive.content)
        assertEquals("p", account["pass"]!!.jsonPrimitive.content)

        // порт из настроек и явные логин-пароль из UI важнее настроек
        val custom = config(vlessWs, settings = Settings(socksPort = 10888), user = "x", pass = "y")
        val inbound = custom.inbounds().byTag("socks-in")
        assertEquals(10888, inbound["port"]!!.jsonPrimitive.int)
        assertEquals("x", inbound["settings"]!!.jsonObject["accounts"]!!.jsonArray.single().jsonObject["user"]!!.jsonPrimitive.content)
    }
}
