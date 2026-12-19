package xbar.desktop.platform.linux

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import xbar.desktop.data.AppLog
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.OperationResult
import xbar.desktop.platform.ProcessCommandRunner

/** Регистрация xbar:// в пользовательских файлах XDG (без root): .desktop + mimeapps.list. */
class LinuxUriScheme(
    private val paths: LinuxPaths,
    private val runner: CommandRunner = ProcessCommandRunner,
) {
    fun desktopFile(): Path = paths.applicationsDir.resolve(DESKTOP_NAME)

    fun desktopEntry(execPath: String): String {
        val exec = LinuxAutostart(paths).execLine(execPath, listOf("%u"))
        return sequenceOf(
            "[Desktop Entry]",
            "Type=Application",
            "Name=X-BAR",
            "Exec=$exec",
            "Terminal=false",
            "NoDisplay=true",
            "MimeType=$MIME;",
        ).joinToString("\n", postfix = "\n")
    }

    fun register(): OperationResult {
        val exe = paths.appRoot.resolve("bin").resolve("x-bar")
        if (!Files.isRegularFile(exe)) {
            val message = "Схема xbar:// не зарегистрирована: нет файла $exe"
            AppLog.w(TAG, message)
            return OperationResult(false, message)
        }
        return try {
            Files.createDirectories(paths.applicationsDir)
            Files.writeString(desktopFile(), desktopEntry(exe.toString()), StandardCharsets.UTF_8)
            val viaXdg = runner.run(listOf("xdg-mime", "default", DESKTOP_NAME, MIME))
            if (viaXdg.code != 0) updateMimeAppsFile()
            AppLog.i(TAG, "Схема xbar:// зарегистрирована: $exe")
            OperationResult(true)
        } catch (t: Throwable) {
            val message = "Схема xbar:// не зарегистрирована: " + (t.message ?: t.javaClass.simpleName)
            AppLog.w(TAG, message)
            OperationResult(false, message)
        }
    }

    private fun updateMimeAppsFile() {
        val file = paths.mimeAppsFile
        val existing = if (Files.isRegularFile(file)) Files.readString(file, StandardCharsets.UTF_8) else ""
        Files.createDirectories(file.parent)
        Files.writeString(file, upsertMimeDefault(existing), StandardCharsets.UTF_8)
    }

    companion object {
        private const val TAG = "UriSchemeLinux"
        const val DESKTOP_NAME = "x-bar-url.desktop"
        const val MIME = "x-scheme-handler/xbar"

        internal fun upsertMimeDefault(text: String): String {
            val line = "$MIME=$DESKTOP_NAME"
            val lines = if (text.isBlank()) mutableListOf() else text.lines().toMutableList()
            val header = "[Default Applications]"
            val section = lines.indexOf(header)
            if (section < 0) {
                if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
                lines.add(header)
                lines.add(line)
            } else {
                var end = section + 1
                while (end < lines.size && !(lines[end].startsWith("[") && lines[end].endsWith("]"))) end++
                val existing = (section + 1 until end).firstOrNull { lines[it].startsWith("$MIME=") }
                if (existing != null) lines[existing] = line else lines.add(section + 1, line)
            }
            return lines.joinToString("\n").trimEnd('\n') + "\n"
        }
    }
}
