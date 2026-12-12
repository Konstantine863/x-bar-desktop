package xbar.desktop.model

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * T055–T057: после запуска установщика приложение выходит, только если помощник
 * ждёт его PID (Windows PowerShell / Linux sh). Портативный MSI Windows открывается
 * отдельным окном, и X-BAR продолжает работу.
 */
class UpdateExitRequiredTest {

    @Test
    fun helperWaitingForPidRequiresExit() {
        assertEquals(true, updateExitRequired(launched = true, exePath = "/opt/x-bar/bin/x-bar"))
        assertEquals(true, updateExitRequired(launched = true, exePath = "C:\\Program Files\\X-BAR\\X-BAR.exe"))
    }

    @Test
    fun portableMsiAndFailedLaunchKeepAppRunning() {
        // exePath == null: портативный MSI (Windows) либо запуск без jpackage-пути.
        assertEquals(false, updateExitRequired(launched = true, exePath = null))
        assertEquals(false, updateExitRequired(launched = false, exePath = "/opt/x-bar/bin/x-bar"))
        assertEquals(false, updateExitRequired(launched = false, exePath = null))
    }
}
