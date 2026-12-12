package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T029 / SC-009: Linux-пакет не содержит xray.exe и wintun.dll, Windows-пакет не
 * содержит Linux-ядро xray. На Windows-хосте .deb не собирается, поэтому проверяются
 * исходные каталоги ядра и правила упаковки в build.gradle.kts (deb берёт app image x-bar,
 * в который syncAppResources кладёт только linux/core).
 */
class PackageContentTest {

    private val root: Path = generateSequence(Path.of("").toAbsolutePath().normalize()) { it.parent }
        .firstOrNull { Files.isDirectory(it.resolve("core/linux")) }
        ?: error("корень проекта с core/linux не найден")

    private val build: String = Files.readString(root.resolve("build.gradle.kts"))

    private fun magic(path: Path, count: Int = 4): String =
        Files.newInputStream(path).use { it.readNBytes(count) }.joinToString(" ") { b -> "%02x".format(b) }

    @Test
    fun linuxCoreShipsElfXrayWithoutWindowsFiles() {
        val linuxCore = root.resolve("core/linux")
        val xray = linuxCore.resolve("xray")
        assertTrue(Files.isRegularFile(xray), "core/linux/xray отсутствует")
        assertEquals("7f 45 4c 46", magic(xray), "core/linux/xray должен быть ELF-бинарником")

        assertFalse(Files.exists(linuxCore.resolve("xray.exe")), "в Linux-ядре не должно быть xray.exe")
        assertFalse(Files.exists(linuxCore.resolve("wintun.dll")), "в Linux-ядре не должно быть wintun.dll")
    }

    @Test
    fun windowsCoreShipsOnlyWindowsBinaries() {
        val windowsCore = root.resolve("core/windows")
        val xrayExe = windowsCore.resolve("xray.exe")
        val wintun = windowsCore.resolve("wintun.dll")
        assertTrue(Files.isRegularFile(xrayExe), "core/windows/xray.exe отсутствует")
        assertTrue(Files.isRegularFile(wintun), "core/windows/wintun.dll отсутствует")
        assertEquals("4d 5a", magic(xrayExe, 2), "xray.exe должен быть PE/MZ")
        assertEquals("4d 5a", magic(wintun, 2), "wintun.dll должен быть PE/MZ")
        assertFalse(Files.exists(windowsCore.resolve("xray")), "в Windows-ядре не должно быть Linux xray")
    }

    @Test
    fun buildStagesPlatformSpecificCoreIntoAppImage() {
        assertContains(build, "from(layout.projectDirectory.dir(\"core/common\")) {")
        assertContains(build, "into(\"common/core\")")
        assertContains(build, "from(layout.projectDirectory.dir(\"core/windows\")) {")
        assertContains(build, "into(\"windows/core\")")
        assertContains(build, "from(layout.projectDirectory.dir(\"core/linux\")) {")
        assertContains(build, "into(\"linux/core\")")
    }

    @Test
    fun msiIsWindowsOnlyAndDebIsLinuxOnly() {
        assertContains(build, "it.name == \"packageMsi\" }.configureEach { onlyIf { isWindows } }")
        assertContains(build, "it.name == \"packageDeb\" }.configureEach { onlyIf { isLinux } }")
        assertContains(build, "dependsOn(\"packageDeb\", patchDebPostinst)")
    }
}
