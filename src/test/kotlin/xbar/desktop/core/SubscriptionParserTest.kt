package xbar.desktop.core

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.model.Managed
import xbar.desktop.model.Protocol
import xbar.desktop.ui.Strings
import java.util.Base64

/**
 * Разбор подписок без сети: только parseText и чистые функции разбора.
 * VLESS-ссылки синтетические (uuid 00000000-0000-4000-8000-000000000000).
 */
class SubscriptionParserTest {

    private val manager = SubscriptionManager()
    private val uuid = "00000000-0000-4000-8000-000000000000"

    private fun vless(host: String, port: Int, name: String, query: String = ""): String {
        val suffix = if (query.isEmpty()) "" else "?$query"
        return "vless://$uuid@$host:$port$suffix#$name"
    }

    @Test
    fun `base64 список ссылок разбирается в узлы`() {
        val lines = listOf(
            vless("a.example.com", 443, "node-1", "type=ws&security=tls&sni=a.example.com&path=%2Fws"),
            vless("b.example.com", 8443, "node-2", "type=grpc&security=reality&servicename=ya&pbk=KEY&sid=ab12")
        )
        // Без padding — как отдают панели.
        val encoded = Base64.getEncoder().withoutPadding()
            .encodeToString(lines.joinToString("\n").toByteArray(Charsets.UTF_8))

        val servers = runBlocking { manager.parseText(encoded) }

        assertEquals(2, servers.size)
        assertEquals(0, manager.skippedCount)

        val first = servers[0]
        assertEquals(Protocol.VLESS, first.protocol)
        assertEquals("node-1", first.name)
        assertEquals("a.example.com", first.address)
        assertEquals(443, first.port)
        assertEquals(uuid, first.uuid)
        assertEquals("ws", first.network)
        assertEquals("/ws", first.path)
        assertEquals("tls", first.tls)
        assertEquals("a.example.com", first.sni)

        val second = servers[1]
        assertEquals("node-2", second.name)
        assertEquals(8443, second.port)
        assertEquals("grpc", second.network)
        assertEquals("ya", second.serviceName)
        assertEquals("reality", second.tls)
        assertEquals("KEY", second.publicKey)
        assertEquals("ab12", second.shortId)

        // url-safe алфавит без padding — тоже принимается (android.util.Base64 терпим к -_).
        val urlSafe = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(vless("c.example.com", 80, "node-3").toByteArray(Charsets.UTF_8))
        val third = runBlocking { manager.parseText(urlSafe) }
        assertEquals(1, third.size)
        assertEquals("node-3", third.first().name)
    }

    @Test
    fun `json конфиг берёт только прокси-аутбаунды`() {
        val json = """
            {
              "remarks": "Panel",
              "meta": { "serverDescription": "Описание группы" },
              "outbounds": [
                {
                  "protocol": "vless",
                  "tag": "node-1",
                  "settings": {
                    "vnext": [
                      { "address": "srv.example.com", "port": 443,
                        "users": [ { "id": "$uuid", "flow": "xtls-rprx-vision" } ] }
                    ]
                  },
                  "streamSettings": {
                    "network": "ws",
                    "security": "tls",
                    "wsSettings": { "path": "/ws", "headers": { "Host": "cdn.example.com" } },
                    "tlsSettings": { "serverName": "srv.example.com", "alpn": [ "h2", "http/1.1" ] }
                  }
                },
                { "protocol": "freedom", "tag": "direct" },
                { "protocol": "blackhole", "tag": "block" },
                {
                  "protocol": "hysteria2",
                  "tag": "hy2",
                  "settings": { "servers": [ { "address": "hy.example.com", "port": 443 } ] }
                }
              ]
            }
        """.trimIndent()

        val (servers, configs) = manager.parseJsonConfigs(json)

        assertEquals(1, servers.size)
        // freedom + blackhole + hysteria2 — не прокси xray-core, отброшены.
        assertEquals(3, manager.skippedCount)
        assertTrue(configs.containsKey("Panel"))

        val server = servers[0]
        assertEquals("node-1", server.name)
        assertEquals("Panel", server.group)
        assertEquals("Описание группы", server.groupDescription)
        assertEquals(Protocol.VLESS, server.protocol)
        assertEquals("srv.example.com", server.address)
        assertEquals(443, server.port)
        assertEquals("ws", server.network)
        assertEquals("/ws", server.path)
        assertEquals("cdn.example.com", server.host)
        assertEquals("tls", server.tls)
        assertEquals("srv.example.com", server.sni)
        assertEquals("h2,http/1.1", server.alpn)
        assertEquals("xtls-rprx-vision", server.flow)
        assertNotNull(server.streamJson.takeIf { it.isNotBlank() })
    }

    @Test
    fun `метаданные тела перекрывают заголовки и несут hide-url`() {
        val headers = mapOf<String?, List<String>>(
            "profile-title" to listOf("Header title"),
            "profile-description" to listOf("Header description"),
            "subscription-userinfo" to listOf("upload=10; download=20; total=30; expire=1700000000"),
            "profile-update-interval" to listOf("12"),
            "hide-url" to listOf("0")
        )
        val body = """
            # profile-title: Body title
            # profile-hide-app-update-button: 1
            # hide-url: 1
            # просто комментарий без значения
        """.trimIndent()

        val merged = manager.extractMetadataFromBody(body)
            .over(manager.extractMetadataFromHeaders(headers))
            .toMetadata()

        assertEquals("Body title", merged.title)          // тело перекрыло заголовок
        assertEquals("Header description", merged.description) // заголовок сохранён
        assertEquals(12, merged.updateInterval)
        assertEquals(10L, merged.upload)
        assertEquals(20L, merged.download)
        assertEquals(30L, merged.total)
        assertEquals(1_700_000_000L, merged.expire)
        assertTrue(merged.hideUpdateButton)
        assertEquals("1", merged.params[Managed.HIDE_URL])

        // hide-url доезжает до провайдера: UI по нему скрывает ссылку подписки.
        val provider = merged.toProvider("https://panel.example.com/sub/token")
        assertTrue(provider.paramBool(Managed.HIDE_URL))
    }

    @Test
    fun `заглушки панели отбрасываются`() {
        val text = listOf(
            vless("0.0.0.0", 443, "stub-zero"),
            vless("127.0.0.1", 443, "stub-loop"),
            vless("good.example.com", 1, "stub-port")
        ).joinToString("\n")

        val servers = runBlocking { manager.parseText(text) }

        assertTrue(servers.isEmpty())
        assertEquals(3, manager.skippedCount)
    }

    @Test
    fun `пустой ответ даёт ноль узлов и текст нет групп`() {
        val servers = runBlocking { manager.parseText("   \n# только комментарий\n") }

        assertTrue(servers.isEmpty())
        assertEquals(0, manager.skippedCount)
        // Android-текст для этого состояния; в десктопе его показывает UI.
        assertEquals("В подписке нет групп", Strings.noGroups)
    }
}
