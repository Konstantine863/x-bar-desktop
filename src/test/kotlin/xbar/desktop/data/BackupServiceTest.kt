package xbar.desktop.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.model.Protocol
import xbar.desktop.model.Provider
import xbar.desktop.model.Server

/** Резервная копия: формат barcom-backup.json, версия 1 и перенос настроек без потерь. */
class BackupServiceTest {

    private val profile = Profile(
        providers = listOf(Provider(id = "p1", url = "https://example.test/sub", title = "Bar-Com")),
        servers = listOf(
            Server(
                id = "s1",
                name = "Test",
                group = "Основные",
                providerId = "p1",
                protocol = Protocol.VLESS,
                address = "example.test",
                port = 443,
                uuid = "00000000-0000-4000-8000-000000000000",
                network = "ws",
                path = "/ws",
                tls = "tls",
            )
        ),
        settings = Settings(
            theme = "Кибер",
            darkTheme = false,
            fontScale = 1.15f,
            socksPort = 1081,
            muxQuic = "accept",
            autoUpdateMinutes = 60,
        ),
    )

    @Test
    fun exportImportKeepsProvidersServersAndSettings() {
        val (restored, result) = BackupManager.import(BackupManager.export(profile))

        assertEquals(1, result.providers)
        assertEquals(1, result.servers)
        assertEquals("Bar-Com", restored.providers.single().title)
        assertEquals("example.test", restored.servers.single().address)
        assertEquals("/ws", restored.servers.single().path)
        assertEquals("Кибер", restored.settings.theme)
        assertEquals(false, restored.settings.darkTheme)
        assertEquals(1.15f, restored.settings.fontScale)
        assertEquals(1081, restored.settings.socksPort)
        assertEquals("accept", restored.settings.muxQuic)
        assertEquals(60, restored.settings.autoUpdateMinutes)
    }

    @Test
    fun exportContainsVersionAndTimestamp() {
        val json = BackupManager.export(profile)
        assertTrue(json.contains("\"version\": 1"), json.take(120))
        assertTrue(json.contains("\"exportedAt\""), json.take(200))
    }

    @Test
    fun foreignVersionIsRejected() {
        val json = """{"version":2,"providers":[],"servers":[],"settings":{}}"""
        val error = assertThrows(IllegalArgumentException::class.java) { BackupManager.import(json) }
        assertTrue(error.message!!.contains("Неподдерживаемая версия резервной копии"))
    }

    @Test
    fun brokenFileGivesUserFacingMessage() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            BackupManager.import("не json")
        }
        assertTrue(error.message!!.startsWith("Не удалось прочитать файл резервной копии"))
    }

    @Test
    fun brokenValuesFallBackToDefaults() {
        val json = """{"version":1,"providers":[],"servers":[],"settings":{"socks_port":"999999","mux_quic":"nonsense"}}"""
        val (restored, _) = BackupManager.import(json)
        assertEquals(65535, restored.settings.socksPort)
        assertEquals("skip", restored.settings.muxQuic)
    }
}
