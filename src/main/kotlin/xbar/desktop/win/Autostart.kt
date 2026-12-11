package xbar.desktop.win

import java.io.File
import xbar.desktop.data.AppLog

/** Автозапуск через ключ HKCU\...\Run (без прав администратора, как в Android-версии через BOOT_COMPLETED). */
object Autostart {

    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
    private const val VALUE_NAME = "X-BAR"

    fun isEnabled(): Boolean = runCatching {
        val process = ProcessBuilder("reg", "query", RUN_KEY, "/v", VALUE_NAME)
            .redirectErrorStream(true).start()
        process.waitFor() == 0
    }.getOrDefault(false)

    fun setEnabled(enabled: Boolean) {
        val result = if (enabled) {
            runCatching { createValue(launchCommand()) }
        } else {
            runCatching {
                ProcessBuilder("reg", "delete", RUN_KEY, "/v", VALUE_NAME, "/f").redirectErrorStream(true).start().waitFor()
            }
        }
        result.onFailure { AppLog.w("Autostart", "Не удалось изменить автозапуск: " + it.message) }
        AppLog.i("Autostart", if (enabled) "Автозапуск включён" else "Автозапуск выключен")
    }

    private fun createValue(command: String): Int =
        ProcessBuilder("reg", "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", command, "/f")
            .redirectErrorStream(true).start().waitFor()

    private fun launchCommand(): String {
        val exe = executable()
        return "\"" + exe + "\" --tray"
    }

    private fun executable(): String {
        System.getProperty("jpackage.app-path")?.let { return it }
        val candidate = ProcessHandle.current().info().command().orElse(null)
        if (candidate != null && candidate.lowercase().endsWith(".exe") &&
            !candidate.lowercase().endsWith("java.exe") && !candidate.lowercase().endsWith("javaw.exe")
        ) {
            return candidate
        }
        return File(System.getProperty("java.home"), "bin/java.exe").absolutePath
    }
}
