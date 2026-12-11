package xbar.desktop.win

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** FR-018: каталог приложений строится по именам процессов, а не по путям. */
class InstalledAppsTest {

    @Test
    fun parsesRunningProcessesWithWindowAndSkipsServiceRows() {
        val text = listOf(
            "\"chrome.exe\",\"1234\",\"Console\",\"1\",\"100 000 КБ\",\"Running\",\"DESKTOP\\user\",\"0:00:00\",\"YouTube — Google Chrome\"",
            "\"svchost.exe\",\"500\",\"Services\",\"0\",\"10 000 КБ\",\"Running\",\"SYSTEM\",\"0:00:00\",\"N/A\"",
            "\"app.exe\",\"42\",\"Console\",\"1\",\"1 000 КБ\",\"Running\",\"user\",\"0:00:00\",\"Заголовок, с запятой\"",
            "\"xbar.exe\",\"1\",\"Console\",\"1\",\"1 КБ\",\"Running\",\"user\",\"0:00:00\",\"X-BAR\"",
        ).joinToString("\n")
        val apps = InstalledApps.parseTasklist(text)
        assertEquals(listOf("chrome", "app"), apps.map { it.key })
        assertEquals("Заголовок, с запятой", apps.last().label)
        assertTrue(apps.all { it.source == InstalledApps.Source.RUNNING })
    }

    @Test
    fun parsesUninstallEntriesByDisplayIcon() {
        val text = listOf(
            "[HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\Chrome]",
            "    DisplayName    REG_SZ    Google Chrome",
            "    DisplayIcon    REG_SZ    \"C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe\",0",
            "",
            "[HKEY_LOCAL_MACHINE\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\NoIcon]",
            "    DisplayName    REG_SZ    Без иконки",
            "",
            "[HKEY_CURRENT_USER\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\Discord]",
            "    DisplayIcon    REG_SZ    C:\\Users\\user\\AppData\\Local\\Discord\\Discord.exe",
            "    DisplayName    REG_SZ    Discord",
        ).joinToString("\r\n")
        val apps = InstalledApps.parseRegistry(text)
        assertEquals(listOf("chrome", "Discord"), apps.map { it.key })
        assertEquals("Google Chrome", apps.first().label)
        assertEquals("Discord", apps.last().label)
        assertTrue(apps.all { it.source == InstalledApps.Source.INSTALLED })
    }

    @Test
    fun extractsExeNameFromDisplayIcon() {
        assertEquals("chrome", InstalledApps.exeFromDisplayIcon("\"C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe\",0"))
        assertEquals("app", InstalledApps.exeFromDisplayIcon("C:/Program Files/App/app.exe,0"))
        assertNull(InstalledApps.exeFromDisplayIcon("https://example.com/icon.ico"))
        assertNull(InstalledApps.exeFromDisplayIcon("C:\\Java\\bin\\java.exe"))
    }

    @Test
    fun missingSelectedEntryIsReturnedForRemoval() {
        val catalog = kotlinx.coroutines.runBlocking {
            InstalledApps.catalog(setOf("chrome", "no-such-app-xyz"))
        }
        val missing = catalog.firstOrNull { it.key == "no-such-app-xyz" }
        assertTrue(missing != null && missing.missing, "выбранное, но не найденное приложение должно вернуться с missing")
    }
}
