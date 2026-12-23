package xbar.desktop.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import xbar.desktop.data.AppLog
import xbar.desktop.data.Paths
import xbar.desktop.data.Settings
import xbar.desktop.model.Server
import xbar.desktop.platform.Platforms
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

private const val TAG = "Ping"
private const val SOCKS_HOST = "127.0.0.1"

/** Одиночные бюджеты замеров (п. «Пинг» контракта core-process.md). */
private const val TCP_TIMEOUT_MS = 1500
private const val PROXY_TIMEOUT_MS = 3500
private const val GROUP_SAMPLE = 4
private const val MAX_PARALLEL_ENGINES = 6
private const val PING_PORT_BASE = 15000
private const val PING_PORT_RANGE = 20000
private const val ENGINE_START_TIMEOUT_MS = 4_000L
private const val DEFAULT_PING_URL = "https://www.gstatic.com/generate_204"
private const val GET_BODY_LIMIT = 65_536

/**
 * Пинг узла: пять методов Android-версии (proxy-head, proxy-get, tcp, icmp, tunnel).
 * Числа и порядок проверок повторяют ServerListScreen/NetUtils, отличаются только
 * десктопные эквиваленты: native measureOutboundDelay ядра недоступен, поэтому
 * proxy-head/proxy-get — обычный HTTP HEAD/GET через туннель (SOCKS) или напрямую.
 */
object PingService {

    // Без нативного HttpURLConnection SOCKS-latency недоступна, а «системный прокси» —
    // это WinINet: включаем чтение системных настроек для прямых запросов.
    private val systemProxies: Unit by lazy {
        System.setProperty("java.net.useSystemProxies", "true")
        Unit
    }

    private val xrayGate = Semaphore(MAX_PARALLEL_ENGINES)
    private val portSeq = AtomicInteger(PING_PORT_BASE)

    /** Равномерная выборка из группы: не больше sampleSize узлов (как GroupPinger на Android). */
    internal fun sampleServers(servers: List<Server>, sampleSize: Int = GROUP_SAMPLE): List<Server> {
        if (servers.size <= sampleSize) return servers
        if (sampleSize <= 1) return listOf(servers.first())
        return (0 until sampleSize)
            .map { i -> servers[i * (servers.size - 1) / (sampleSize - 1)] }
            .distinct()
    }

    /**
     * Пинг группы: для proxy-head/proxy-get — выборка до 4 узлов через один временный Xray
     * (каждый узел на своём SOCKS-порту), наружу отдаётся минимальный успешный результат.
     * Для остальных методов — замер представителя группы, как раньше.
     */
    suspend fun probeGroup(servers: List<Server>, settings: Settings): Int? {
        if (servers.isEmpty()) return null
        val method = normalizeMethod(settings.pingMethod)
        if (method != "proxy-head" && method != "proxy-get") {
            return ping(servers.first(), settings.copy(pingMethod = method), XrayRunner().isRunning())
        }
        val url = pingTargetUrl(settings)
        val httpMethod = if (method == "proxy-get") "GET" else "HEAD"
        val timeoutMs = (settings.pingTimeout.coerceIn(5, 30) * 1000L).coerceAtMost(5_000L).toInt()
        val sample = sampleServers(servers)
        val outcome = xrayGate.withPermit {
            probeSample(sample, url, httpMethod, timeoutMs, "single")
        }
        if (outcome.started) return outcome.value
        AppLog.w(TAG, "[PING] группа: Xray не поднялся, замеряю выборку по одному")
        return coroutineScope {
            sample.map { server ->
                async(Dispatchers.IO) { probeSingle(server, url, httpMethod, timeoutMs, "single") }
            }.awaitAll()
        }.filterNotNull().filter { it > 0 }.minOrNull()
    }

    private data class ProbeOutcome(val started: Boolean, val value: Int?)

