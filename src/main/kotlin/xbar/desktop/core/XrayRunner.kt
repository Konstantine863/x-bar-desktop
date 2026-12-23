package xbar.desktop.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import xbar.desktop.data.AppLog
import xbar.desktop.data.Paths
import xbar.desktop.platform.Platforms
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Процесс ядра: конфиг в пользовательском dataDir/run.json → xray run -c <абсолютный путь>,
 * рабочий каталог — core (geo-ассеты через XRAY_LOCATION_ASSET).
 * Аналог XrayRunner.cs и Android XrayEngine, но без Libv2ray/VpnService.
 * Процесс один на приложение (контракт core-process.md), поэтому состояние — в companion.
 */
class XrayRunner {

    fun isRunning(): Boolean = synchronized(lock) { process?.isAlive == true }

    /**
     * Записывает конфиг и запускает ядро; ждёт готовности stats API до 5 с.
     * При ошибке частичный запуск снимается — процесс не остаётся висеть.
     */
    suspend fun start(configJson: String, apiPort: Int = API_PORT): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val exe = Platforms.current.coreExecutable
            if (!Files.exists(exe)) throw IllegalStateException("Ядро не найдено: " + exe)
            synchronized(lock) {
                val existing = process
                if (existing != null && existing.isAlive) throw IllegalStateException("Ядро уже запущено")
                process = null
            }
            // UTF-8 без BOM: ядро не переносит BOM в начале JSON.
            Files.write(
                Paths.runJson,
                configJson.toByteArray(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
            )
            AppLog.i(TAG, "Запуск ядра: " + exe)

            val started = try {
                val builder = ProcessBuilder(command(exe, Paths.runJson))
                    .directory(Paths.coreDir.toFile())
                    // Без окна консоли: stdin закрыт, stdout+stderr слиты в один поток чтения.
                    .redirectErrorStream(true)
                // После разделения core geoip.dat лежит не рядом с xray.exe (core/common).
                geoAssetDir(Paths.coreDir, Platforms.current.appRoot)?.let {
                    builder.environment()[ASSET_ENV] = it.toString()
                }
                builder.start()
            } catch (t: IOException) {
                throw IllegalStateException("Ядро не запустилось: " + t.message, t)
            }
            synchronized(lock) { process = started }
            activeApiPort = apiPort
            pumpLines(started)

            val apiOk = awaitReady(started, apiPort)
            if (!apiOk) {
                val text = errorText(started)
                stopCore()
                throw IllegalStateException(text)
            }
            AppLog.i(TAG, "Ядро запущено (pid=" + started.pid() + ")")
        }
    }

    /** Остановка процесса и его дерева; ждём до 3000 мс, потом убиваем принудительно. */
    fun stop() = stopCore()

    private suspend fun awaitReady(started: Process, apiPort: Int): Boolean {
        val deadline = System.currentTimeMillis() + READY_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!started.isAlive) return false
            if (apiResponds(apiPort)) return true
            delay(100)
        }
        if (!started.isAlive) return false
        // Ядро живо, но API молчит: туннель при этом скорее всего работает.
        AppLog.w(TAG, "stats API не ответил за " + READY_TIMEOUT_MS / 1000 + " с, продолжаем без статистики")
        return true
    }

    private fun apiResponds(apiPort: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(SOCKS_HOST, apiPort), 300) }
        true
    } catch (_: IOException) {
        false
    }

    /** Строки ядра → xray.log с меткой времени и маскированием секретов. */
    private fun pumpLines(started: Process) {
        val thread = Thread({
            try {
                started.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        appendCoreLog(line)
                    }
                }
            } catch (_: IOException) {
                // процесс завершился — поток чтения больше не нужен
            }
        }, "xray-log").apply {
            isDaemon = true
        }
        logThread = thread
        thread.start()
    }

    private fun appendCoreLog(line: String) {
        val text = line.trimEnd()
        if (text.isEmpty()) return
        rememberLine(text)
        synchronized(logLock) {
            try {
                Files.createDirectories(Paths.dataDir)
                val entry = LocalTime.now().format(TIME_FMT) + " " + mask(text) + "\r\n"
                Files.write(
                    Paths.xrayLog,
                    entry.toByteArray(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND,
                )
            } catch (_: Throwable) {
                // журнал ядра не должен ронять приложение (и не должен рвать чтение stdout ядра)
            }
        }
    }

    private fun rememberLine(line: String) {
        synchronized(recentLock) {
            recent.addLast(line)
            while (recent.size > RECENT_LINES) recent.removeFirst()
        }
    }

    /** Последняя строка журнала ядра — в текст ошибки запуска. */
    private fun errorText(started: Process): String {
        // Процесс уже мёртв, но поток чтения мог не успеть забрать последние строки —
        // без этого в сообщение попадал баннер версии вместо самой ошибки.
        logThread?.let { runCatching { it.join(300) } }
        val code = runCatching { started.exitValue() }.getOrNull()
        val base = if (code != null) {
            "Ядро завершилось (код " + code + ")"
        } else {
            "Ядро не ответило за " + READY_TIMEOUT_MS / 1000 + " с"
        }
        val tail = synchronized(recentLock) { recent.lastOrNull { it.isNotBlank() } }
        return if (tail.isNullOrBlank()) base else base + ": " + tail
    }

    /** Маскируем UUID и ссылки конфигураций — в журнале не должно быть секретов. */
    private fun mask(text: String): String {
        val noUuid = UUID_RE.replace(text) { match -> match.value.take(8) + "…" }
        return LINK_RE.replace(noUuid) { match -> match.groupValues[1] + "://…" }
    }

    companion object {
        private const val TAG = "Xray"

        /** Порт stats API ядра: по нему проверяем готовность, его же опрашивает StatsClient. */
        const val API_PORT = 10085

        /** Фактический порт stats API текущего запуска (может отличаться от API_PORT). */
        @Volatile
        var activeApiPort: Int = API_PORT
            private set

        /** Команда запуска ядра; list-форма нужна для путей с пробелами и для Linux (T014). */
        internal fun command(exe: Path, config: Path): List<String> =
            listOf(exe.toString(), "run", "-c", config.toAbsolutePath().toString())

        /** Переменная Xray с каталогом geo-ассетов (geoip.dat, geosite.dat). */
        private const val ASSET_ENV = "XRAY_LOCATION_ASSET"

        /**
         * Каталог для XRAY_LOCATION_ASSET: после разделения core на common/windows
         * geoip.dat лежит не рядом с xray.exe (core/common, resources/common/core).
         * null — ассет уже рядом с ядром или не найден: переменную не выставляем,
         * ядро берёт ассеты из своего каталога.
         */
        internal fun geoAssetDir(coreDir: Path, appRoot: Path): Path? {
            if (Files.isRegularFile(coreDir.resolve("geoip.dat"))) return null
            return listOf(
                appRoot.resolve("core").resolve("common"),
                appRoot.resolve("resources").resolve("common").resolve("core"),
                appRoot.resolve("app").resolve("resources").resolve("common").resolve("core"),
                appRoot.resolve("resources").resolve("core"),
                appRoot.resolve("app").resolve("resources").resolve("core"),
            ).firstOrNull { Files.isRegularFile(it.resolve("geoip.dat")) }
        }

        private const val SOCKS_HOST = "127.0.0.1"
        private const val READY_TIMEOUT_MS = 5_000L
        private const val STOP_TIMEOUT_MS = 3_000L
        private const val RECENT_LINES = 20
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")

        private val lock = Any()
        private val logLock = Any()
        private val recentLock = Any()
        private val recent = ArrayDeque<String>()

        @Volatile
        private var process: Process? = null

        /** Поток чтения журнала ядра: перед чтением хвоста ждём, пока он допишет последние строки. */
        @Volatile
        private var logThread: Thread? = null

        private val UUID_RE =
            Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""")
        // Группа 1 — схема: по ней и маскируем остальное в mask().
        private val LINK_RE = Regex("""\b(vless|vmess|trojan|ss|socks)://\S+""")

        init {
            // Остановка при выходе приложения: ядро не должно пережить GUI.
            runCatching {
                Runtime.getRuntime().addShutdownHook(
                    Thread({ runCatching { stopCore() } }, "xray-shutdown")
                )
            }
        }

        private fun stopCore() {
            val started: Process?
            synchronized(lock) {
                started = process
                process = null
            }
            if (started == null) return
            try {
                val children = ArrayList<ProcessHandle>()
                runCatching { started.descendants().forEach { children.add(it) } }
                if (started.isAlive) started.destroy()
                if (!started.waitFor(STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    children.forEach { runCatching { it.destroyForcibly() } }
                    started.destroyForcibly()
                    started.waitFor(1_000, TimeUnit.MILLISECONDS)
                }
                AppLog.i(TAG, "Ядро остановлено")
            } catch (t: Throwable) {
                AppLog.w(TAG, "Остановка ядра: " + t.javaClass.simpleName + ": " + t.message)
            } finally {
                runCatching { started.inputStream.close() }
            }
        }
    }
}
