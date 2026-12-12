package xbar.desktop.data

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import xbar.desktop.platform.Platform
import xbar.desktop.platform.Platforms

/**
 * Журнал приложения: %APPDATA%\X-BAR\logs\app.log, формат «yyyy-MM-dd HH:mm:ss.SSS LEVEL/tag: сообщение»,
 * ротация 2 МБ в app.log.1. Секреты маскируются до записи (контракт file-formats.md).
 */
object AppLog {
    private const val ROTATE_BYTES = 2L * 1024 * 1024
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    private val lock = Any()

    var verbose: Boolean = true
        @Synchronized set

    /** Срок хранения журнала в днях; чистка не чаще раза в сутки. */
    @Volatile
    private var retentionDays: Int = 7

    @Volatile
    private var lastPurgeAt: Long = 0L

    /** Строка окружения при старте: ОС, версия, способ установки и путь к ядру (T013). */
    fun logPlatformInfo(platform: Platform = Platforms.current) {
        i(
            "App",
            "platform=" + platform.osLabel +
                " os.version=" + System.getProperty("os.version") +
                " install=" + platform.installKind +
                " core=" + platform.coreExecutable,
        )
    }

    fun setRetentionDays(days: Int) {
        retentionDays = days.coerceIn(1, 30)
        lastPurgeAt = 0L
        synchronized(lock) { purgeIfDue() }
    }

    fun d(tag: String, message: String) {
        if (verbose) write("D", tag, message)
    }

    fun i(tag: String, message: String) = write("I", tag, message)
    fun w(tag: String, message: String) = write("W", tag, message)
    fun e(tag: String, message: String, error: Throwable? = null) =
        write("E", tag, if (error == null) message else message + ": " + error.message)

    private fun write(level: String, tag: String, message: String) {
        val line = LocalDateTime.now().format(fmt) + " " + level + "/" + tag + ": " + mask(message)
        synchronized(lock) {
            try {
                Files.createDirectories(Paths.logsDir)
                purgeIfDue()
                rotateIfNeeded()
                Files.write(
                    Paths.appLog,
                    (line + System.lineSeparator()).toByteArray(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND
                )
            } catch (_: IOException) {
                // Журнал не должен ронять приложение.
            }
        }
    }

    /** Удаляет строки старше [retentionDays]; строки стектрейса уходят вместе со своей записью. */
    private fun purgeIfDue(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPurgeAt < 24L * 60 * 60 * 1000) return
        lastPurgeAt = now
        val cutoff = LocalDateTime.now().minusDays(retentionDays.toLong())
        listOf(Paths.appLog, Paths.appLog.resolveSibling("app.log.1")).forEach { path ->
            try {
                if (!Files.exists(path) || Files.size(path) == 0L) return@forEach
                val text = Files.readString(path, StandardCharsets.UTF_8)
                val kept = filterByRetention(text, cutoff)
                if (kept.length != text.length) {
                    Files.write(
                        path,
                        kept.toByteArray(StandardCharsets.UTF_8),
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING
                    )
                }
            } catch (_: IOException) {
                // Чистка журнала не должна ронять приложение.
            }
        }
    }

    /** Оставляет записи не старше [cutoff]; продолжения строк (стектрейсы) наследуют судьбу записи. */
    internal fun filterByRetention(text: String, cutoff: LocalDateTime): String {
        val kept = StringBuilder()
        var keep = false
        text.lineSequence().forEach { line ->
            val timestamp = if (line.length >= 23) {
                runCatching { LocalDateTime.parse(line.substring(0, 23), fmt) }.getOrNull()
            } else {
                null
            }
            if (timestamp != null) keep = !timestamp.isBefore(cutoff)
            if (keep && line.isNotEmpty()) kept.append(line).append('\n')
        }
        return kept.toString()
    }

    private fun rotateIfNeeded() {
        if (!Files.exists(Paths.appLog) || Files.size(Paths.appLog) < ROTATE_BYTES) return
        val prev = Paths.appLog.resolveSibling("app.log.1")
        Files.deleteIfExists(prev)
        Files.move(Paths.appLog, prev)
    }

    private fun mask(text: String): String {
        var result = text
        result = HwidStore.value?.let { hwid -> if (hwid.length > 4) result.replace(hwid, hwid.take(4) + "…") else result } ?: result
        result = UUID_RE.replace(result) { m -> m.value.take(8) + "…" }
        result = SUB_URL_RE.replace(result) { m -> m.groupValues[1] + m.groupValues[3] + "/…" }
        result = TOKEN_RE.replace(result) { m -> m.groupValues[1] + "=…" }
        return result
    }

    private val UUID_RE = Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""")
    /** https://host:port/path → https://host:port/… (ссылка подписки целиком не пишется). */
    private val SUB_URL_RE = Regex("""(https?://)([^\s/"]+)(/[^\s"]*)""")
    /** token=…, api_key=…, password=… — значение секрета не должно попасть в журнал. */
    private val TOKEN_RE = Regex("""(?i)\b(token|access_token|api[_-]?key|password|passwd|secret)=([^\s&,;]+)""")

    fun tail(bytes: Int): String = try {
        if (!Files.exists(Paths.appLog)) "" else {
            val size = Files.size(Paths.appLog)
            val from = maxOf(0, size - bytes)
            Files.newInputStream(Paths.appLog).use { input ->
                input.skipNBytes(from)
                String(input.readBytes(), StandardCharsets.UTF_8)
            }
        }
    } catch (_: IOException) {
        ""
    }

    fun file(): Path = Paths.appLog
}
