package xbar.desktop.platform.linux

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T046: XDG Autostart — файл, Exec с кавычками и экранированием, удаление при выключении.
 * Пути во временных каталогах с пробелами: именно они ломались при наивной склейке строки.
 */
class LinuxAutostartTest {

    private fun withFakeLog(block: () -> Unit) {
        Platforms.overrideForTests(FakePlatform())
        try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun autostartUnder(prefix: String): Pair<LinuxAutostart, LinuxPaths> {
        val root = Files.createTempDirectory(prefix)
        val home = root.resolve("home dir")
        val appRoot = root.resolve("X-BAR app")
        Files.createDirectories(appRoot.resolve("bin"))
        Files.writeString(appRoot.resolve("bin").resolve("x-bar"), "")
        val paths = LinuxPaths(
            env = mapOf("HOME" to home.toString()),
            appPath = appRoot.resolve("bin").resolve("x-bar").toString(),
            cwd = root,
        )
        return LinuxAutostart(paths) to paths
    }

    private fun entryText(paths: LinuxPaths): String = Files.readString(paths.autostartDir.resolve("x-bar.desktop"))

    private fun execValue(text: String): String =
        text.lineSequence().first { it.startsWith("Exec=") }.removePrefix("Exec=")

    /** Обратное преобразование строки .desktop: одиночные \\ превращаются в спецсимвол. */
    private fun unescapeDesktop(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                i++
                when (val next = value[i]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    't' -> append('\t')
                    else -> throw AssertionError("неизвестная escape-последовательность: \\" + next)
                }
            } else {
                append(ch)
            }
            i++
        }
    }

    /** Обратное преобразование Exec: \\X — экранированный символ, кавычки — границы аргумента. */
    private fun unescapeExec(value: String): String = buildString {
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            when {
                ch == '\\' && i + 1 < value.length -> {
                    append(value[i + 1])
                    i++
                }
                ch == '"' -> Unit
                else -> append(ch)
            }
            i++
        }
    }

    @Test
    fun missingEntryMeansDisabled() = withFakeLog {
        val (autostart, paths) = autostartUnder("xbar-autostart-none")
        assertFalse(autostart.enabled())
        assertFalse(Files.exists(paths.autostartDir.resolve("x-bar.desktop")))
        assertEquals(paths.autostartDir.resolve("x-bar.desktop"), autostart.entry())
    }

    @Test
    fun enablingWritesXdgEntryWithTrayArgument() = withFakeLog {
        val (autostart, paths) = autostartUnder("xbar-autostart-on")

        val result = autostart.set(true)
        assertTrue(result.ok, result.message)

        val file = paths.autostartDir.resolve("x-bar.desktop")
        assertTrue(Files.isRegularFile(file))
        val text = entryText(paths)
        assertTrue(text.startsWith("[Desktop Entry]"), text)
        assertTrue(text.contains("Type=Application"), text)
        assertTrue(text.contains("X-GNOME-Autostart-enabled=true"), text)
        assertTrue(text.endsWith("\n"), "файл должен кончаться переводом строки")
        assertTrue(autostart.enabled())

        val execPath = paths.appRoot.resolve("bin").resolve("x-bar").toString()
        assertEquals(execPath, autostart.execPath().toString())
        assertEquals(listOf("--tray"), autostart.args)
        assertEquals(execPath + " --tray", unescapeExec(unescapeDesktop(execValue(text))))
    }

    @Test
    fun disablingRemovesEntry() = withFakeLog {
        val (autostart, paths) = autostartUnder("xbar-autostart-off")
        assertTrue(autostart.set(true).ok)

        val off = autostart.set(false)
        assertTrue(off.ok, off.message)
        assertFalse(autostart.enabled())
        assertFalse(Files.exists(paths.autostartDir.resolve("x-bar.desktop")))
        assertTrue(autostart.set(false).ok, "повторное выключение не должно быть ошибкой")
    }

    @Test
    fun hiddenEntryCountsAsDisabled() = withFakeLog {
        val (autostart, paths) = autostartUnder("xbar-autostart-hidden")
        assertTrue(autostart.set(true).ok)
        val file = paths.autostartDir.resolve("x-bar.desktop")
        Files.writeString(file, Files.readString(file) + "Hidden=true\n")
        assertFalse(autostart.enabled())
    }

    @Test
    fun entryWithoutEnabledFlagIsDisabled() = withFakeLog {
        val (autostart, paths) = autostartUnder("xbar-autostart-flag")
        assertEquals(autostart.entry(), paths.autostartDir.resolve("x-bar.desktop"))
        Files.createDirectories(paths.autostartDir)
        Files.writeString(autostart.entry(), "[Desktop Entry]\nType=Application\nExec=\"/opt/x-bar/bin/x-bar\" --tray\n")
        assertFalse(autostart.enabled())
    }

    @Test
    fun execLineEscapesShellAndDesktopSpecials() = withFakeLog {
        val (autostart, _) = autostartUnder("xbar-autostart-escape")

        assertEquals("\"/opt/x-bar/bin/x-bar\" --tray", autostart.execLine("/opt/x-bar/bin/x-bar", listOf("--tray")))

        val dollar = '$'
        val backslash = '\\'
        val raw = "/home/a b/" + dollar + "x" + '"' + "y" + backslash + "z"
        val line = autostart.execLine(raw, listOf("--tray"))

        assertEquals(raw + " --tray", unescapeExec(unescapeDesktop(line)), line)
    }
}