    private suspend fun probeSample(
        sample: List<Server>,
        url: String,
        method: String,
        timeoutMs: Int,
        mode: String,
    ): ProbeOutcome {
        val ports = sample.map { allocatePingPort() }
        val config = runCatching { XrayCore.buildPingConfig(sample, ports) }.getOrElse {
            AppLog.w(TAG, "[PING] конфиг группы не собран: " + it.message)
            return ProbeOutcome(false, null)
        }
        val engine = startEngine(config, ports) ?: return ProbeOutcome(false, null)
        return try {
            val values = coroutineScope {
                sample.mapIndexed { index, server ->
                    async(Dispatchers.IO) {
                        val ms = httpProbe(url, method, ports[index], timeoutMs, mode, "через SOCKS ${ports[index]}")
                        AppLog.i(
                            TAG,
                            "[PING] ${server.name} ${server.address}:${server.port} $method -> ${ms ?: "н/д"} мс (порт=${ports[index]})"
                        )
                        ms
                    }
                }.awaitAll()
            }
            ProbeOutcome(true, values.filterNotNull().filter { it > 0 }.minOrNull())
        } finally {
            stopEngine(engine)
        }
    }

    private suspend fun probeSingle(
        server: Server,
        url: String,
        method: String,
        timeoutMs: Int,
        mode: String,
    ): Int? = xrayGate.withPermit {
        val port = allocatePingPort()
        val config = runCatching { XrayCore.buildConfig(server, port) }.getOrElse {
            AppLog.w(TAG, "[PING] ${server.name}: конфиг не собран: " + it.message)
            return@withPermit null
        }
        val engine = startEngine(config, listOf(port)) ?: return@withPermit null
        try {
            val ms = httpProbe(url, method, port, timeoutMs, mode, "через SOCKS $port")
            AppLog.i(TAG, "[PING] ${server.name} ${server.address}:${server.port} $method -> ${ms ?: "н/д"} мс (порт=$port)")
            ms
        } finally {
            stopEngine(engine)
        }
    }

    private fun allocatePingPort(): Int {
        repeat(64) {
            val candidate = PING_PORT_BASE + Math.floorMod(portSeq.getAndIncrement(), PING_PORT_RANGE)
            try {
                ServerSocket().use { it.bind(InetSocketAddress(SOCKS_HOST, candidate)) }
                return candidate
            } catch (_: IOException) {
                // занят — пробуем следующий
            }
        }
        return ServerSocket(0).use { it.localPort }
    }

    private class PingEngine(val process: Process, val configFile: Path)

