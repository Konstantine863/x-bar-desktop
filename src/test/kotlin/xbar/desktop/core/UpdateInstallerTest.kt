package xbar.desktop.core

import java.io.File
import kotlin.test.Test
import org.junit.jupiter.api.Assumptions.assumeTrue
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateInstallerTest {

    @Test
    fun installerVersionFromFileName() {
        assertEquals("1.0.3", installerVersion("X-BAR-1.0.3.msi"))
        assertEquals("2.0.0", installerVersion("x-bar-2.0.0-win-x64.msi"))
        assertNull(installerVersion("installer.msi"))
    }

    @Test
    fun staleInstallerIsNotNewerThanCurrent() {
        assertTrue(isStaleInstaller("1.0.2", "1.0.3"))
        assertTrue(isStaleInstaller("1.0.3", "1.0.3"))
        assertFalse(isStaleInstaller("1.0.4", "1.0.3"))
        assertFalse(isStaleInstaller(null, "1.0.3"))
    }

    @Test
    fun installResultIsParsed() {
        val result = parseInstallResult("code=0\nok=true\nversion=1.0.3\n")
        assertEquals(0, result?.code)
        assertEquals(true, result?.ok)
        assertEquals("1.0.3", result?.version)

        val failed = parseInstallResult("code=1603\nok=false\nversion=1.0.3")
        assertEquals(false, failed?.ok)
        val explained = parseInstallResult("code=127\nok=false\nversion=1.0.3\nmessage=pkexec не найден")
        assertEquals("pkexec не найден", explained?.message)
        assertNull(parseInstallResult("мусор"))
    }

    @Test
    fun portableTargetIsEverythingOutsideProgramFiles() {
        // portableTargetDir разбирает Windows-пути (Program Files); на Linux у теста нет смысла.
        assumeTrue(File.separatorChar == '\\', "Windows path semantics")
        val installed = File(System.getenv("ProgramFiles") ?: "C:\\Program Files", "X-BAR\\X-BAR.exe").path
        assertNull(portableTargetDir(installed))
        val portable = portableTargetDir("C:\\X-BAR\\run\\X-BAR\\X-BAR.exe")
        assertTrue(portable != null && portable.endsWith("X-BAR"))
    }

    @Test
    fun helperScriptQuotesPathAndReportsResult() {
        val script = buildUpdateHelperScript(
            pid = 42,
            msiPath = "C:\\Users\\Шконда Константин\\AppData\\X-BAR-1.0.3.msi",
            exePath = "C:\\X-BAR\\X-BAR.exe",
            version = "1.0.3",
            resultPath = "C:\\Users\\Шконда Константин\\AppData\\update-result.txt",
        )
        assertTrue(script.contains("while (Get-Process -Id 42"))
        assertTrue(script.contains("-Verb RunAs"))
        assertTrue(script.contains("WriteAllLines"))
        assertTrue(script.contains("X-BAR-1.0.3.msi"))
        assertTrue(script.contains("\$version = '1.0.3'"))
        assertTrue(script.contains("Start-Process -FilePath 'C:\\X-BAR\\X-BAR.exe'"))
        assertFalse(script.contains("ArgumentList '/i',"))
    }

    @Test
    fun portableHelperCopiesInstalledFilesBack() {
        val script = buildUpdateHelperScript(
            pid = 42,
            msiPath = "C:\\Temp\\X-BAR-1.0.3.msi",
            exePath = "C:\\X-BAR\\run\\X-BAR\\X-BAR.exe",
            version = "1.0.3",
            resultPath = "C:\\Temp\\update-result.txt",
            portableTarget = "C:\\X-BAR\\run\\X-BAR",
        )
        assertTrue(script.contains("Copy-Item -Destination 'C:\\X-BAR\\run\\X-BAR'"))
        assertTrue(script.contains("Join-Path 'C:\\X-BAR\\run\\X-BAR' 'X-BAR.exe'"))
    }
}
