package xbar.desktop.win

import java.awt.Image
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities

/**
 * Значок в системном трее на AWT; меню — своё окно в палитре приложения.
 * Всплывающих уведомлений на десктопе нет: уведомления остаются на телефоне.
 */
object TrayApp {

    private var icon: TrayIcon? = null

    /** Значок установлен. */
    val available: Boolean get() = icon != null

    /**
     * @param onMenu запрос меню по правому клику: экранные координаты значка.
     * @return true, если значок установлен.
     */
    fun install(image: Image, tooltip: String, onOpen: () -> Unit, onMenu: (Int, Int) -> Unit): Boolean {
        if (!SystemTray.isSupported()) return false
        val trayIcon = TrayIcon(image, tooltip.take(127))
        trayIcon.isImageAutoSize = true
        trayIcon.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                if (e.isPopupTrigger || SwingUtilities.isRightMouseButton(e)) return
                SwingUtilities.invokeLater {
                    TrayMenuWindow.hide()
                    onOpen()
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                if (!e.isPopupTrigger && !SwingUtilities.isRightMouseButton(e)) return
                val x = e.x
                val y = e.y
                SwingUtilities.invokeLater { onMenu(x, y) }
            }
        })
        return runCatching { SystemTray.getSystemTray().add(trayIcon) }
            .onSuccess { icon = trayIcon }
            .isSuccess
    }

    fun setTooltip(text: String) {
        icon?.toolTip = text.take(127)
    }

    fun remove() {
        TrayMenuWindow.hide()
        icon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        icon = null
    }
}
