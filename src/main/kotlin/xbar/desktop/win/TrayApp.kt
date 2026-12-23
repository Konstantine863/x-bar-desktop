package xbar.desktop.win

import java.awt.Image
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities
import xbar.desktop.data.AppLog

/**
 * Значок в системном трее на AWT; меню — своё окно в палитре приложения.
 * Всплывающие уведомления — balloon-сообщения значка (showMessage, например ответ помощника).
 */
object TrayApp {

    /** Что делать при закрытии окна. */
    enum class CloseAction { HIDE, EXIT }

    /** Без значка скрытое окно оставило бы процесс без окна и без способа вернуть его — выходим. */
    fun closeAction(trayAvailable: Boolean, closeToTray: Boolean = true): CloseAction =
        if (trayAvailable && closeToTray) CloseAction.HIDE else CloseAction.EXIT

    private var icon: TrayIcon? = null

    /** Значок установлен. */
    val available: Boolean get() = icon != null

    /**
     * @param onMenu запрос меню по правому клику: экранные координаты значка.
     * @param systemTray тестовый шов: подмена трея, который бросает AWTException.
     * @return true, если значок установлен; любое исключение AWT — false и без значка.
     */
    fun install(
        image: Image,
        tooltip: String,
        onOpen: () -> Unit,
        onMenu: (Int, Int) -> Unit,
        systemTray: () -> SystemTray = { SystemTray.getSystemTray() },
    ): Boolean {
        if (icon != null) return true
        if (!runCatching { SystemTray.isSupported() }.getOrDefault(false)) return false
        return runCatching {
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
            systemTray().add(trayIcon)
            icon = trayIcon
            true
        }.getOrElse { e ->
            icon = null
            AppLog.w("Tray", "Трей не установлен: " + (e.message ?: e.javaClass.simpleName))
            false
        }
    }

    fun setTooltip(text: String) {
        icon?.toolTip = text.take(127)
    }

    /** Balloon-уведомление (например, готовый ответ помощника): без значка — тихий пропуск. */
    fun showMessage(title: String, text: String) {
        runCatching { icon?.displayMessage(title, text, TrayIcon.MessageType.INFO) }
    }

    fun remove() {
        TrayMenuWindow.hide()
        icon?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        icon = null
    }
}
