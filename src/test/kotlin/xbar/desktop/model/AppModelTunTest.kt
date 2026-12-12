package xbar.desktop.model

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess

/** T041/T044: подключение в режиме TUN спрашивает права у Platform и не подменяет режим молча. */
class AppModelTunTest {

    private fun server() = Server(
        id = "s1",
        name = "n",
        address = "example.com",
        providerId = "",
        uuid = "11111111-2222-3333-4444-555555555555",
    )

    private fun model(useTun: Boolean) = AppModel(
        Profile(
            servers = listOf(server()),
            lastServerId = "s1",
            settings = Settings(useTun = useTun),
        ),
    )

    @Test
    fun unsupportedTunStopsWithReasonAndKeepsMode() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Unsupported("нет /dev/net/tun")
        Platforms.overrideForTests(fake)
        try {
            val model = model(useTun = true)
            runBlocking { model.connectInternal(server()) }

            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(model.errorMessage.orEmpty().contains("нет /dev/net/tun"), model.errorMessage.orEmpty())
            assertTrue(model.settings.useTun, "режим TUN не должен меняться при ошибке")
            assertTrue(fake.proxyCalls.isEmpty(), "прокси не включается до проверки TUN: " + fake.proxyCalls)
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun missingTunStopsWithReason() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Missing(listOf("pkexec"), "нет capabilities cap_net_admin,cap_net_raw")
        Platforms.overrideForTests(fake)
        try {
            val model = model(useTun = true)
            runBlocking { model.connectInternal(server()) }

            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(model.errorMessage.orEmpty().contains("нет capabilities"), model.errorMessage.orEmpty())
            assertTrue(model.settings.useTun)
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun grantedTunPassesPermissionCheck() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Granted
        Platforms.overrideForTests(fake)
        try {
            val model = model(useTun = true)
            assertFalse(model.tunNeedsElevation)
            runBlocking { model.connectInternal(server()) }

            // Права есть: проверка TUN пропущена, дальше отказ уже из-за отсутствующего ядра.
            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(model.errorMessage.orEmpty().contains("Ядро не найдено"), model.errorMessage.orEmpty())
            assertFalse(model.errorMessage.orEmpty().contains("TUN"), model.errorMessage.orEmpty())
            assertTrue(fake.proxyCalls.isEmpty(), "прокси не включается без ядра: " + fake.proxyCalls)
        } finally {
            Platforms.resetForTests()
        }
    }
}
