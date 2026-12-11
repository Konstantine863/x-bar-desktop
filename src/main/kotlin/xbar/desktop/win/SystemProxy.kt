package xbar.desktop.win

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import xbar.desktop.data.AppLog

/**
 * Системный прокси Windows (WinINet): HKCU\...\Internet Settings + уведомление wininet.
 * Поведение 1:1 с C:\X-BAR-windows\Core\SystemProxy.cs.
 */
object SystemProxy {

    private const val TAG = "Proxy"
    private const val KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings"
    private const val OVERRIDE = "<local>;127.*;10.*;172.16.*;192.168.*"
    private const val INTERNET_OPTION_SETTINGS_CHANGED = 39
    private const val INTERNET_OPTION_REFRESH = 37

    // wininet экспортирует только ANSI/W-варианты: InternetSetOptionW (или ...A).
    private interface WinInet : Library {
        fun InternetSetOptionW(hInternet: Pointer?, dwOption: Int, lpBuffer: Pointer?, dwBufferLength: Int): Boolean
    }

    private val wininet: WinInet by lazy { Native.load("wininet", WinInet::class.java) }

    /** Включён ли системный прокси (ProxyEnable == 1). */
    var enabled: Boolean
        get() = try {
            Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, KEY, "ProxyEnable") == 1
        } catch (_: Throwable) {
            false
        }
        set(value) {
            if (value) enable() else disable()
        }

    fun enable(host: String = "127.0.0.1", port: Int = 10809) {
        try {
            Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, KEY)
            Advapi32Util.registrySetIntValue(WinReg.HKEY_CURRENT_USER, KEY, "ProxyEnable", 1)
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, "ProxyServer", host + ":" + port)
            Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, KEY, "ProxyOverride", OVERRIDE)
            refresh()
            AppLog.i(TAG, "Системный прокси включён: " + host + ":" + port)
        } catch (t: Throwable) {
            AppLog.w(TAG, "Не удалось включить системный прокси: " + t.message)
            throw t
        }
    }

    fun disable() {
        try {
            Advapi32Util.registrySetIntValue(WinReg.HKEY_CURRENT_USER, KEY, "ProxyEnable", 0)
            refresh()
            AppLog.i(TAG, "Системный прокси выключен")
        } catch (t: Throwable) {
            AppLog.w(TAG, "Не удалось выключить системный прокси: " + t.message)
            throw t
        }
    }

    /** WinINet кэширует настройки — без этих вызовов смена не видна приложениям. */
    private fun refresh() {
        wininet.InternetSetOptionW(null, INTERNET_OPTION_SETTINGS_CHANGED, null, 0)
        wininet.InternetSetOptionW(null, INTERNET_OPTION_REFRESH, null, 0)
    }
}
