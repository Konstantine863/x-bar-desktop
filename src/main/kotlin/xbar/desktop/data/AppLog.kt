package xbar.desktop.data

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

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
        return result
    }

    private val UUID_RE = Regex("""\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b""")
    /** https://host:port/path → https://host:port/… (ссылка подписки целиком не пишется). */
    private val SUB_URL_RE = Regex("""(https?://)([^\s/"]+)(/[^\s"]*)""")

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
