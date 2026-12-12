package xbar.desktop.platform

import java.awt.GraphicsEnvironment
import java.awt.Window
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform

/**
 * T049: на Linux заголовок рисует тема оформления, поэтому applyTitleBar — честный no-op false,
 * а в platform/linux нет ни win32, ни JNA: Windows-код не протекает в Linux-сборку.
 */
class TitleBarTest {

    private val linuxSources: Path = Path.of("src", "main", "kotlin", "xbar", "desktop", "platform", "linux")

    private fun withFakeLog(block: () -> Unit) {
        Platforms.overrideForTests(FakePlatform())
        try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun linuxPlatformUnder(tmp: Path): LinuxPlatform {
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.toString()),
            appPath = tmp.resolve("app").resolve("bin").resolve("x-bar").toString(),
            cwd = tmp,
        )
        return LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.X64)
    }

    @Test
    fun linuxSourcesHaveNoWindowsInterop() {
        assertTrue(Files.isDirectory(linuxSources), "нет каталога: " + linuxSources.toAbsolutePath())
        val forbidden = listOf("win32", "jna", "dwmapi", "xbar.desktop.win")
        Files.list(linuxSources).use { files ->
            files.filter { it.fileName.toString().endsWith(".kt") }.forEach { file ->
                val text = Files.readString(file).lowercase()
                for (word in forbidden) {
                    assertFalse(text.contains(word), file.fileName.toString() + " содержит " + word)
                }
            }
        }
    }

    @Test
    fun applyTitleBarIsDeclaredAsNoOp() {
        val text = Files.readString(linuxSources.resolve("LinuxPlatform.kt"))
        assertTrue(
            Regex("applyTitleBar\\(window: Window, dark: Boolean\\): Boolean = false").containsMatchIn(text),
            "Linux applyTitleBar должен быть no-op и возвращать false",
        )
    }

    @Test
    fun applyTitleBarReturnsFalse() = withFakeLog {
        assumeFalse(GraphicsEnvironment.isHeadless(), "нужен дисплей для java.awt.Window")
        val tmp = Files.createTempDirectory("xbar-titlebar")
        val platform = linuxPlatformUnder(tmp)
        val window = object : Window(null as java.awt.Frame?) {}
        try {
            assertFalse(platform.applyTitleBar(window, dark = true))
            assertFalse(platform.applyTitleBar(window, dark = false))
        } finally {
            window.dispose()
        }
    }
}
