package xbar.desktop.model

import java.net.ServerSocket
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.platform.Arch
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform

/**
 * T024 / FR-014: системный прокси включается только после того, как HTTP-inbound
 * (127.0.0.1:httpPort) реально слушает; без ядра прокси не трогаем.
 *
 * Полный путь AppModel.connectInternal → XrayRunner.start → setSystemProxy требует
 * живого ядра: на Windows-хосте это не проверить (T027/T028, Ubuntu). Здесь проверены
 * обе половины контракта: отказ включения при закрытом порте и отсутствии ядра.
 */
class AppModelProxyOrderTest {

    private fun server() = Server(
        id = "s1",
        name = "n",
        address = "example.com",
        uuid = "11111111-2222-3333-4444-555555555555",
    )

    private fun linuxPlatform(tmp: java.nio.file.Path): Pair<LinuxPlatform, FakeCommandRunner> {
        val runner = FakeCommandRunner { cmd ->
            if (cmd.isNotEmpty() && cmd[0] == "gsettings") CommandResult(0, "'none'", "")
            else CommandResult(127, "", "not found")
        }
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.resolve("home").toString()),
            appPath = null,
            cwd = tmp,
            userHome = tmp.resolve("home"),
        )
        return LinuxPlatform(paths, runner, Arch.X64) to runner
    }

    private fun closedPort(): Int = ServerSocket(0).use { it.localPort }

    @Test
    fun connectWithoutCoreDoesNotTouchSystemProxy() {
        val fake = FakePlatform(coreExecutable = Files.createTempDirectory("xbar-nocore").resolve("xray"))
        Platforms.overrideForTests(fake)
        try {
            val model = AppModel(
                Profile(
                    servers = listOf(server()),
                    lastServerId = "s1",
                    settings = Settings(useTun = false, systemProxy = true, httpPort = 10809),
                ),
            )
            runBlocking { model.connectInternal(server()) }

            assertEquals(SessionState.Error, model.sessionState)
            assertTrue(model.errorMessage.orEmpty().contains("не найдено"), model.errorMessage.orEmpty())
            assertTrue(fake.proxyCalls.isEmpty(), "прокси не включается до успешного старта ядра: " + fake.proxyCalls)
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun closedHttpPortRefusesToEnableSystemProxy() {
        val tmp = Files.createTempDirectory("xbar-proxy-closed")
        val (platform, runner) = linuxPlatform(tmp)
        val port = closedPort()

        val result = platform.setSystemProxy(true, "127.0.0.1", port)

        assertFalse(result.ok, "закрытый порт " + port + " не должен включать системный прокси")
        assertTrue(result.message.orEmpty().contains("не слушает"), result.message.orEmpty())
        assertFalse(
            runner.calls.any { it.size >= 2 && it[0] == "gsettings" && it[1] == "set" },
            "настройки прокси не должны меняться: " + runner.calls,
        )
    }

    @Test
    fun openHttpPortEnablesSystemProxy() {
        val tmp = Files.createTempDirectory("xbar-proxy-open")
        val (platform, runner) = linuxPlatform(tmp)
        ServerSocket(0).use { listening ->
            val result = platform.setSystemProxy(true, "127.0.0.1", listening.localPort)
            assertTrue(result.ok, result.message)
            assertTrue(
                runner.calls.any { it.size >= 2 && it[0] == "gsettings" && it[1] == "set" },
                "ожидались gsettings set: " + runner.calls,
            )
        }
    }

    @Test
    fun disablingProxyIsNotBlockedByPortCheck() {
        val tmp = Files.createTempDirectory("xbar-proxy-disable")
        val (platform, runner) = linuxPlatform(tmp)
        val port = ServerSocket(0).use { it.localPort }

        // Включаем на живом порте, затем порт закрываем: выключение не должно зависеть от пробы порта.
        ServerSocket(port).use {
            assertTrue(platform.setSystemProxy(true, "127.0.0.1", port).ok)
        }
        val result = platform.setSystemProxy(false, "127.0.0.1", port)

        assertTrue(result.ok, result.message)
        assertTrue(
            runner.calls.any { it.size >= 2 && it[0] == "gsettings" && it[1] == "set" },
            "при выключении прокси команда mode none должна выполниться: " + runner.calls,
        )
    }

    @Test
    fun disablingNeverEnabledProxyDoesNotTouchSettings() {
        val tmp = Files.createTempDirectory("xbar-proxy-untouched")
        val (platform, runner) = linuxPlatform(tmp)

        val result = platform.setSystemProxy(false, "127.0.0.1", closedPort())

        assertTrue(result.ok, result.message)
        assertFalse(
            runner.calls.any { it.size >= 2 && it[0] == "gsettings" && it[1] == "set" },
            "чужие настройки прокси нельзя затирать: " + runner.calls,
        )
    }
}
