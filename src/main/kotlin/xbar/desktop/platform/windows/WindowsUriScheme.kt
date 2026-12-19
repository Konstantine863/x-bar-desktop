package xbar.desktop.platform.windows

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.ProcessCommandRunner

/** Регистрация схемы xbar:// в HKCU\\Software\\Classes (без прав администратора). */
object WindowsUriScheme {
    const val SCHEME = "xbar"

    /**
     * reg.exe не принимает кавычки в /d при запуске через ProcessBuilder,
     * поэтому регистрируем через временный .reg-файл в UTF-16LE с BOM.
     */
    internal fun regFileContent(exe: String): String {
        val command = "\"$exe\" \"%1\""
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        return listOf(
            "Windows Registry Editor Version 5.00",
            "",
            "[HKEY_CURRENT_USER\\Software\\Classes\\$SCHEME]",
            "@=\"URL:X-BAR\"",
            "\"URL Protocol\"=\"\"",
            "",
            "[HKEY_CURRENT_USER\\Software\\Classes\\$SCHEME\\shell\\open\\command]",
            "@=\"$command\"",
            "",
        ).joinToString("\r\n")
    }

    fun register(exe: String, runner: CommandRunner = ProcessCommandRunner): Boolean {
        var file: Path? = null
        return try {
            val temp = Files.createTempFile("xbar-uri-", ".reg")
            file = temp
            val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            Files.write(temp, bom + regFileContent(exe).toByteArray(StandardCharsets.UTF_16LE))
            runner.run(listOf("reg", "import", temp.toString())).code == 0
        } catch (_: Throwable) {
            false
        } finally {
            file?.let { runCatching { Files.deleteIfExists(it) } }
        }
    }
}
