package xbar.desktop.cli

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess

class CliConnectTest {

    @AfterEach
    fun tearDown() = Platforms.resetForTests()

    @Test
    fun missingServerExitsOne() {
        linuxPlatform()
        saveProfile(sampleProfile())

        val result = runCli(listOf("connect", "99"))

        assertEquals(1, result.code)
        assertTrue(result.err.contains("Сервер не найден"))
        assertTrue(result.err.contains("x-bar cli list"))
    }

    @Test
    fun tunWithoutAccessExitsOneWithReason() {
        val platform = linuxPlatform()
        platform.tun = TunAccess.Missing(listOf("pkexec", "x-bar"), "нет прав на TUN")
        saveProfile(sampleProfile(useTun = true))

        val result = runCli(listOf("connect", "1"))

        assertEquals(1, result.code)
        assertTrue(result.err.contains("нет прав на TUN"))
        assertTrue(result.err.contains("Включите режим Прокси в настройках или выдайте права TUN"))
    }

    @Test
    @Timeout(10)
    fun missingCoreExitsOneWithoutBlocking() {
        linuxPlatform()
        saveProfile(sampleProfile())

        val result = runCli(listOf("connect", "1"))

        assertEquals(1, result.code, result.err)
        assertTrue(result.err.contains("Ядро не найдено"))
    }
}