    private suspend fun startEngine(configJson: String, ports: List<Int>): PingEngine? = withContext(Dispatchers.IO) {
        val exe = Platforms.current.coreExecutable
        if (!Files.exists(exe)) {
            AppLog.w(TAG, "[PING] ядро не найдено: " + exe)
            return@withContext null
        }
        val configFile = try {
            Files.createTempFile("xbar-ping-", ".json")
        } catch (t: Throwable) {
            AppLog.w(TAG, "[PING] временный конфиг не создан: " + t.message)
            return@withContext null
        }
        try {
            Files.write(
                configFile,
                configJson.toByteArray(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
            )
            val builder = ProcessBuilder(XrayRunner.command(exe, configFile))
                .directory(Paths.coreDir.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            XrayRunner.geoAssetDir(Paths.coreDir, Platforms.current.appRoot)?.let {
                builder.environment()["XRAY_LOCATION_ASSET"] = it.toString()
            }
            val process = try {
                builder.start()
            } catch (t: IOException) {
                AppLog.w(TAG, "[PING] ядро не запустилось: " + t.message)
                runCatching { Files.deleteIfExists(configFile) }
                return@withContext null
            }
            val deadline = System.currentTimeMillis() + ENGINE_START_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                if (!process.isAlive) {
                    AppLog.w(TAG, "[PING] ядро завершилось при старте (код " + process.exitValue() + ")")
                    stopProcess(process)
                    runCatching { Files.deleteIfExists(configFile) }
                    return@withContext null
                }
                if (ports.all { portReady(it) }) return@withContext PingEngine(process, configFile)
                delay(50)
            }
            AppLog.w(TAG, "[PING] ядро не открыло SOCKS-порты за " + ENGINE_START_TIMEOUT_MS + " мс")
            stopProcess(process)
            runCatching { Files.deleteIfExists(configFile) }
            null
        } catch (t: Throwable) {
            AppLog.w(TAG, "[PING] ошибка запуска ядра: " + t.javaClass.simpleName + ": " + t.message)
            runCatching { Files.deleteIfExists(configFile) }
            null
        }
    }

    private suspend fun stopEngine(engine: PingEngine) {
        withContext(NonCancellable + Dispatchers.IO) {
            stopProcess(engine.process)
            runCatching { Files.deleteIfExists(engine.configFile) }
        }
    }

    private fun stopProcess(process: Process) {
        runCatching {
            val children = ArrayList<ProcessHandle>()
            process.descendants().forEach { children.add(it) }
            if (process.isAlive) process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) {
                children.forEach { runCatching { it.destroyForcibly() } }
                process.destroyForcibly()
                process.waitFor(500, TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun portReady(port: Int): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(SOCKS_HOST, port), 200) }
        true
    } catch (_: IOException) {
        false
    }

    suspend fun ping(server: Server, settings: Settings, useTunnel: Boolean): Int? =
        withContext(Dispatchers.IO) {
            systemProxies
            val method = normalizeMethod(settings.pingMethod)
            val attempts = if (settings.pingViaproxyMode == "double") 2 else 1
            val timeoutSeconds = settings.pingTimeout.coerceIn(5, 15)
            val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
            fun attempt(): Long? {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) return null
                val probeTimeout = when (method) {
                    "tcp" -> TCP_TIMEOUT_MS
                    "icmp", "tunnel" -> timeoutSeconds * 1000
                    else -> PROXY_TIMEOUT_MS
                }
                val cap = minOf(probeTimeout.toLong(), left).toInt().coerceAtLeast(1)
                return measure(method, server, settings, useTunnel, cap)
            }
            val best = if (attempts >= 2) {
                coroutineScope {
                    List(2) { async(Dispatchers.IO) { attempt() } }.awaitAll().filterNotNull().minOrNull()
                }
            } else {
                attempt()
            }
            val result = best?.let { maxOf(1L, it).toInt() }
            if (result == null) {
                AppLog.d(TAG, "ping " + server.address + ":" + server.port + " -> недоступен")
            }
            result
        }

    /** Пинг всех узлов: параллельно, но не больше 8 замеров сразу. */
    suspend fun pingAll(servers: List<Server>, settings: Settings): List<Pair<String, Int?>> =
        coroutineScope {
            if (servers.isEmpty()) return@coroutineScope emptyList()
            val tunnelUp = XrayRunner().isRunning()
            AppLog.i(
                TAG,
                "[PING] узлов=" + servers.size + ", тип=" + normalizeMethod(settings.pingMethod) +
                    ", туннель поднят=" + tunnelUp
            )
            servers.chunked(8).flatMap { chunk ->
                chunk.map { server -> async { server.id to ping(server, settings, tunnelUp) } }.awaitAll()
            }
        }

    /** Быстрый TCP-замер для добора после общего бюджета (Android PING_RETRY_MS). */
    suspend fun tcpPing(server: Server, timeoutMs: Int): Int? = withContext(Dispatchers.IO) {
        tcpLatency(server.address, server.port, timeoutMs)?.let { maxOf(1L, it).toInt() }
    }

    private fun measure(
        method: String,
        server: Server,
        settings: Settings,
        useTunnel: Boolean,
        timeoutMs: Int,
    ): Long? = when (method) {
        "tcp" -> tcpLatency(server.address, server.port, timeoutMs)
        "icmp" -> icmpLatency(server.address, settings.pingTimeout.coerceIn(5, 15))
        "tunnel" -> tunnelLatency(server, settings, timeoutMs)
        "proxy-get" -> proxyLatency(server, settings, useTunnel, timeoutMs, get = true)
        else -> proxyLatency(server, settings, useTunnel, timeoutMs, get = false)
    }

