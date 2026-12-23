package xbar.desktop.win

import java.awt.AWTException
import java.awt.SystemTray
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T048/T050: трей не должен ронять приложение. При любом сбое install возвращает false
 * и не оставляет значок; без значка закрытие окна завершает процесс, а не прячет окно навсегда.
 */
class TrayFallbackTest {

    private fun image(): BufferedImage = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)

    @Test
    fun installFailureReturnsFalseAndKeepsNoIcon() {
        var trayRequested = false
        val result = runCatching {
            TrayApp.install(
                image = image(),
                tooltip = "X-BAR",
                onOpen = {},
                onMenu = { _, _ -> },
                systemTray = {
                    trayRequested = true
                    throw AWTException("нет трея")
                },
            )
        }
        assertTrue(result.isSuccess, "install не должен бросать: ${result.exceptionOrNull()}")
        assertFalse(result.getOrThrow(), "при сбое трея install возвращает false")
        assertFalse(TrayApp.available, "после сбоя значка нет")
        if (SystemTray.isSupported()) {
            assertTrue(trayRequested, "исключение SystemTray.add поймано внутри runCatching")
        }
    }

    @Test
    fun closeHidesWithTrayAndExitsWithout() {
        assertEquals(TrayApp.CloseAction.HIDE, TrayApp.closeAction(trayAvailable = true))
        assertEquals(TrayApp.CloseAction.EXIT, TrayApp.closeAction(trayAvailable = false))
        assertEquals(TrayApp.CloseAction.EXIT, TrayApp.closeAction(trayAvailable = true, closeToTray = false))
    }
}
