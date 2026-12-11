package xbar.desktop.win

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Каталог приложений Windows для экрана «Прокси для приложений».
 *
 * Ключ хранения — имя процесса без ".exe" (как его сравнивает Xray ProcessNameMatcher),
 * поэтому источником служат процессы с окном (tasklist /V) и DisplayIcon из реестра Uninstall.
 * Применяется правилами ядра в режиме TUN, драйвер перехвата не нужен.
 */
object InstalledApps {

    enum class Source { RUNNING, INSTALLED }

    data class App(val key: String, val label: String, val source: Source, val missing: Boolean = false)

    /** Эти процессы не показываем: сам клиент и среда выполнения. */
    private val ignored = setOf("x-bar", "xbar", "java", "javaw")

    private val uninstallKeys = listOf(
        "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
        "HKLM\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
        "HKCU\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall",
    )

    /**
     * @param selected ключи из per_app_list: записи, которых больше нет в системе,
     * возвращаются с missing=true, чтобы экран мог их показать и удалить.
     */
    suspend fun catalog(selected: Set<String> = emptySet()): List<App> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, App>()
        running().forEach { found.putIfAbsent(it.key.lowercase(), it) }
        installed().forEach { found.putIfAbsent(it.key.lowercase(), it) }
        selected.filter { it.isNotBlank() }.forEach { key ->
            if (found.keys.none { it == key.lowercase() }) {
                found[key.lowercase()] = App(key, key, Source.INSTALLED, missing = true)
            }
        }
        found.values.sortedWith(compareBy({ it.missing }, { it.label.lowercase() }))
    }

    private fun running(): List<App> {
        // chcp 65001 — чтобы кириллица в заголовках окон пришла в UTF-8.
        val text = run(listOf("cmd", "/c", "chcp 65001>nul & tasklist /V /FO CSV /NH")) ?: return emptyList()
        return parseTasklist(text)
    }

    private fun installed(): List<App> {
        val result = ArrayList<App>()
        uninstallKeys.forEach { key ->
            val text = run(listOf("reg", "query", key, "/s")) ?: return@forEach
            result += parseRegistry(text)
        }
        return result
    }

    internal fun parseTasklist(text: String): List<App> =
        text.lineSequence().mapNotNull { line ->
            val fields = csvFields(line)
            if (fields.size < 9) return@mapNotNull null
            val image = fields[0].trim()
            val title = fields[8].trim()
            if (!image.endsWith(".exe", ignoreCase = true)) return@mapNotNull null
            if (title.isBlank() || title.equals("N/A", ignoreCase = true)) return@mapNotNull null
            val key = image.substring(0, image.length - 4)
            if (key.isBlank() || key.lowercase() in ignored) return@mapNotNull null
            App(key, title, Source.RUNNING)
        }.toList()

    /** Разбор вывода reg query /s: секция [ключ], затем значения вида "    DisplayName    REG_SZ    X". */
    internal fun parseRegistry(text: String): List<App> {
        val result = ArrayList<App>()
        var name: String? = null
        var icon: String? = null
        fun flush() {
            val exeKey = icon?.let(::exeFromDisplayIcon)
            if (exeKey != null) result += App(exeKey, name?.takeIf { it.isNotBlank() } ?: exeKey, Source.INSTALLED)
            name = null
            icon = null
        }
        text.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (line.startsWith("[")) {
                flush()
                return@forEach
            }
            if (!trimmed.contains("REG_SZ")) return@forEach
            when {
                trimmed.startsWith("DisplayName") -> name = trimmed.substringAfter("REG_SZ").trim()
                trimmed.startsWith("DisplayIcon") -> icon = trimmed.substringAfter("REG_SZ").trim()
            }
        }
        flush()
        return result
    }

    /** "C:\\Program Files\\App\\app.exe,0" -> "app" (без .exe, без пути). */
    internal fun exeFromDisplayIcon(raw: String): String? {
        val end = raw.indexOf(".exe", ignoreCase = true)
        if (end < 0) return null
        val path = raw.substring(0, end + 4).trim().trim('"')
        val name = path.substringAfterLast('\\').substringAfterLast('/')
        if (!name.endsWith(".exe", ignoreCase = true)) return null
        val key = name.substring(0, name.length - 4)
        return key.takeIf { it.isNotBlank() && it.lowercase() !in ignored }
    }

    /** Простой CSV: кавычки, удвоенные кавычки, запятые внутри заголовка окна. */
    internal fun csvFields(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (quoted && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        quoted = !quoted
                    }
                }
                c == ',' && !quoted -> {
                    out += sb.toString()
                    sb.clear()
                }
                else -> sb.append(c)
            }
            i++
        }
        if (sb.isNotEmpty() || line.endsWith(",")) out += sb.toString()
        return out
    }

    private fun run(command: List<String>): String? = try {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val bytes = process.inputStream.readBytes()
        if (!process.waitFor(15, TimeUnit.SECONDS)) process.destroyForcibly()
        if (process.exitValue() == 0) decode(bytes) else null
    } catch (error: Exception) {
        null
    }

    /** reg.exe при перенаправлении отдаёт UTF-16LE с BOM; остальное — UTF-8, иначе cp1251. */
    private fun decode(bytes: ByteArray): String = when {
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (error: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }
}
