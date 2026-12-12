package xbar.desktop.platform.linux

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import xbar.desktop.data.AppLog
import xbar.desktop.platform.OperationResult

/**
 * Автозапуск Linux — XDG Autostart (research.md §6):
 * `~/.config/autostart/x-bar.desktop`, `Exec="<abs>/bin/x-bar" --tray`.
 *
 * Путь экранируется по правилам двух уровней: сначала спецсимволы Exec (`"`, `$`, ````, `\\`),
 * затем — строки .desktop (обратный слэш, переводы строк). Иначе путь с пробелом или кириллицей
 * ломает запуск. Выключение удаляет файл: без него сессия больше не запускает X-BAR.
 */
class LinuxAutostart(private val paths: LinuxPaths) {

    /** Файл автозапуска (AutostartEntry.path). */
    fun entry(): Path = paths.autostartDir.resolve(FILE_NAME)

    /** Абсолютный путь к исполняемому файлу (AutostartEntry.execPath). */
    fun execPath(): Path = paths.appRoot.resolve("bin").resolve("x-bar").toAbsolutePath().normalize()

    /** Аргументы запуска (AutostartEntry.args): окно скрыто, значок в трее. */
    val args: List<String> = listOf("--tray")

    /** Включён = файл есть и в нём `X-GNOME-Autostart-enabled=true` (без `Hidden=true`). */
    fun enabled(): Boolean {
        val file = entry()
        if (!Files.isRegularFile(file)) return false
        val text = runCatching { Files.readString(file, StandardCharsets.UTF_8) }.getOrNull() ?: return false
        val lines = text.lineSequence().map { it.trim() }.toList()
        return lines.any { it == ENABLED_KEY } && lines.none { it == "Hidden=true" }
    }

    fun set(enabled: Boolean): OperationResult = try {
        if (enabled) {
            Files.createDirectories(entry().parent)
            Files.writeString(entry(), desktopEntry(), StandardCharsets.UTF_8)
            AppLog.i(TAG, "Автозапуск включён: " + entry())
        } else {
            val removed = Files.deleteIfExists(entry())
            AppLog.i(TAG, if (removed) "Автозапуск выключен" else "Автозапуск уже был выключен")
        }
        OperationResult(true)
    } catch (t: Throwable) {
        AppLog.w(TAG, "Автозапуск не изменён: " + t.message)
        OperationResult(false, "Автозапуск не изменён: " + (t.message ?: t.javaClass.simpleName))
    }

    internal fun desktopEntry(): String = sequenceOf(
        "[Desktop Entry]",
        "Type=Application",
        "Name=X-BAR",
        "Exec=" + execLine(execPath().toString(), args),
        "Terminal=false",
        ENABLED_KEY,
    ).joinToString("\n", postfix = "\n")

    /** Значение Exec: путь в двойных кавычках, спецсимволы Exec экранированы, затем — строка файла. */
    internal fun execLine(exec: String, args: List<String>): String {
        val value = StringBuilder()
        value.append('"')
        for (ch in exec) {
            when (ch) {
                '\\', '"', '`', '$' -> value.append('\\').append(ch)
                else -> value.append(ch)
            }
        }
        value.append('"')
        args.forEach { value.append(' ').append(it) }
        return escapeValue(value.toString())
    }

    /** Строка .desktop: обратный слэш и управляющие символы экранируются. */
    internal fun escapeValue(value: String): String = buildString {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private companion object {
        const val TAG = "AutostartLinux"
        const val FILE_NAME = "x-bar.desktop"
        const val ENABLED_KEY = "X-GNOME-Autostart-enabled=true"
    }
}
