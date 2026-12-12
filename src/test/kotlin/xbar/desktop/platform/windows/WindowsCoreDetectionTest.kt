package xbar.desktop.platform.windows

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Регрессия после разделения core на common/windows: в dev xray.exe лежит в
 * <appRoot>/core/windows, а пустой (без xray.exe) core/ не должен выбираться.
 */
class WindowsCoreDetectionTest {

    private val roots = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        roots.forEach { it.toFile().deleteRecursively() }
    }

    private fun root(): Path = createTempDirectory("xbar-win-core").also { roots.add(it) }

    private fun touch(dir: Path, name: String) {
        Files.createDirectories(dir)
        Files.createFile(dir.resolve(name))
    }

    @Test
    fun devLayoutPicksCoreWindowsBeforeEmptyCore() {
        val appRoot = root()
        // core/ после split содержит только общие ассеты — ядра в нём нет.
        touch(appRoot.resolve("core").resolve("common"), "geoip.dat")
        touch(appRoot.resolve("core").resolve("windows"), "xray.exe")

        val (exe, dir) = detectCore(appRoot)

        assertEquals(appRoot.resolve("core").resolve("windows"), dir)
        assertEquals(dir.resolve("xray.exe"), exe)
    }

    @Test
    fun legacyFlatCoreStillWorks() {
        val appRoot = root()
        touch(appRoot.resolve("core"), "xray.exe")

        val (exe, dir) = detectCore(appRoot)

        assertEquals(appRoot.resolve("core"), dir)
        assertEquals(dir.resolve("xray.exe"), exe)
    }

    @Test
    fun packagedResourcesCoreStillWorks() {
        val appRoot = root()
        touch(appRoot.resolve("resources").resolve("core"), "xray.exe")

        val (_, dir) = detectCore(appRoot)

        assertEquals(appRoot.resolve("resources").resolve("core"), dir)
    }

    @Test
    fun packagedSplitLayoutUsesWindowsCore() {
        val appRoot = root()
        val core = appRoot.resolve("app").resolve("resources").resolve("windows").resolve("core")
        touch(core, "xray.exe")

        val (_, dir) = detectCore(appRoot)

        assertEquals(core, dir)
    }
}
