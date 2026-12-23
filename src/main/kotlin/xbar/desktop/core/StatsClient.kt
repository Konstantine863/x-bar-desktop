package xbar.desktop.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import xbar.desktop.data.AppLog
import xbar.desktop.data.Paths
import xbar.desktop.data.Profiles
import xbar.desktop.data.Settings
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Статистика ядра и внешний адрес.
 *  - счётчики outbound раз в 1000 мс через `xray api statsquery` (HTTP /stats в ядре нет,
 *    API только gRPC), дельты — в onUpdate (байты за опрос);
 *  - внешний IP через локальный SOCKS: первый раз через 4 с, при неудаче ещё через 8 с,
 *    дальше раз в 300 000 мс (как ProxyService в Android).
 */
class StatsClient(
    private val onUpdate: (upDelta: Long, downDelta: Long) -> Unit,
    private val onExitIp: (String?) -> Unit,
) {

    private var statsJob: Job? = null
    private var ipJob: Job? = null
    private var socksPort = Settings().socksPort
    private var socksUser = ""
    private var socksPass = ""

    @Volatile
    private var ipFound = false

    fun start(scope: CoroutineScope) {
        if (statsJob != null) return
        val settings = runCatching { Profiles.load().settings }.getOrDefault(Settings())
        socksPort = settings.socksPort
        socksUser = if (settings.socksAuth) settings.socksUser else ""
        socksPass = if (settings.socksAuth) settings.socksPassword else ""
        ipFound = false
        statsJob = scope.launch(Dispatchers.IO) { statsLoop() }
        ipJob = scope.launch(Dispatchers.IO) { ipLoop() }
        AppLog.i(TAG, "[TRAFFIC] опрос ядра запущен (SOCKS " + socksPort + ")")
    }

    fun stop() {
        statsJob?.cancel()
        statsJob = null
        ipJob?.cancel()
        ipJob = null
        AppLog.i(TAG, "[TRAFFIC] опрос ядра остановлен")
    }

    // ------------------------------------------------------------ трафик

    private suspend fun statsLoop() {
        var prevUp = 0L
        var prevDown = 0L
        var totalUp = 0L
        var totalDown = 0L
        var failures = 0
        var tick = 0
        while (currentCoroutineContext().isActive) {
            val tickStart = System.currentTimeMillis()
            val values = readStats()
            if (values == null) {
                failures++
                if (failures % FAIL_LOG_EVERY == 0) {
                    AppLog.w(TAG, "[TRAFFIC] статистика ядра недоступна: " + failures + " неудач подряд")
                }
            } else {
                if (failures >= FAIL_LOG_EVERY) AppLog.i(TAG, "[TRAFFIC] статистика ядра восстановлена")
                failures = 0
                val (up, down) = values
                val deltaUp = (up - prevUp).coerceAtLeast(0)
                val deltaDown = (down - prevDown).coerceAtLeast(0)
                prevUp = up
                prevDown = down
                totalUp += deltaUp
                totalDown += deltaDown
                if (deltaUp != 0L || deltaDown != 0L) onUpdate(deltaUp, deltaDown)
                if (tick % 10 == 0) {
                    AppLog.d(TAG, "[TRAFFIC] итого upload=" + totalUp + ", download=" + totalDown + " (дельта " + deltaUp + "/" + deltaDown + ")")
                }
            }
            tick++
            val spent = System.currentTimeMillis() - tickStart
            delay((POLL_MS - spent).coerceAtLeast(0L))
        }
    }

    // ponytail: HTTP /stats в ядре 26.11.9 нет (API только gRPC) — на каждый опрос
    // запускаем xray.exe api statsquery (~180 мс). Заменить, когда появится gRPC-клиент.
    private fun readStats(): Pair<Long, Long>? {
        val exe = Paths.xrayExe
        if (!Files.exists(exe)) return null
        val started = try {
            ProcessBuilder(
                exe.toString(),
                "api",
                "statsquery",
                "--server=" + SOCKS_HOST + ":" + XrayRunner.activeApiPort,
                "-pattern",
                OUTBOUND_PREFIX,
            ).start()
        } catch (_: Throwable) {
            return null
        }
        return try {
            val output = started.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            started.errorStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            if (!started.waitFor(CLI_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                started.destroyForcibly()
                null
            } else if (started.exitValue() != 0) {
                null
            } else {
                parseStats(output)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { started.destroyForcibly() }
        }
    }

    /** {"stat":[{"name":"outbound>>>tag>>>traffic>>>uplink","value":97}, ...]} */
    internal fun parseStats(text: String): Pair<Long, Long>? {
        val root = runCatching { Json.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull() ?: return null
        // Пустой ответ ({} без "stat") — законное состояние «трафика ещё нет».
        val stats = root["stat"] as? JsonArray ?: return 0L to 0L
        var up = 0L
        var down = 0L
        for (element in stats) {
            val entry = element as? JsonObject ?: continue
            val name = (entry["name"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (!name.startsWith(OUTBOUND_PREFIX)) continue
            if (name.contains(">>>direct>>>") || name.contains(">>>block>>>") || name.contains(">>>api>>>")) continue
            val value = parseValue(entry["value"]) ?: continue
            when {
                name.endsWith(">>>uplink") -> up += value
                name.endsWith(">>>downlink") -> down += value
            }
        }
        return up to down
    }

    private fun parseValue(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return primitive.content.toLongOrNull()
        val text = primitive.content
        if (text.isEmpty()) return null
        text.toLongOrNull()?.let { return it }
        // Старый grpc-gateway отдавал int64 как base64 из 8 байт (little-endian).
        return runCatching {
            val bytes = Base64.getDecoder().decode(text)
            if (bytes.size < 8) {
                null
            } else {
                var value = 0L
                for (i in 0 until 8) value = value or ((bytes[i].toLong() and 0xFFL) shl (8 * i))
                value
            }
        }.getOrNull()
    }

    // ------------------------------------------------------------ внешний IP

    private suspend fun ipLoop() {
        // Ядро принимает SOCKS не мгновенно после CONNECTED — даём ему пару секунд.
        delay(4_000)
        refreshExitIp()
        if (!ipFound) {
            delay(8_000)
            refreshExitIp()
        }
        while (currentCoroutineContext().isActive) {
            delay(IP_REFRESH_MS)
            refreshExitIp()
        }
    }

    /** IP только через SOCKS: иначе вернулся бы адрес провайдера, а не узла. */
    private suspend fun refreshExitIp() {
        // как в Android: эндпоинты опрашиваются параллельно, берётся первый валидный по порядку списка.
        val answers = coroutineScope {
            IP_CHECK_URLS.map { url -> async(Dispatchers.IO) { fetchExitIp(url) } }.awaitAll()
        }
        val found = answers.firstOrNull { it != null } ?: return
        ipFound = true
        AppLog.i(TAG, "[IP] внешний адрес: " + found.first + " (источник " + hostOf(found.second) + ")")
        onExitIp(found.first)
    }

    private fun fetchExitIp(url: String): Pair<String, String>? {
        return try {
            val response = SocksHttp.request(
                url,
                "GET",
                socksPort,
                socksUser,
                socksPass,
                IP_TIMEOUT_MS,
                IP_USER_AGENT,
                followRedirects = true,
            )
            val raw = response.body.trim()
            val value = raw.takeIf { it.length in 7..15 && it.count { c -> c == '.' } == 3 }
                ?: IPV4_REGEX.find(raw)?.value
            if (value != null) {
                value to url
            } else {
                AppLog.w(TAG, "[IP] " + hostOf(url) + ": ответ не похож на IP: " + raw.take(120))
                null
            }
        } catch (t: Throwable) {
            AppLog.w(TAG, "[IP] " + hostOf(url) + " через SOCKS: " + t.javaClass.simpleName + ": " + t.message)
            null
        }
    }

    private fun hostOf(url: String): String = runCatching { URI(url).host }.getOrNull() ?: url

    companion object {
        private const val TAG = "Stats"
        private const val SOCKS_HOST = "127.0.0.1"
        private const val OUTBOUND_PREFIX = "outbound>>>"
        private const val POLL_MS = 1_000L
        private const val CLI_TIMEOUT_MS = 3_000L
        private const val IP_REFRESH_MS = 300_000L
        private const val IP_TIMEOUT_MS = 10_000
        private const val IP_USER_AGENT = "Xray/3.5.0"
        private const val FAIL_LOG_EVERY = 3

        private val IP_CHECK_URLS = listOf(
            "https://ifconfig.me/ip",
            "https://api.ipify.org",
            "https://icanhazip.com",
            "http://ip-api.com/line?fields=query",
        )

        private val IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    }
}
