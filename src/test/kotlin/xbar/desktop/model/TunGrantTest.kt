package xbar.desktop.model

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.InstanceLock
import xbar.desktop.data.Paths
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult

/** T041: после GRANTED (Linux pkexec) блокировка экземпляра возвращается, приложение не выходит. */
class TunGrantTest {

    private fun server() = Server(
        id = "s1",
        name = "n",
        address = "example.com",
        providerId = "",
        uuid = "11111111-2222-3333-4444-555555555555",
    )

    private fun model() = AppModel(
        Profile(
            servers = listOf(server()),
            lastServerId = "s1",
            settings = Settings(useTun = false),
        ),
    )

    @Test
    fun grantedKeepsRunningAndReacquiresLock() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Missing(listOf("pkexec"), "нет capabilities")
        fake.requestResult = TunRequestResult(TunRequestResult.Outcome.GRANTED)
        Platforms.overrideForTests(fake)
        InstanceLock.release()
        try {
            val model = model()
            model.restartElevated()

            assertEquals(1, fake.requestTunCalls)
            assertTrue(model.settings.useTun, "после выдачи прав режим TUN остаётся выбранным")
            assertEquals("", model.profile.pendingConnect)
            assertFalse(model.exitForRestart, "Linux не перезапускает приложение")
            assertEquals("Права TUN выданы", model.toast)

            // Блокировка возвращена: файл принадлежит текущему процессу, второй экземпляр не стартует.
            val lockFile = Paths.instanceFile
            assertTrue(Files.exists(lockFile), "блокировка не возвращена: файл экземпляра удалён")
            // Файл залочен текущим процессом, поэтому читать его нельзя; PID записан при acquire().
            assertTrue(Files.size(lockFile) > 0, "в файл экземпляра не записан PID")
            assertTrue(InstanceLock.acquire(), "повторный acquire в том же процессе должен видеть блокировку")
        } finally {
            InstanceLock.release()
            Platforms.resetForTests()
        }
    }

    @Test
    fun deniedRestoresProxyModeAndReleasesSwitch() {
        val fake = FakePlatform()
        fake.tun = TunAccess.Missing(listOf("pkexec"), "нет capabilities")
        fake.requestResult = TunRequestResult(TunRequestResult.Outcome.DENIED, "Запрос прав отклонён")
        Platforms.overrideForTests(fake)
        InstanceLock.release()
        try {
            val model = model()
            model.restartElevated()

            assertFalse(model.settings.useTun, "при отказе возвращаемся в режим прокси")
            assertEquals("", model.profile.pendingConnect)
            assertFalse(model.exitForRestart)
            assertEquals("Запрос прав отклонён", model.toast)
            assertTrue(Files.exists(Paths.instanceFile), "отказ не должен ломать блокировку экземпляра")
        } finally {
            InstanceLock.release()
            Platforms.resetForTests()
        }
    }
}
