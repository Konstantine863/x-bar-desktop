package xbar.desktop.win

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Window
import xbar.desktop.data.AppLog

private interface Dwmapi : Library {
    fun DwmSetWindowAttribute(hwnd: Pointer, attr: Int, value: Pointer, size: Int): Int
}

/** Тёмная шапка нативного окна Windows: иначе AWT рисует белый заголовок поверх тёмной темы. */
object TitleBar {

    private val isWindows = System.getProperty("os.name").lowercase().contains("win")

    private val dwm: Dwmapi? by lazy {
        runCatching { Native.load("dwmapi", Dwmapi::class.java) }.getOrNull()
    }

    /** true, если атрибут применился (или окно уже в нужном режиме). */
    fun applyDarkMode(window: Window, dark: Boolean): Boolean {
        if (!isWindows) return false
        val api = dwm ?: return false
        val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return false
        val value = IntByReference(if (dark) 1 else 0).pointer
        // 20 — Windows 10 20H1+, 19 — сборки постарше.
        val ok = api.DwmSetWindowAttribute(hwnd, 20, value, 4) == 0 ||
            api.DwmSetWindowAttribute(hwnd, 19, value, 4) == 0
        if (!ok) {
            AppLog.w("TitleBar", "Не удалось включить тёмную шапку окна")
        } else {
            window.repaint()
        }
        return ok
    }
}
