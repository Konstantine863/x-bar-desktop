package xbar.desktop.platform.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import xbar.desktop.platform.Arch
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T022 / contracts/platform-contract.md: три кандидата расположения ядра,
 * выбор одного существующего файла при создании LinuxPaths, ошибка — без исключений.
 */
class LinuxCorePathTest {

    private val tmp: Path = Files.createTempDirectory("xbar-core-path")

    private fun paths(root: Path): LinuxPaths = LinuxPaths(
        env = mapOf("HOME" to Files.createTempDirectory("xbar-home").toString()),
        appPath = root.resolve("bin").resolve("x-bar").toString(),
        cwd = root,
        userHome = tmp,
    )

    private fun coreAt(root: Path, vararg parts: String): Path {
        val dir = parts.fold(root) { acc, part -> acc.resolve(part) }
        Files.createDirectories(dir)
        val file = dir.resolve("xray")
        Files.write(file, byteArrayOf(1))
        return file
    }

    private fun withFakeLog(block: () -> Unit) {
        Platforms.overrideForTests(FakePlatform())
        try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun platform(paths: LinuxPaths) =
        LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.X64)

    @Test
    fun firstExistingCandidateWins() {
        val root = tmp.resolve("app")
        val core = coreAt(root, "lib", "app", "resources", "core")
        val p = paths(root)
        assertEquals(core, p.coreExecutable)
        assertEquals(core.parent, p.coreDir)
    }

    @Test
    fun fallbackLibAppCoreIsUsedWhenJpackageResourcesMissing() {
        val root = tmp.resolve("app")
        val core = coreAt(root, "lib", "app", "core")
        val p = paths(root)
        assertEquals(core, p.coreExecutable)
        assertEquals(core.parent, p.coreDir)
    }

    @Test
    fun fallbackResourcesCoreIsUsed() {
        val root = tmp.resolve("app")
        val core = coreAt(root, "resources", "core")
        val p = paths(root)
        assertEquals(core, p.coreExecutable)
        assertEquals(core.parent, p.coreDir)
    }

    @Test
    fun missingCoreKeepsFirstCandidateAndReportsStartupError() = withFakeLog {
        val root = tmp.resolve("app")
        val p = paths(root)
        assertEquals(p.candidateCoreDirs.first().resolve("xray"), p.coreExecutable)
        assertEquals(p.candidateCoreDirs.first(), p.coreDir)
        assertFalse(Files.exists(p.coreExecutable))

        val error = platform(p).coreError
        assertNotNull(error)
        assertTrue(error.contains("Ядро не найдено"), error)
        assertTrue(error.contains(p.coreExecutable.toString()), error)
    }

    @Test
    fun choiceIsFixedOnceAtConstruction() {
        val root = tmp.resolve("app")
        val fallback = coreAt(root, "lib", "app", "core")
        val p = paths(root)
        assertEquals(fallback, p.coreExecutable)

        // Позже появился jpackage-кандидат: путь уже выбран и не меняется на лету.
        coreAt(root, "lib", "app", "resources", "core")
        assertEquals(fallback, p.coreExecutable)
    }

    @Test
    fun executableCandidateIsPreferredOverNonExecutable() {
        if (File.separatorChar != '/') return
        val root = tmp.resolve("app")
        val first = coreAt(root, "lib", "app", "resources", "core")
        first.toFile().setExecutable(false, false)
        val second = coreAt(root, "lib", "app", "core")
        second.toFile().setExecutable(true, false)
        assertFalse(Files.isExecutable(first), first.toString())
        assertTrue(Files.isExecutable(second), second.toString())

        val p = paths(root)
        assertEquals(second, p.coreExecutable)
    }

    @Test
    fun nonExecutableOnlyCoreReportsExecutableError() = withFakeLog {
        if (File.separatorChar != '/') return@withFakeLog
        val root = tmp.resolve("app")
        val core = coreAt(root, "lib", "app", "resources", "core")
        core.toFile().setExecutable(false, false)
        assertFalse(Files.isExecutable(core), core.toString())

        val error = platform(paths(root)).coreError
        assertNotNull(error)
        assertTrue(error.contains("не исполняемое"), error)
    }
}
