package xbar.desktop.core

import xbar.desktop.data.Settings
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket

/**
 * Свободные локальные порты для ядра: socks, http (если он нужен) и stats API.
 * Перед запуском проверяем, что порт реально можно занять на 127.0.0.1: так ловятся
 * и чужие процессы, и зарезервированные Windows диапазоны (excludedportrange).
 */
internal data class PortSelection(
    val settings: Settings,
    val apiPort: Int,
    val changed: Boolean,
)

internal object LocalPorts {

    fun canBind(port: Int): Boolean = try {
        ServerSocket().use { socket ->
            socket.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
        }
        true
    } catch (_: Exception) {
        false
    }

    fun select(
        settings: Settings,
        needHttp: Boolean,
        preferredApi: Int = XrayRunner.API_PORT,
        isFree: (Int) -> Boolean = ::canBind,
    ): PortSelection {
        val httpNeeded = needHttp || settings.httpInbound
        // Сначала socks, но не отбираем у HTTP его настроенный порт, если он свободен.
        val httpPreferred = if (httpNeeded && settings.httpPort != settings.socksPort) settings.httpPort else null
        val socks = if (isUsable(settings.socksPort) && isFree(settings.socksPort)) {
            settings.socksPort
        } else {
            nextFree(settings.socksPort, setOfNotNull(httpPreferred), isFree)
        }
        val http = when {
            !httpNeeded -> settings.httpPort
            isUsable(settings.httpPort) && settings.httpPort != socks && isFree(settings.httpPort) -> settings.httpPort
            else -> nextFree(settings.httpPort, setOf(socks), isFree)
        }
        val used = buildSet {
            add(socks)
            if (httpNeeded) add(http)
        }
        val api = if (isUsable(preferredApi) && preferredApi !in used && isFree(preferredApi)) {
            preferredApi
        } else {
            nextFree(preferredApi, used, isFree)
        }
        val nextSettings = settings.copy(socksPort = socks, httpPort = http)
        return PortSelection(nextSettings, api, changed = nextSettings != settings)
    }

    private fun isUsable(port: Int): Boolean = port in 1..65535

    private fun nextFree(preferred: Int, used: Set<Int>, isFree: (Int) -> Boolean): Int {
        val start = if (preferred in 1024..65535) preferred else Settings().socksPort
        for (port in start..65535) {
            if (port !in used && isFree(port)) return port
        }
        for (port in 1024 until start) {
            if (port !in used && isFree(port)) return port
        }
        error("Нет свободного локального порта")
    }
}
