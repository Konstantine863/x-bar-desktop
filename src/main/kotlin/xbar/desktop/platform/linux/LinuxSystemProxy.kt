package xbar.desktop.platform.linux

import xbar.desktop.data.AppLog
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.ProcessCommandRunner
import xbar.desktop.platform.ProxyResult

/**
 * Системный прокси Linux (research.md §5): GNOME — gsettings, KDE — kwriteconfig + dbus-send.
 *
 * Схема определяется пробой штатной утилиты чтения: `gsettings` или `kreadconfig5/6`.
 * Если ни одной нет — `supported=false`, UI предупреждает, локальный прокси продолжает работать.
 * Перед первым изменением текущие настройки запоминаются, выключение возвращает их: без этого
 * теряются чужие настройки пользователя. Все команды — `List<String>`, shell не участвует.
 *
 * ponytail: снимок настроек живёт в памяти (data-model.md: новые сущности не сериализуются);
 * после перезапуска приложения прежние настройки не вернуть — понадобится файл состояния
 * и правка data-model.md.
 */
class LinuxSystemProxy(
    paths: LinuxPaths,
    private val runner: CommandRunner = ProcessCommandRunner,
    private val desktop: String? = System.getenv("XDG_CURRENT_DESKTOP"),
) {
    internal sealed interface Backend {
        data object Gnome : Backend
        data class Kde(val version: Int) : Backend
    }

    private data class Snapshot(val backend: Backend, val values: List<Pair<String, String>>)

    /** Прежние настройки пользователя; null — мы ничего не меняли (или уже вернули). */
    private var snapshot: Snapshot? = null

    /** Прокси включал именно этот экземпляр: без этого флага выключение затирало бы чужие настройки. */
    private var applied = false

    /** Мы уже трогали настройки в этом сеансе: повторное выключение остаётся идемпотентным. */
    private var touched = false

    private val detected: Backend? by lazy { detect() }

    val supported: Boolean get() = detected != null

    fun apply(enabled: Boolean, host: String, port: Int): ProxyResult {
        val backend = detected ?: return ProxyResult(false, false, NO_BACKEND)
        if (!enabled) return disable(backend)
        if (host.isBlank() || port !in 1..65535) {
            return ProxyResult(false, true, "Некорректный адрес системного прокси: " + host + ":" + port)
        }
        return enable(backend, host, port)
    }

    /** Снять прокси X-BAR и вернуть настройки, которые были до него. */
    fun restore(): ProxyResult {
        val backend = detected ?: return ProxyResult(false, false, NO_BACKEND)
        return disable(backend)
    }

    private fun enable(backend: Backend, host: String, port: Int): ProxyResult {
        if (saveSnapshot(backend) == null) {
            return ProxyResult(false, true, "Не удалось прочитать текущие настройки прокси — изменение отменено")
        }
        val failure = runAll(enableCommands(backend, host, port))
        if (failure == null) {
            applied = true
            touched = true
            AppLog.i(TAG, "Системный прокси включён: " + host + ":" + port + " (" + backendName(backend) + ")")
            return ProxyResult(true, true)
        }
        // Полу-настроенный прокси хуже выключенного: возвращаем то, что было.
        snapshot?.let { runAll(restoreCommands(it)) }
        snapshot = null
        applied = false
        AppLog.w(TAG, "Системный прокси не включён: " + failure)
        return ProxyResult(false, true, failure)
    }

    private fun disable(backend: Backend): ProxyResult {
        val saved = snapshot
        if (saved == null && !applied && !touched) {
            // X-BAR прокси не включал: чужие настройки (в т.ч. ручной прокси) не трогаем.
            AppLog.i(TAG, "Системный прокси X-BAR не включался — настройки не менялись")
            return ProxyResult(true, true)
        }
        val commands = if (saved != null && saved.backend == backend) {
            restoreCommands(saved)
        } else {
            offCommands(backend)
        }
        val failure = runAll(commands)
        if (failure != null) {
            AppLog.w(TAG, "Системный прокси не выключен: " + failure)
            return ProxyResult(false, true, failure)
        }
        if (saved != null && saved.backend == backend) snapshot = null
        applied = false
        touched = true
        AppLog.i(
            TAG,
            if (saved != null && saved.backend == backend) "Системный прокси выключен, настройки восстановлены"
            else "Системный прокси выключен",
        )
        return ProxyResult(true, true)
    }

    private fun saveSnapshot(backend: Backend): Snapshot? {
        snapshot?.let { if (it.backend == backend) return it }
        val values = readCurrent(backend) ?: return null
        return Snapshot(backend, values).also { snapshot = it }
    }

    private fun readCurrent(backend: Backend): List<Pair<String, String>>? = when (backend) {
        Backend.Gnome -> GNOME_KEYS.map { (schema, key) ->
            val result = runner.run(listOf("gsettings", "get", schema, key))
            if (result.code != 0) return null
            (schema + " " + key) to result.stdout.trim()
        }
        is Backend.Kde -> KDE_KEYS.map { key ->
            val result = runner.run(kdeRead(backend.version, key))
            if (result.code != 0) return null
            key to result.stdout.trim()
        }
    }

    private fun enableCommands(backend: Backend, host: String, port: Int): List<List<String>> = when (backend) {
        Backend.Gnome -> listOf(
            gnomeSet("org.gnome.system.proxy", "mode", gvariant("manual")),
            gnomeSet("org.gnome.system.proxy.http", "host", gvariant(host)),
            gnomeSet("org.gnome.system.proxy.http", "port", port.toString()),
            gnomeSet("org.gnome.system.proxy.https", "host", gvariant(host)),
            gnomeSet("org.gnome.system.proxy.https", "port", port.toString()),
            gnomeSet("org.gnome.system.proxy.socks", "host", gvariant(host)),
            gnomeSet("org.gnome.system.proxy.socks", "port", port.toString()),
            gnomeSet("org.gnome.system.proxy", "ignore-hosts", gvariantList(GNOME_BYPASS)),
        )
        is Backend.Kde -> listOf(
            kdeWrite(backend.version, "ProxyType", "1"),
            kdeWrite(backend.version, "httpProxy", "http://" + host + " " + port),
            kdeWrite(backend.version, "httpsProxy", "http://" + host + " " + port),
            kdeWrite(backend.version, "socksProxy", "socks://" + host + " " + port),
            kdeWrite(backend.version, "NoProxyFor", KDE_BYPASS),
            kdeReload(),
        )
    }

    private fun offCommands(backend: Backend): List<List<String>> = when (backend) {
        Backend.Gnome -> listOf(gnomeSet("org.gnome.system.proxy", "mode", gvariant("none")))
        is Backend.Kde -> listOf(kdeWrite(backend.version, "ProxyType", "0"), kdeReload())
    }

    private fun restoreCommands(saved: Snapshot): List<List<String>> = when (val backend = saved.backend) {
        Backend.Gnome -> saved.values.map { (key, value) ->
            val parts = key.split(" ", limit = 2)
            gnomeSet(parts[0], parts[1], value)
        }
        is Backend.Kde -> saved.values.map { (key, value) ->
            kdeWrite(backend.version, key, value.ifBlank { null })
        } + listOf(kdeReload())
    }

    private fun runAll(commands: List<List<String>>): String? {
        for (command in commands) {
            val result = runner.run(command)
            if (result.code != 0) return describe(command, result)
        }
        return null
    }

    private fun describe(command: List<String>, result: CommandResult): String {
        val detail = (result.stderr.ifBlank { result.stdout }).trim().take(200)
        return command.joinToString(" ") + " → код " + result.code + if (detail.isEmpty()) "" else ": " + detail
    }

    private fun detect(): Backend? {
        val kdeFirst = listOf("KDE", "LXQt").any { desktop?.contains(it, ignoreCase = true) == true }
        return if (kdeFirst) kde() ?: gnome() else gnome() ?: kde()
    }

    private fun gnome(): Backend? =
        if (runner.run(listOf("gsettings", "get", "org.gnome.system.proxy", "mode")).code == 0) Backend.Gnome else null

    private fun kde(): Backend? = KDE_VERSIONS
        .firstOrNull { runner.run(kdeRead(it, "ProxyType")).code == 0 }
        ?.let { Backend.Kde(it) }

    private fun backendName(backend: Backend): String = when (backend) {
        Backend.Gnome -> "GNOME"
        is Backend.Kde -> "KDE " + backend.version
    }

    private fun gnomeSet(schema: String, key: String, value: String): List<String> =
        listOf("gsettings", "set", schema, key, value)

    private fun kdeRead(version: Int, key: String): List<String> =
        listOf("kreadconfig" + version, "--file", KIOSLAVERC, "--group", KDE_GROUP, "--key", key)

    /** KDE хранит значение в kioslaverc; пустое значение пользователя — удаляем ключ (--delete). */
    private fun kdeWrite(version: Int, key: String, value: String?): List<String> =
        listOf("kwriteconfig" + version, "--file", KIOSLAVERC, "--group", KDE_GROUP, "--key", key) +
            (value?.let { listOf(it) } ?: listOf("--delete"))

    /** KIO кэширует kioslaverc: без сигнала новые настройки не подхватятся приложениями. */
    private fun kdeReload(): List<String> = listOf(
        "dbus-send", "--session", "--type=signal", "/KIO/Scheduler",
        "org.kde.KIO.Scheduler.reparseSlaveConfiguration", "string:\"\"",
    )

    /** Строка GVariant для gsettings: кавычки и обратные слэши экранируются. */
    private fun gvariant(value: String): String =
        "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"

    private fun gvariantList(values: List<String>): String =
        values.joinToString(", ", prefix = "[", postfix = "]") { gvariant(it) }

    private companion object {
        const val TAG = "ProxyLinux"
        const val KIOSLAVERC = "kioslaverc"
        const val KDE_GROUP = "Proxy Settings"
        const val NO_BACKEND =
            "Системный прокси не поддерживается: не найден gsettings (GNOME) или kwriteconfig (KDE)"

        val KDE_VERSIONS = listOf(6, 5)

        /** Порядок важен для восстановления: mode ставим последним, чтобы прокси не моргал пустым. */
        val GNOME_KEYS = listOf(
            "org.gnome.system.proxy.http" to "host",
            "org.gnome.system.proxy.http" to "port",
            "org.gnome.system.proxy.https" to "host",
            "org.gnome.system.proxy.https" to "port",
            "org.gnome.system.proxy.socks" to "host",
            "org.gnome.system.proxy.socks" to "port",
            "org.gnome.system.proxy" to "ignore-hosts",
            "org.gnome.system.proxy" to "mode",
        )

        val KDE_KEYS = listOf("ProxyType", "httpProxy", "httpsProxy", "socksProxy", "NoProxyFor")

        /** Как ProxyOverride на Windows: локальные и частные сети не идут в прокси. */
        val GNOME_BYPASS = listOf("localhost", "127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")
        const val KDE_BYPASS = "localhost,127.0.0.1,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16"
    }
}
