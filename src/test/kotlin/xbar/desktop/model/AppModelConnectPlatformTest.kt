package xbar.desktop.model

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess

/** T016: подключение спрашивает права TUN и пути у Platform, а не у Windows-кода. */
class AppModelConnectPlatformTest {

    private fun server() = Server(
        id = "s1",
        name = "n",
        address = "example.com",
        providerId = "",
        uuid = "11111111-2222-3333-4444-555555555555",
    )

    @Test
    fun tunWithoutRightsStopsWithReason() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Missing(listOf("pkexec"), "Нет прав администратора")
        Platforms.overrideForTests(fake)
        try {
            val model = AppModel(
                Profile(
                    servers = listOf(server()),
                    lastServerId = "s1",
                    settings = Settings(useTun = true),
                ),
            )
            runBlocking { model.connectInternal(server()) }

            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(
                model.errorMessage.orEmpty().contains("Нет прав администратора"),
                model.errorMessage.orEmpty(),
            )
            assertTrue(fake.proxyCalls.isEmpty(), "прокси не включается до старта ядра: " + fake.proxyCalls)
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun missingCoreStopsBeforeProxy() {
        val fake = FakePlatform(coreExecutable = Files.createTempDirectory("xbar-nocore").resolve("xray"))
        Platforms.overrideForTests(fake)
        try {
            val model = AppModel(
                Profile(
                    servers = listOf(server()),
                    lastServerId = "s1",
                    settings = Settings(useTun = false, systemProxy = true),
                ),
            )
            runBlocking { model.connectInternal(server()) }

            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(model.errorMessage.orEmpty().contains("не найдено"), model.errorMessage.orEmpty())
            assertTrue(fake.proxyCalls.isEmpty(), "прокси не включается без ядра: " + fake.proxyCalls)
        } finally {
            Platforms.resetForTests()
        }
    }
}
