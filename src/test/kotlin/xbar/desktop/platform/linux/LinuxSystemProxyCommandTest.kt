package xbar.desktop.platform.linux

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T043: команды системного прокси Linux — argv, порядок «сначала чтение, потом запись»,
 * снимок прежних настроек и восстановление. Живой GNOME/KDE не нужен: CommandRunner подменён.
 */
class LinuxSystemProxyCommandTest {

    private fun withFakeLog(block: () -> Unit) {
        Platforms.overrideForTests(FakePlatform())
        try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun pathsFor(prefix: String): LinuxPaths {
        val tmp = Files.createTempDirectory(prefix)
        return LinuxPaths(
            env = mapOf("HOME" to tmp.toString()),
            appPath = tmp.resolve("app").resolve("bin").resolve("x-bar").toString(),
            cwd = tmp,
        )
    }

    private fun gnomeValue(key: String): String = when (key) {
        "mode" -> "'none'"
        "host" -> "''"
        "port" -> "0"
        "ignore-hosts" -> "['localhost']"
        else -> "'?'"
    }

    private fun kdeValue(key: String): String = when (key) {
        "ProxyType" -> "1"
        "httpProxy" -> "http://old:8080"
        "httpsProxy" -> "http://old:8080"
        "socksProxy" -> "socks://old:1080"
        "NoProxyFor" -> "localhost"
        else -> ""
    }

    private fun gnomeRunner(failOn: String? = null): FakeCommandRunner = FakeCommandRunner { cmd ->
        when {
            cmd.size == 4 && cmd[0] == "gsettings" && cmd[1] == "get" ->
                CommandResult(0, gnomeValue(cmd[3]) + "\n", "")
            cmd.size == 5 && cmd[0] == "gsettings" && cmd[1] == "set" ->
                if (failOn != null && cmd.joinToString(" ").contains(failOn)) {
                    CommandResult(1, "", "gsettings: failed")
                } else {
                    CommandResult(0, "", "")
                }
            else -> CommandResult(127, "", "not found")
        }
    }

    private fun kdeRunner(version: Int = 6, failOn: String? = null): FakeCommandRunner = FakeCommandRunner { cmd ->
        val name = cmd.firstOrNull().orEmpty()
        when {
            name == "kreadconfig" + version -> CommandResult(0, kdeValue(cmd.last()) + "\n", "")
            name.startsWith("kreadconfig") -> CommandResult(127, "", "not found")
            name == "kwriteconfig" + version ->
                if (failOn != null && cmd.joinToString(" ").contains(failOn)) {
                    CommandResult(1, "", "kwriteconfig: failed")
                } else {
                    CommandResult(0, "", "")
                }
            name.startsWith("kwriteconfig") -> CommandResult(127, "", "not found")
            name == "dbus-send" -> CommandResult(0, "", "")
            else -> CommandResult(127, "", "not found")
        }
    }

    private fun hybridRunner(): FakeCommandRunner = FakeCommandRunner { cmd ->
        val name = cmd.firstOrNull().orEmpty()
        when {
            name == "gsettings" && cmd.size == 4 -> CommandResult(0, gnomeValue(cmd[3]) + "\n", "")
            name == "gsettings" -> CommandResult(0, "", "")
            name.startsWith("kreadconfig") -> CommandResult(0, kdeValue(cmd.last()) + "\n", "")
            name.startsWith("kwriteconfig") -> CommandResult(0, "", "")
            name == "dbus-send" -> CommandResult(0, "", "")
            else -> CommandResult(127, "", "not found")
        }
    }

    @Test
    fun gnomeSavesSettingsBeforeChangeAndRestoresThem() = withFakeLog {
        val runner = gnomeRunner()
        val proxy = LinuxSystemProxy(pathsFor("xbar-proxy-gnome"), runner, "GNOME")
        assertTrue(proxy.supported, "GNOME должен определиться по gsettings")

        val on = proxy.apply(true, "127.0.0.1", 7890)
        assertTrue(on.ok, on.message)
        assertTrue(on.supported)

        assertEquals(listOf("gsettings", "get", "org.gnome.system.proxy", "mode"), runner.calls.first())
        assertEquals(17, runner.calls.size, "9 чтений (проба + снимок) и 8 записей: " + runner.calls)

        val sets = runner.calls.drop(9)
        assertEquals(8, sets.size, sets.toString())
        assertEquals(listOf("gsettings", "set", "org.gnome.system.proxy", "mode", "'manual'"), sets[0])
        assertTrue(sets.contains(listOf("gsettings", "set", "org.gnome.system.proxy.http", "host", "'127.0.0.1'")))
        assertTrue(sets.contains(listOf("gsettings", "set", "org.gnome.system.proxy.http", "port", "7890")))
        assertTrue(sets.contains(listOf("gsettings", "set", "org.gnome.system.proxy.https", "port", "7890")))
        assertTrue(sets.contains(listOf("gsettings", "set", "org.gnome.system.proxy.socks", "port", "7890")))
        val ignore = sets.first { it.contains("ignore-hosts") }
        assertEquals(5, ignore.size, "список обхода должен быть одним аргументом: " + ignore)
        assertTrue(ignore[4].startsWith("['localhost'"))
        assertTrue(ignore[4].contains("127.0.0.0/8"), ignore[4])

        val off = proxy.apply(false, "127.0.0.1", 7890)
        assertTrue(off.ok, off.message)
        val restores = runner.calls.drop(17)
        assertEquals(8, restores.size, restores.toString())
        assertEquals(listOf("gsettings", "set", "org.gnome.system.proxy.http", "host", "''"), restores[0])
        assertTrue(restores.contains(listOf("gsettings", "set", "org.gnome.system.proxy.http", "port", "0")))
        assertTrue(restores.contains(listOf("gsettings", "set", "org.gnome.system.proxy", "ignore-hosts", "['localhost']")))
        assertEquals(listOf("gsettings", "set", "org.gnome.system.proxy", "mode", "'none'"), restores.last())

        val before = runner.calls.size
        assertTrue(proxy.apply(false, "127.0.0.1", 7890).ok)
        assertEquals(1, runner.calls.size - before, "снимок уже возвращён — только mode=none")
    }

    @Test
    fun kdeWritesKioslavercAndReloadsKio() = withFakeLog {
        val runner = kdeRunner(6)
        val proxy = LinuxSystemProxy(pathsFor("xbar-proxy-kde"), runner, "KDE")
        assertTrue(proxy.supported)
        assertEquals(
            listOf("kreadconfig6", "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType"),
            runner.calls.first(),
        )

        val on = proxy.apply(true, "127.0.0.1", 7890)
        assertTrue(on.ok, on.message)
        assertTrue(
            runner.calls.contains(
                listOf("kwriteconfig6", "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType", "1"),
            ),
        )
        assertTrue(
            runner.calls.contains(
                listOf(
                    "kwriteconfig6", "--file", "kioslaverc", "--group", "Proxy Settings", "--key",
                    "httpProxy", "http://127.0.0.1 7890",
                ),
            ),
        )
        val bypass = runner.calls.first { it.size == 8 && it[6] == "NoProxyFor" }
        assertEquals(8, bypass.size, "NoProxyFor — один аргумент, без склейки shell")
        assertTrue(bypass[7].startsWith("localhost,127.0.0.1"), bypass[7])
        assertEquals(
            listOf(
                "dbus-send", "--session", "--type=signal", "/KIO/Scheduler",
                "org.kde.KIO.Scheduler.reparseSlaveConfiguration", "string:\"\"",
            ),
            runner.calls.last(),
        )

        val off = proxy.apply(false, "127.0.0.1", 7890)
        assertTrue(off.ok, off.message)
        assertTrue(
            runner.calls.contains(
                listOf("kwriteconfig6", "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "httpProxy", "http://old:8080"),
            ),
            "прежнее значение kioslaverc должно вернуться",
        )
        assertEquals(6, runner.calls.last().size, "после восстановления — сигнал KIO")
        assertEquals("/KIO/Scheduler", runner.calls.last()[3])
    }

    @Test
    fun failureRestoresPreviousSettingsAndReportsCommand() = withFakeLog {
        val runner = gnomeRunner(failOn = "socks port 7890")
        val proxy = LinuxSystemProxy(pathsFor("xbar-proxy-fail"), runner, "GNOME")

        val result = proxy.apply(true, "127.0.0.1", 7890)
        assertFalse(result.ok)
        assertTrue(result.supported)
        assertTrue(result.message.orEmpty().contains("org.gnome.system.proxy.socks port"), result.message.orEmpty())
        assertTrue(result.message.orEmpty().contains("код 1"), result.message.orEmpty())
        assertTrue(
            runner.calls.contains(listOf("gsettings", "set", "org.gnome.system.proxy.http", "host", "''")),
            "частичная настройка должна откатиться к прежним значениям",
        )
        assertTrue(runner.calls.contains(listOf("gsettings", "set", "org.gnome.system.proxy", "mode", "'none'")))
    }

    @Test
    fun missingCliMeansUnsupported() = withFakeLog {
        val runner = FakeCommandRunner()
        val proxy = LinuxSystemProxy(pathsFor("xbar-proxy-none"), runner, "GNOME")
        assertFalse(proxy.supported)

        val result = proxy.apply(true, "127.0.0.1", 7890)
        assertFalse(result.ok)
        assertFalse(result.supported)
        assertTrue(result.message.orEmpty().contains("не поддерживается"), result.message.orEmpty())
        assertEquals(3, runner.calls.size, "только пробы gsettings и kreadconfig5/6: " + runner.calls)
    }

    @Test
    fun invalidPortDoesNotTouchSettings() = withFakeLog {
        val runner = gnomeRunner()
        val proxy = LinuxSystemProxy(pathsFor("xbar-proxy-bad"), runner, "GNOME")

        val result = proxy.apply(true, "127.0.0.1", 0)
        assertFalse(result.ok)
        assertTrue(result.supported)
        assertTrue(result.message.orEmpty().contains("Некорректный"), result.message.orEmpty())
        assertTrue(runner.calls.none { it.getOrNull(1) == "set" }, runner.calls.toString())
    }

    @Test
    fun detectsSchemeByDesktopAndNeverCallsTheOtherTool() = withFakeLog {
        val gnomeUses = hybridRunner()
        val gnome = LinuxSystemProxy(pathsFor("xbar-proxy-detect-gnome"), gnomeUses, "GNOME")
        assertTrue(gnome.supported)
        assertTrue(gnome.apply(true, "127.0.0.1", 7890).ok)
        assertTrue(gnomeUses.calls.none { it.firstOrNull()?.startsWith("kwriteconfig") == true })

        val kdeUses = hybridRunner()
        val kde = LinuxSystemProxy(pathsFor("xbar-proxy-detect-kde"), kdeUses, "KDE")
        assertTrue(kde.supported)
        assertTrue(kde.apply(true, "127.0.0.1", 7890).ok)
        assertTrue(kdeUses.calls.none { it.size > 1 && it[0] == "gsettings" && it[1] == "set" })

        val unknown = LinuxSystemProxy(pathsFor("xbar-proxy-detect-kde-fallback"), kdeRunner(6), null)
        assertTrue(unknown.supported, "без XDG_CURRENT_DESKTOP схема ищется пробой")
    }
}