    /** ping-type из подписки → значение экрана «Пинг»; неизвестный — proxy-head по умолчанию. */
    internal fun normalizeMethod(raw: String): String = when (raw.lowercase()) {
        "tcp", "direct" -> "tcp"
        "icmp" -> "icmp"
        "tunnel" -> "tunnel"
        "proxy-get", "get" -> "proxy-get"
        "proxy", "proxy-head", "head" -> "proxy-head"
        else -> "proxy-head"
    }

    internal fun usesProxyProbe(settings: Settings): Boolean {
        val method = normalizeMethod(settings.pingMethod)
        return method == "proxy-head" || method == "proxy-get"
    }

    // ---------------------------------------------------------------- tcp

    private fun tcpLatency(host: String, port: Int, timeoutMs: Int): Long? {
        val started = System.currentTimeMillis()
        return try {
            Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
            System.currentTimeMillis() - started
        } catch (t: Throwable) {
            AppLog.d(TAG, "TCP " + host + ":" + port + " -> " + t.javaClass.simpleName + ": " + t.message)
            null
        }
    }

    private suspend fun httpProbe(
        url: String,
        method: String,
        socksPort: Int,
        timeoutMs: Int,
        mode: String,
        label: String,
    ): Int? = withContext(Dispatchers.IO) {
        val m = if (method.equals("HEAD", ignoreCase = true)) "HEAD" else "GET"
        val ms: Long? = when (mode) {
            "keepalive" -> {
                val first = requestOnce(url, m, socksPort, timeoutMs, keepAlive = true)
                if (first == null) null else requestOnce(url, m, socksPort, timeoutMs, keepAlive = true) ?: first
            }
            "double" -> coroutineScope {
                listOf(
                    async(Dispatchers.IO) { requestOnce(url, m, socksPort, timeoutMs, keepAlive = false) },
                    async(Dispatchers.IO) { requestOnce(url, m, socksPort, timeoutMs, keepAlive = false) },
                ).awaitAll().filterNotNull().minOrNull()
            }
            else -> requestOnce(url, m, socksPort, timeoutMs, keepAlive = false)
        }
        if (ms != null) AppLog.d(TAG, "$m $url -> ${ms}мс ($label)")
        else AppLog.d(TAG, "$m $url -> недоступен ($label)")
        ms?.let { maxOf(1L, it).toInt() }
    }

