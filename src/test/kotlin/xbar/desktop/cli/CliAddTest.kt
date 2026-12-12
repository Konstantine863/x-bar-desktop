package xbar.desktop.cli

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.data.Paths
import xbar.desktop.data.Profiles
import xbar.desktop.platform.Platforms
import java.net.InetSocketAddress
import java.util.Base64

class CliAddTest {

    private var server: HttpServer? = null

    @AfterEach
    fun tearDown() {
        server?.stop(0)
        server = null
        Platforms.resetForTests()
    }

    /** Локальная подписка: base64 от списка VLESS-ссылок и заголовок profile-title. */
    private fun startSubscription(links: String): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val body = Base64.getEncoder().encode(links.toByteArray(Charsets.UTF_8))
        http.createContext("/sub") { exchange ->
            exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
            exchange.responseHeaders.add("profile-title", "BAR-COM")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        http.start()
        server = http
        return "http://127.0.0.1:" + http.address.port + "/sub"
    }

    @Test
    fun addSavesProviderAndSecondAddAppends() {
        linuxPlatform()
        val url = startSubscription(
            """
            vless://secret-uuid-1@example.com:443?type=tcp#Основные подключения
            vless://secret-uuid-2@example.org:443?type=tcp#Резерв
            """.trimIndent()
        )

        val first = runCli(listOf("add", url))

        assertEquals(0, first.code, first.err)
        assertTrue(first.out.contains("Провайдер: BAR-COM, узлов: 2"))
        val saved = Profiles.load(Paths.settingsFile)
        assertEquals(1, saved.providers.size)
        assertEquals("BAR-COM", saved.providers.single().title)
        assertEquals(2, saved.servers.size)
        assertEquals(saved.providers.single().id, saved.selectedProvider)
        assertTrue(saved.servers.all { it.providerId == saved.providers.single().id })

        val second = runCli(listOf("add", url))

        assertEquals(0, second.code, second.err)
        val both = Profiles.load(Paths.settingsFile)
        assertEquals(2, both.providers.size)
        assertEquals(4, both.servers.size)
        assertNotEquals(both.providers[0].id, both.providers[1].id)
        assertEquals(2, both.providers.map { it.id }.toSet().size)
        assertEquals(2, both.servers.map { it.providerId }.toSet().size)
    }
}
