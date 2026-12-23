package xbar.desktop.cli

import kotlinx.coroutines.runBlocking
import xbar.desktop.core.XrayConfig
import xbar.desktop.core.XrayRunner
import xbar.desktop.core.LocalPorts
import xbar.desktop.data.InstanceLock
import xbar.desktop.data.Paths
import xbar.desktop.data.Profile
import xbar.desktop.data.Profiles
import xbar.desktop.model.Server
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess
import java.io.PrintStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

private const val NOT_FOUND = "Сервер не найден"

private sealed interface Lookup {
    data class Found(val server: Server) : Lookup
    data object NotFound : Lookup
    data class Ambiguous(val numbers: List<Int>) : Lookup
}

/** Номер — глобальный из list; имя — точное, без учёта регистра. */
private fun findServer(target: String, numbered: List<NumberedServer>): Lookup {
    target.toIntOrNull()?.let { number ->
        numbered.firstOrNull { it.number == number }?.let { return Lookup.Found(it.server) }
    }
    val matches = numbered.filter { it.server.name.equals(target, ignoreCase = true) }
    return when {
        matches.size == 1 -> Lookup.Found(matches.single().server)
        matches.size > 1 -> Lookup.Ambiguous(matches.map { it.number })
        else -> Lookup.NotFound
    }
}

internal fun connectServer(target: String, out: PrintStream, err: PrintStream): Int {
    val profile = Profiles.load(Paths.settingsFile)
    when (val lookup = findServer(target, numberedServers(profile))) {
        Lookup.NotFound -> {
            err.println(NOT_FOUND)
            err.println("Список серверов: x-bar cli list")
            return 1
        }
        is Lookup.Ambiguous -> {
            err.println("Несколько серверов с именем «" + target + "»: " + lookup.numbers.joinToString(", "))
            err.println("Укажите номер: x-bar cli connect <номер>")
            return 1
        }
        is Lookup.Found -> return startTunnel(lookup.server, profile, out, err)
    }
}

private fun startTunnel(server: Server, profile: Profile, out: PrintStream, err: PrintStream): Int {
    var settings = profile.settings
    val platform = Platforms.current
    if (!InstanceLock.acquire()) {
        err.println(CLI_ALREADY_RUNNING)
        return 1
    }
    val runner = XrayRunner()
    var coreStarted = false
    var proxyEnabled = false
    val cleaned = AtomicBoolean(false)
    // Идемпотентно: вызывается и из finally, и из shutdown hook (Ctrl+C).
    val cleanup = {
        if (cleaned.compareAndSet(false, true)) {
            if (coreStarted) runner.stop()
            if (proxyEnabled) {
                runCatching { platform.setSystemProxy(false, "127.0.0.1", settings.httpPort) }
            }
            InstanceLock.release()
        }
    }
    try {
        if (settings.useTun) {
            // Без прав молча на прокси не переключаемся: показываем причину от ОС.
            val access = platform.tunAccess()
            if (access !is TunAccess.Granted) {
                val reason = when (access) {
                    is TunAccess.Missing -> access.reason
                    is TunAccess.Unsupported -> access.reason
                    is TunAccess.Unknown -> access.reason
                    TunAccess.Granted -> ""
                }
                err.println("Режим TUN недоступен: " + reason)
                err.println("Включите режим Прокси в настройках или выдайте права TUN")
                return 1
            }
        }
        val groupServers = profile.servers
            .filter { it.providerId == server.providerId && it.group == server.group }
            .ifEmpty { listOf(server) }
        val provider = profile.providers.firstOrNull { it.id == server.providerId }
        val selection = runCatching {
            LocalPorts.select(settings, needHttp = settings.systemProxy && !settings.useTun)
        }.getOrElse {
            err.println(it.message ?: "Не удалось подобрать локальный порт")
            return 1
        }
        if (selection.changed) {
            settings = selection.settings
            runCatching { Profiles.save(profile.copy(settings = settings), Paths.settingsFile) }
            out.println(
                "Локальный порт был занят — выбран свободный: SOCKS " + settings.socksPort + ", HTTP " + settings.httpPort
            )
        }
        val config = XrayConfig.buildConfig(
            servers = groupServers,
            settings = settings,
            useTun = settings.useTun,
            provider = provider,
            apiPort = selection.apiPort,
        )
        val started = runBlocking { runner.start(config, selection.apiPort) }
        if (started.isFailure) {
            err.println(started.exceptionOrNull()?.message ?: "Ядро не запустилось")
            return 1
        }
        coreStarted = true
        if (!settings.useTun && settings.systemProxy) {
            val proxy = runCatching {
                platform.setSystemProxy(true, "127.0.0.1", settings.httpPort)
            }.getOrNull()
            when {
                proxy == null -> err.println(
                    "Системный прокси не включён — настройте его вручную: 127.0.0.1:" + settings.httpPort
                )
                !proxy.supported -> err.println(
                    "Системный прокси не поддерживается — настройте его вручную: 127.0.0.1:" + settings.httpPort
                )
                !proxy.ok -> err.println(
                    "Системный прокси не включён: " + (proxy.message ?: "неизвестная ошибка")
                )
                else -> proxyEnabled = true
            }
        }
        out.println("Сервер: " + server.name.ifBlank { "—" })
        out.println("SOCKS5 127.0.0.1:" + settings.socksPort)
        out.println("HTTP 127.0.0.1:" + settings.httpPort)
        out.println("Ctrl+C — отключиться")
        out.flush()
        Runtime.getRuntime().addShutdownHook(Thread({ cleanup() }, "xbar-cli-shutdown"))
        CountDownLatch(1).await()
        return 0
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        return 1
    } catch (e: Exception) {
        err.println(e.message ?: "Не удалось подключиться")
        return 1
    } finally {
        cleanup()
    }
}
