package xbar.desktop.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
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
}
