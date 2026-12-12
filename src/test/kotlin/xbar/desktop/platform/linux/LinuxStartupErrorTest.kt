package xbar.desktop.platform.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import xbar.desktop.platform.Arch
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T031 / FR-030: проверки при старте (архитектура, наличие и права ядра) дают
 * человекочитаемое сообщение и не печатают стектрейс в UI.
 */
class LinuxStartupErrorTest {

    private val tmp: Path = Files.createTempDirectory("xbar-startup")

    private fun platform(arch: Arch = Arch.X64, appRoot: Path = tmp.resolve("X-BAR")): LinuxPlatform {
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.resolve("home").toString()),
            appPath = appRoot.resolve("bin").resolve("x-bar").toString(),
            cwd = appRoot,
            userHome = tmp,
        )
        return LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, arch)
    }

    private fun withFakeLog(block: () -> Unit) {
        Platforms.overrideForTests(FakePlatform())
        try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun assertPlainMessage(message: String) {
        assertFalse(message.contains("Exception"), message)
        assertFalse(message.contains("\tat"), message)
        assertFalse(message.contains("kotlin."), message)
        assertFalse(message.contains(".kt:"), message)
    }

    @Test
    fun arm64IsReportedWithoutStackTrace() = withFakeLog {
        val error = platform(arch = Arch.ARM64).coreError
        assertNotNull(error)
        assertContains(error, "Архитектура ARM64 не поддерживается")
        assertContains(error, "x86_64")
        assertPlainMessage(error)
    }

    @Test
    fun missingCoreIsReportedWithoutStackTrace() = withFakeLog {
        val error = platform().coreError
        assertNotNull(error)
        assertContains(error, "Ядро не найдено")
        assertPlainMessage(error)
    }

    @Test
    fun nonExecutableCoreIsReportedWithoutStackTrace() = withFakeLog {
        if (File.separatorChar != '/') return@withFakeLog
        val appRoot = tmp.resolve("X-BAR")
        val coreDir = appRoot.resolve("lib").resolve("app").resolve("resources").resolve("core")
        Files.createDirectories(coreDir)
        val core = coreDir.resolve("xray")
        Files.write(core, byteArrayOf(1))
        core.toFile().setExecutable(false, false)
        assertTrue(Files.isRegularFile(core))

        val error = platform(appRoot = appRoot).coreError
        assertNotNull(error)
        assertContains(error, "Ядро не исполняемое")
        assertPlainMessage(error)
    }
}
