package xbar.desktop.core

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Ссылка xbar:// для открытия desktop-приложения из браузера.
 * Поддерживается xbar://import?url=<http(s)-подписка> (также подойдёт любой путь с ?url=).
 */
object DeepLink {
    const val SCHEME = "xbar"
    private const val PENDING_FILE = "pending-link.txt"

    data class Parsed(val raw: String, val subscriptionUrl: String?)

    fun isDeepLink(value: String): Boolean =
        value.trim().startsWith("$SCHEME://", ignoreCase = true)

    fun find(arguments: List<String>): String? =
        arguments.firstOrNull(::isDeepLink)?.trim()

    fun parse(raw: String): Parsed? {
        val trimmed = raw.trim()
        if (!isDeepLink(trimmed)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return Parsed(trimmed, null)
        val subscription = queryParameter(uri.rawQuery, "url")
            ?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
        return Parsed(trimmed, subscription)
    }

    /** Второй экземпляр не получает блокировку — передаёт ссылку уже запущенному окну через файл. */
    fun sendToRunningInstance(dataDir: Path, link: String) {
        runCatching {
            Files.createDirectories(dataDir)
            val tmp = dataDir.resolve("$PENDING_FILE.tmp")
            Files.writeString(tmp, link, StandardCharsets.UTF_8)
            try {
                Files.move(tmp, pendingFile(dataDir), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp, pendingFile(dataDir), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    fun consumePending(dataDir: Path): String? {
        val file = pendingFile(dataDir)
        if (!Files.isRegularFile(file)) return null
        val raw = runCatching { Files.readString(file, StandardCharsets.UTF_8).trim() }.getOrNull()
        runCatching { Files.deleteIfExists(file) }
        return raw?.takeIf { it.isNotEmpty() }
    }

    private fun pendingFile(dataDir: Path): Path = dataDir.resolve(PENDING_FILE)

    private fun queryParameter(query: String?, name: String): String? {
        if (query.isNullOrEmpty()) return null
        for (part in query.split('&')) {
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            if (decode(key) == name) return decode(value)
        }
        return null
    }

    // Плюс в значении может быть частью URL подписки (base64), поэтому не превращаем его в пробел.
    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8) }.getOrDefault(value)
}
