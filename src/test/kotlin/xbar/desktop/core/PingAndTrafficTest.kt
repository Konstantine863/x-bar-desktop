package xbar.desktop.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import xbar.desktop.model.Server
import xbar.desktop.ui.screens.formatBytes
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/**
 * Трафик и пинг без сети: разбор ответа api statsquery и форматирование для экрана.
 * Значения в ответе ядра — int64, старый grpc-gateway отдавал их base64.
 */
class PingAndTrafficTest {

    private val client = StatsClient({ _, _ -> }, { _ -> })

    @Test
    fun trafficIsSummedPerDirection() {
        val json = """{"stat":[
            {"name":"outbound>>>node-1>>>traffic>>>uplink","value":120},
            {"name":"outbound>>>node-1>>>traffic>>>downlink","value":340},
            {"name":"outbound>>>node-2>>>traffic>>>uplink","value":80}
        ]}"""
        assertEquals(200L to 340L, client.parseStats(json))
    }

    @Test
    fun directBlockAndApiCountersIgnored() {
        val json = """{"stat":[
            {"name":"outbound>>>direct>>>traffic>>>uplink","value":9999},
            {"name":"outbound>>>block>>>traffic>>>downlink","value":9999},
            {"name":"outbound>>>api>>>traffic>>>uplink","value":9999},
            {"name":"inbound>>>socks-in>>>traffic>>>uplink","value":7777},
            {"name":"outbound>>>node-1>>>traffic>>>downlink","value":11}
        ]}"""
        assertEquals(0L to 11L, client.parseStats(json))
    }

    @Test
    fun emptyStatsMeansZeroTraffic() {
        assertEquals(0L to 0L, client.parseStats("{}"))
    }

    @Test
    fun brokenJsonIsFailure() {
        assertNull(client.parseStats("<html>502 Bad Gateway</html>"))
    }

    @Test
    fun base64Int64FromOldGatewayIsDecoded() {
        val bytes = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(513L).array()
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val json = """{"stat":[{"name":"outbound>>>node-1>>>traffic>>>uplink","value":"$encoded"}]}"""
        assertEquals(513L to 0L, client.parseStats(json))
    }

    @Test
    fun byteSizesUseBinaryUnits() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("1.0 MB", formatBytes(1048576))
        assertEquals("1.0 GB", formatBytes(1073741824L))
        assertEquals("1.0 TB", formatBytes(1099511627776L))
    }

    @Test
    fun pingMethodAliasesFollowAndroidScreen() {
        assertEquals("tcp", PingService.normalizeMethod("DIRECT"))
        assertEquals("proxy-get", PingService.normalizeMethod("get"))
        assertEquals("icmp", PingService.normalizeMethod("ICMP"))
        assertEquals("tunnel", PingService.normalizeMethod("tunnel"))
        assertEquals("proxy-head", PingService.normalizeMethod("неизвестный"))
    }

    @Test
    fun groupSampleIsEvenAndLimitedToFour() {
        val servers = (1..8).map { Server(id = "n$it", name = "Node $it", address = "10.0.0.$it") }
        assertEquals(servers.take(3), PingService.sampleServers(servers.take(3)))
        val sample = PingService.sampleServers(servers)
        assertEquals(4, sample.size)
        assertEquals("n1", sample.first().id)
        assertEquals("n8", sample.last().id)
        assertEquals(sample.size, sample.distinctBy { it.id }.size)
    }

    @Test
    fun groupPingConfigRoutesEachInboundToItsNode() {
        val nodes = (1..3).map {
            Server(id = "n$it", name = "Node $it", address = "203.0.113.$it", port = 443, uuid = "u$it", tls = "tls")
        }
        val root = Json.parseToJsonElement(XrayCore.buildPingConfig(nodes, listOf(20001, 20002, 20003))).jsonObject
        val inbounds = root["inbounds"]!!.jsonArray
        assertEquals(3, inbounds.size)
        inbounds.forEachIndexed { index, element ->
            val inbound = element.jsonObject
            assertEquals("ping-in-$index", inbound["tag"]!!.jsonPrimitive.content)
            assertEquals(20001 + index, inbound["port"]!!.jsonPrimitive.int)
            assertEquals("socks", inbound["protocol"]!!.jsonPrimitive.content)
        }
        val outbounds = root["outbounds"]!!.jsonArray
        assertEquals(3, outbounds.size)
        outbounds.forEachIndexed { index, element ->
            assertEquals("ping-out-$index", element.jsonObject["tag"]!!.jsonPrimitive.content)
        }
        val rules = root["routing"]!!.jsonObject["rules"]!!.jsonArray
        assertEquals(3, rules.size)
        rules.forEachIndexed { index, element ->
            val rule = element.jsonObject
            assertEquals(listOf("ping-in-$index"), (rule["inboundTag"] as JsonArray).map { it.jsonPrimitive.content })
            assertEquals("ping-out-$index", rule["outboundTag"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun onlyProxyMethodsUseGroupXrayProbe() {
        val base = xbar.desktop.data.Settings()
        assertTrue(PingService.usesProxyProbe(base.copy(pingMethod = "proxy-head")))
        assertTrue(PingService.usesProxyProbe(base.copy(pingMethod = "get")))
        assertEquals(false, PingService.usesProxyProbe(base.copy(pingMethod = "tcp")))
        assertEquals(false, PingService.usesProxyProbe(base.copy(pingMethod = "icmp")))
        assertEquals(false, PingService.usesProxyProbe(base.copy(pingMethod = "tunnel")))
    }
}