    private fun requestOnce(
        url: String,
        method: String,
        socksPort: Int,
        timeoutMs: Int,
        keepAlive: Boolean,
    ): Long? {
        var connection: HttpURLConnection? = null
        return try {
            val started = System.currentTimeMillis()
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress(SOCKS_HOST, socksPort))
            val conn = URL(url).openConnection(proxy) as? HttpURLConnection ?: return null
            connection = conn
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "xray")
            conn.setRequestProperty("Accept", "*/*")
            conn.setRequestProperty("Connection", if (keepAlive) "keep-alive" else "close")
            val code = conn.responseCode
            if (code <= 0) return null
            if (method == "GET") {
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                stream?.use { input ->
                    val buf = ByteArray(4096)
                    var total = 0
                    while (total < GET_BODY_LIMIT) {
                        val n = input.read(buf, 0, minOf(buf.size, GET_BODY_LIMIT - total))
                        if (n <= 0) break
                        total += n
                    }
                }
            }
            System.currentTimeMillis() - started
        } catch (t: Throwable) {
            AppLog.d(TAG, "$method $url ошибка: " + t.javaClass.simpleName + ": " + t.message)
            null
        } finally {
            if (!keepAlive) connection?.disconnect()
        }
    }

    private fun pingTargetUrl(settings: Settings): String =
        settings.pingUrl.trim().takeIf { it.isNotEmpty() } ?: DEFAULT_PING_URL

    // ---------------------------------------------------------------- icmp

    /** ICMP через системный ping.exe; null — утилита недоступна или нет ответа. */
    private fun icmpLatency(host: String, timeoutSec: Int): Long? = try {
        val process = ProcessBuilder("ping", "-n", "1", "-w", (timeoutSec * 1000).toString(), host)
            .redirectErrorStream(true)
            .start()
        val bytes = process.inputStream.use { it.readBytes() }
        if (!process.waitFor(timeoutSec.toLong() + 3L, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            null
        } else if (process.exitValue() != 0) {
            null
        } else {
            // ping.exe пишет в OEM-кодировке консоли (cp866 на ru-Windows), а не в UTF-8,
            // поэтому шаблон времени ищем в обоих декодированиях.
            val texts = listOfNotNull(
                runCatching { Charset.forName("IBM866").decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull(),
                runCatching { String(bytes, Charsets.UTF_8) }.getOrNull(),
            )
            texts.firstNotNullOfOrNull { text ->
                (ICMP_RE.find(text) ?: ICMP_LOOSE_RE.find(text))
                    ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            }?.toLong()
        }
    } catch (t: Throwable) {
        AppLog.d(TAG, "ICMP " + host + " -> " + t.javaClass.simpleName + ": " + t.message)
        null
    }

    // ---------------------------------------------------------------- tunnel

    /** Туннель: HEAD URL через SOCKS, при неудаче — TCP-connect через SOCKS (как NetPing.tcpLatency). */
    private fun tunnelLatency(server: Server, settings: Settings, timeoutMs: Int): Long? {
        val url = settings.pingUrl.trim().takeIf { it.isNotEmpty() }
        if (url != null) {
            headViaSocks(url, settings, timeoutMs)?.let { return it }
            AppLog.d(TAG, "HEAD " + url + " через туннель не ответил, откат на TCP connect через SOCKS")
        }
        val started = System.currentTimeMillis()
        return try {
            Socks5.connect(
                settings.socksPort,
                server.address,
                server.port,
                socksUser(settings),
                socksPass(settings),
                timeoutMs,
            ).use { }
            System.currentTimeMillis() - started
        } catch (t: Throwable) {
            AppLog.d(TAG, "SOCKS " + server.address + ":" + server.port + " -> " + t.javaClass.simpleName + ": " + t.message)
            null
        }
    }

    // ---------------------------------------------------------------- proxy-head / proxy-get

    /** HEAD/GET: через туннель — SOCKS (с логином/паролем), иначе напрямую (системный прокси WinINet). */
    private fun proxyLatency(
        server: Server,
        settings: Settings,
        useTunnel: Boolean,
        timeoutMs: Int,
        get: Boolean,
    ): Long? {
        val requestMethod = if (get) "GET" else "HEAD"
        val url = settings.pingUrl.trim().takeIf { it.isNotEmpty() }
            ?: urlOf(server)
        if (useTunnel) {
            headViaSocks(url, settings, timeoutMs, requestMethod)?.let { return it }
        } else {
            directLatency(url, requestMethod, timeoutMs)?.let { return it }
        }
        // Фолбэк Android: TCP-connect до узла (без SOCKS, если туннель не поднят).
        return if (useTunnel) {
            tcpViaSocks(server, settings, timeoutMs)
        } else {
            tcpLatency(server.address, server.port, timeoutMs)
        }
    }

    private fun headViaSocks(
        url: String,
        settings: Settings,
        timeoutMs: Int,
        method: String = "HEAD",
    ): Long? {
        val started = System.currentTimeMillis()
        return try {
            val response = SocksHttp.request(
                url,
                method,
                settings.socksPort,
                socksUser(settings),
                socksPass(settings),
                timeoutMs,
                userAgent = settings.routingUa.takeIf { it.isNotBlank() } ?: "xray",
            )
            if (response.status in 100..599) System.currentTimeMillis() - started else null
        } catch (t: Throwable) {
            AppLog.d(TAG, method + " " + url + " через SOCKS: " + t.javaClass.simpleName + ": " + t.message)
            null
        }
    }

    private fun tcpViaSocks(server: Server, settings: Settings, timeoutMs: Int): Long? {
        val started = System.currentTimeMillis()
        return try {
            Socks5.connect(
                settings.socksPort,
                server.address,
                server.port,
                socksUser(settings),
                socksPass(settings),
                timeoutMs,
            ).use { }
            System.currentTimeMillis() - started
        } catch (t: Throwable) {
            AppLog.d(TAG, "TCP " + server.address + ":" + server.port + " через SOCKS: " + t.javaClass.simpleName + ": " + t.message)
            null
        }
    }

    private fun directLatency(url: String, method: String, timeoutMs: Int): Long? {
        val started = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        return try {
            val conn = URL(url).openConnection() as? HttpURLConnection ?: return null
            connection = conn
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.responseCode
            System.currentTimeMillis() - started
        } catch (t: Throwable) {
            AppLog.d(TAG, method + " " + url + " напрямую: " + t.javaClass.simpleName + ": " + t.message)
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun urlOf(server: Server): String {
        val scheme = if (server.port == 443 || server.port == 8443 || server.tls != "none") "https" else "http"
        val host = if (server.address.contains(':') && !server.address.startsWith("[")) "[" + server.address + "]" else server.address
        return scheme + "://" + host + ":" + server.port + "/"
    }

    private fun socksUser(settings: Settings): String = if (settings.socksAuth) settings.socksUser else ""
    private fun socksPass(settings: Settings): String = if (settings.socksAuth) settings.socksPassword else ""

    private val ICMP_RE = Regex("""(?i)(?:time|время)\s*[=<]\s*([0-9.]+)\s*(?:ms|мс)""")

    /** Запасной шаблон для прочих локалей: «Zeit<1ms», «时间<1ms» и т.п. */
    private val ICMP_LOOSE_RE = Regex("""[=<]\s*([0-9.]+)\s*(?:ms|мс)""")
}

/**
 * SOCKS5-диалатор: java.net.Proxy умеет только HTTP-прокси, а логин/пароль SOCKS
 * (настройка socks-auth) он не передаёт — поэтому handshake делаем сами.
 */
internal object Socks5 {

    /** Открывает TCP до host:port через локальный SOCKS5 127.0.0.1:socksPort. */
    fun connect(
        socksPort: Int,
        host: String,
        targetPort: Int,
        user: String,
        pass: String,
        timeoutMs: Int,
    ): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(SOCKS_HOST, socksPort), timeoutMs)
            socket.soTimeout = timeoutMs
            val out = socket.getOutputStream()
            val input = socket.getInputStream()
            val withAuth = user.isNotEmpty()
            out.write(if (withAuth) byteArrayOf(5, 2, 0, 2) else byteArrayOf(5, 1, 0))
            out.flush()
            val greeting = readN(input, 2)
            if (greeting[0].toInt() != 5) throw IOException("SOCKS: неверная версия ответа")
            when (greeting[1].toInt()) {
                0 -> Unit
                2 -> {
                    if (!withAuth) throw IOException("SOCKS: сервер требует логин/пароль")
                    val u = user.toByteArray(Charsets.UTF_8)
                    val p = pass.toByteArray(Charsets.UTF_8)
                    val msg = ByteArray(3 + u.size + p.size)
                    msg[0] = 1
                    msg[1] = u.size.toByte()
                    System.arraycopy(u, 0, msg, 2, u.size)
                    msg[2 + u.size] = p.size.toByte()
                    System.arraycopy(p, 0, msg, 3 + u.size, p.size)
                    out.write(msg)
                    out.flush()
                    val auth = readN(input, 2)
                    if (auth[1].toInt() != 0) throw IOException("SOCKS: аутентификация отклонена")
                }
                else -> throw IOException("SOCKS: неподдерживаемый метод " + greeting[1])
            }
            val hostBytes = host.toByteArray(Charsets.UTF_8)
            val request = ByteArray(7 + hostBytes.size)
            request[0] = 5
            request[1] = 1
            request[2] = 0
            request[3] = 3
            request[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, request, 5, hostBytes.size)
            request[5 + hostBytes.size] = ((targetPort shr 8) and 0xFF).toByte()
            request[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
            out.write(request)
            out.flush()
            val head = readN(input, 4)
            if (head[0].toInt() != 5 || head[1].toInt() != 0) {
                throw IOException("SOCKS: соединение отклонено (код " + head[1] + ")")
            }
            val atyp = head[3].toInt() and 0xFF
            when (atyp) {
                1 -> readN(input, 4 + 2)
                3 -> {
                    val length = readN(input, 1)[0].toInt() and 0xFF
                    readN(input, length + 2)
                }
                4 -> readN(input, 16 + 2)
                else -> throw IOException("SOCKS: неизвестный тип адреса " + atyp)
            }
            return socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    private fun readN(input: InputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(buffer, read, count - read)
            if (n < 0) throw IOException("SOCKS: соединение закрыто")
            read += n
        }
        return buffer
    }
}

/** HTTP-запрос через локальный SOCKS5 (для пинга через туннель и внешнего IP). */
internal object SocksHttp {

    data class Response(val status: Int, val body: String, val location: String?)

    fun request(
        url: String,
        method: String,
        socksPort: Int,
        user: String,
        pass: String,
        timeoutMs: Int,
        userAgent: String? = null,
        followRedirects: Boolean = false,
    ): Response {
        var current = url
        var redirects = 0
        while (true) {
            val response = once(current, method, socksPort, user, pass, timeoutMs, userAgent)
            if (!followRedirects || response.status !in 300..399 || redirects >= 3) return response
            val location = response.location ?: return response
            current = URI(current).resolve(location).toString()
            redirects++
        }
    }

    private fun once(
        url: String,
        method: String,
        socksPort: Int,
        user: String,
        pass: String,
        timeoutMs: Int,
        userAgent: String?,
    ): Response {
        val uri = URI(url)
        val scheme = (uri.scheme ?: "http").lowercase()
        val host = uri.host ?: throw IOException("URL без хоста: " + url)
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val path = (uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/") +
            (uri.rawQuery?.let { "?" + it } ?: "")
        val raw = Socks5.connect(socksPort, host, port, user, pass, timeoutMs)
        var socket: Socket = raw
        try {
            if (scheme == "https") {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(raw, host, port, true) as SSLSocket
                ssl.soTimeout = timeoutMs
                ssl.startHandshake()
                socket = ssl
            }
            socket.soTimeout = timeoutMs
            val hostHeader = if ((scheme == "https" && port == 443) || (scheme == "http" && port == 80)) {
                host
            } else {
                host + ":" + port
            }
            val request = StringBuilder()
                .append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                .append("Host: ").append(hostHeader).append("\r\n")
                .append("User-Agent: ").append(userAgent ?: "Xray/3.5.0").append("\r\n")
                .append("Accept: text/plain, */*\r\n")
                .append("Connection: close\r\n\r\n")
                .toString()
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.ISO_8859_1))
                flush()
            }
            val input = socket.getInputStream()
            val head = readHeaders(input)
            val statusLine = head.lineSequence().firstOrNull().orEmpty()
            val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw IOException("Некорректный ответ: " + statusLine.take(80))
            val location = head.lineSequence()
                .firstOrNull { it.startsWith("Location:", ignoreCase = true) }
                ?.substringAfter(':')?.trim()
            val body = try {
                input.readBytes().toString(Charsets.UTF_8)
            } catch (_: SocketTimeoutException) {
                ""
            }
            return Response(status, body, location)
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readHeaders(input: InputStream): String {
        val buffer = java.io.ByteArrayOutputStream()
        var matched = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException("Соединение закрыто до ответа")
            buffer.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                else -> if (b == '\r'.code) 1 else 0
            }
            if (matched == 4) break
            if (buffer.size() > 64 * 1024) throw IOException("Слишком длинный ответ")
        }
        return buffer.toString(Charsets.UTF_8.name())
    }
}
