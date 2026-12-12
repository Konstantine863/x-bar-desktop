package xbar.desktop.cli

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.data.Profile
import xbar.desktop.model.Provider
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server
import xbar.desktop.platform.Platforms

class CliListTest {

    @AfterEach
    fun tearDown() = Platforms.resetForTests()

    @Test
    fun listShowsGlobalNumbersGroupsAndNoSecrets() {
        linuxPlatform()
        val provider = Provider(id = "p1", title = "BAR-COM")
        val servers = listOf(
            Server(
                name = "Основные подключения",
                group = "ОСНОВНЫЕ",
                providerId = "p1",
                protocol = Protocol.VLESS,
                address = "example.com",
                port = 443,
                uuid = "secret-uuid-1",
                password = "secret-pass-1",
            ),
            Server(
                name = "Резерв",
                group = "ОСНОВНЫЕ",
                providerId = "p1",
                protocol = Protocol.VLESS,
                address = "example.org",
                port = 443,
                uuid = "secret-uuid-2",
                password = "secret-pass-2",
            ),
        )
        saveProfile(Profile(providers = listOf(provider), servers = servers))

        val result = runCli(listOf("list"))

        assertEquals(0, result.code)
        assertTrue(result.out.contains("Провайдеры: 1, узлов: 2"))
        assertTrue(result.out.contains("1. BAR-COM — 2 узла"))
        assertTrue(result.out.contains("   [1] ОСНОВНЫЕ · Основные подключения · VLESS · example.com:443"))
        assertTrue(result.out.contains("   [2] ОСНОВНЫЕ · Резерв · VLESS · example.org:443"))
        assertFalse(result.out.contains("secret-uuid"))
        assertFalse(result.out.contains("secret-pass"))
    }

    @Test
    fun listEmptyProfileSaysNoServers() {
        linuxPlatform()
        saveProfile(Profile())

        val result = runCli(listOf("list"))

        assertEquals(0, result.code)
        assertTrue(result.out.contains("Серверов нет."))
    }

    @Test
    fun listIncludesServersWithoutProviderAndConnectFindsThem() {
        linuxPlatform()
        val provider = Provider(id = "p1", title = "BAR-COM")
        val providerServer = Server(
            name = "Провайдерский",
            group = "G",
            providerId = "p1",
            protocol = Protocol.VLESS,
            address = "provider.example",
            port = 443,
        )
        val manualServer = Server(
            name = "Ручной",
            providerId = "",
            protocol = Protocol.VLESS,
            address = "manual.example",
            port = 443,
        )
        saveProfile(Profile(providers = listOf(provider), servers = listOf(providerServer, manualServer)))

        val listed = runCli(listOf("list"))

        assertEquals(0, listed.code)
        assertTrue(listed.out.contains("Провайдеры: 1, узлов: 2"))
        assertTrue(listed.out.contains("[1] G · Провайдерский · VLESS · provider.example:443"))
        assertTrue(listed.out.contains("Без провайдера — 1 узел"))
        assertTrue(listed.out.contains("[2] — · Ручной · VLESS · manual.example:443"))

        val connected = runCli(listOf("connect", "2"))

        assertEquals(1, connected.code)
        assertFalse(connected.err.contains("Сервер не найден"))
        assertTrue(connected.err.contains("Ядро не найдено"))
    }

    @Test
    fun blankGroupAndNameBecomeDashes() {
        linuxPlatform()
        val provider = Provider(id = "p1", title = "")
        val server = Server(group = "", name = "", providerId = "p1", protocol = Protocol.VLESS, address = "example.com", port = 443)
        saveProfile(Profile(providers = listOf(provider), servers = listOf(server)))

        val result = runCli(listOf("list"))

        assertEquals(0, result.code)
        assertTrue(result.out.contains("1. — — 1 узел"))
        assertTrue(result.out.contains("[1] — · — · VLESS · example.com:443"))
    }
}
