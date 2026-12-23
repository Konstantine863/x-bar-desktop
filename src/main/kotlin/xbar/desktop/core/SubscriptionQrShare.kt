package xbar.desktop.core

import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import xbar.desktop.data.AppLog

/**
 * Приём подписки с телефона по QR (порт Android TvSubscriptionShare, только ТВ-сторона).
 * Одноразовый токен 32 байта, срок 15 минут, один JSON-пакет до 64 КБ за 5 секунд.
 */
object SubscriptionQrShare {
    private const val TAG = "QrShare"
    const val TOKEN_VALIDITY_MINUTES = 15L
    const val CONNECTION_TIMEOUT_MS = 5_000L
    const val MAX_WIRE_BYTES = 64 * 1024
    const val MAX_SUBSCRIPTION_CHARS = 48 * 1024
    const val RESPONSE_OK = "{\"status\":\"ok\"}\n"
    const val RESPONSE_ERROR = "{\"status\":\"error\"}\n"

    private val json = Json { ignoreUnknownKeys = false }
    private val secureRandom = SecureRandom()

    @Serializable
    data class QrPayload(
        val ip: String,
        val port: Int,
        val token: String,
        val timestamp: Long,
    ) {
        fun isExpired(now: Long = System.currentTimeMillis()): Boolean =
            now - timestamp > TimeUnit.MINUTES.toMillis(TOKEN_VALIDITY_MINUTES)
    }

    @Serializable
    data class SubscriptionPayload(
        val subscriptionUrl: String,
        val token: String = "",
    )

    enum class ReceiveResult { RECEIVED, EXPIRED, ERROR }

    fun generateToken(): String = ByteArray(32).also(secureRandom::nextBytes)
        .joinToString("") { "%02x".format(it) }

    fun qrText(payload: QrPayload): String =
        "xbar-share://${payload.ip}:${payload.port}?token=${payload.token}&ts=${payload.timestamp}"

    /** Случайный порт 49152..65534, как на Android. */
    fun randomPort(): Int = 49152 + secureRandom.nextInt(65535 - 49152)

    /** Открывает слушающий сокет на всех интерфейсах; при занятом порте пробует другой. */
    fun openServer(attempts: Int = 20): Pair<ServerSocket, Int> {
        var lastError: Throwable? = null
        repeat(attempts) {
            val port = randomPort()
            val server = ServerSocket()
            try {
                server.reuseAddress = true
                server.bind(InetSocketAddress(port))
                return server to port
            } catch (e: Exception) {
                runCatching { server.close() }
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("Нет свободного порта для QR")
    }

    /** Локальный IPv4 активного интерфейса; приватные адреса в приоритете. */
    fun resolveLocalIp(): String? = try {
        val candidates = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress }
        (candidates.firstOrNull { it.isSiteLocalAddress } ?: candidates.firstOrNull())?.hostAddress
    } catch (e: Exception) {
        AppLog.w(TAG, "Не удалось определить локальный IP: " + e.message)
        null
    }

    fun isShareableSubscription(url: String): Boolean {
        if (url.length > MAX_SUBSCRIPTION_CHARS) return false
        val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val scheme = parsed.scheme?.lowercase()
        return (scheme == "http" || scheme == "https") && !parsed.host.isNullOrBlank()
    }

    fun generateSubscriptionJson(subscriptionUrl: String): String =
        json.encodeToString(SubscriptionPayload(subscriptionUrl.trim()))

    fun tokenMatches(expected: String, received: String): Boolean =
        MessageDigest.isEqual(expected.toByteArray(Charsets.UTF_8), received.toByteArray(Charsets.UTF_8))

    /**
     * Принимает одно валидное подключение и возвращает ссылку подписки.
     * Неверные запросы получают error, сервер продолжает ждать до истечения срока QR.
     */
    suspend fun receiveSubscription(
        server: ServerSocket,
        payload: QrPayload,
        now: () -> Long = System::currentTimeMillis,
    ): Pair<ReceiveResult, String?> = withContext(Dispatchers.IO) {
        try {
            while (!payload.isExpired(now())) {
                ensureActive()
                server.soTimeout = 1000
                val socket = try {
                    server.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
                socket.use { client ->
                    val (response, accepted) = handleConnection(client, payload, now())
                    runCatching {
                        val writer = client.getOutputStream().writer(Charsets.UTF_8)
                        writer.write(response)
                        writer.flush()
                    }
                    if (accepted != null) {
                        return@withContext ReceiveResult.RECEIVED to accepted.subscriptionUrl
                    }
                }
            }
            ReceiveResult.EXPIRED to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Ошибка сервера QR", e)
            ReceiveResult.ERROR to null
        }
    }

    private fun handleConnection(
        client: Socket,
        payload: QrPayload,
        now: Long,
    ): Pair<String, SubscriptionPayload?> {
        val line = runCatching { readRequestLine(client) }.getOrNull()
        val received = parseRequest(line)
        if (received == null) return RESPONSE_ERROR to null
        val valid = tokenMatches(payload.token, received.token) &&
            !payload.isExpired(now) &&
            isShareableSubscription(received.subscriptionUrl)
        if (!valid) {
            AppLog.w(TAG, "Отклонены данные QR: неверный токен или формат подписки")
            return RESPONSE_ERROR to null
        }
        AppLog.i(TAG, "Подписка принята по QR")
        return RESPONSE_OK to received
    }

    internal fun parseRequest(line: String?): SubscriptionPayload? {
        if (line.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<SubscriptionPayload>(line) }.getOrNull()
    }

    /** Один JSON-пакет до перевода строки: лимит 64 КБ и общий дедлайн 5 секунд. */
    internal fun readRequestLine(socket: Socket): String? {
        val input = socket.getInputStream()
        val buffer = ByteArrayOutputStream()
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(CONNECTION_TIMEOUT_MS)
        while (true) {
            val remaining = deadline - System.nanoTime()
            if (remaining <= 0) return null
            socket.soTimeout = ((remaining + 999_999L) / 1_000_000L).toInt().coerceAtLeast(1)
            val next = input.read()
            if (next == -1) return null
            if (next == '\n'.code) return buffer.toString(Charsets.UTF_8.name()).trimEnd('\r')
            buffer.write(next)
            if (buffer.size() >= MAX_WIRE_BYTES) return null
        }
    }
}
