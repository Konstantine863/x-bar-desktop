package xbar.desktop.win

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.io.File
import xbar.desktop.data.AppLog

/** Вызовы оболочки Windows: проверка прав и перезапуск с повышением (UAC). */
private interface Shell32 : StdCallLibrary {
    fun IsUserAnAdmin(): Boolean

    fun ShellExecuteW(
        hwnd: Pointer?,
        lpOperation: String?,
        lpFile: String?,
        lpParameters: String?,
        lpDirectory: String?,
        nShowCmd: Int,
    ): Pointer?

    companion object {
        val INSTANCE: Shell32 = Native.load("shell32", Shell32::class.java, W32APIOptions.UNICODE_OPTIONS)
    }
}

object Admin {

    /** Признак запуска с правами администратора (нужно для режима TUN). */
    val isElevated: Boolean by lazy {
        runCatching { Shell32.INSTANCE.IsUserAnAdmin() }.getOrDefault(false)
    }

    /**
     * Перезапуск приложения с правами администратора.
     * [pendingConnect] — узел, к которому нужно подключиться в новой копии (пробрасывается как --autoconnect <имя>).
     */
    fun restartElevated(pendingConnect: String?): Boolean {
        val command = selfCommand()
        val parameters = buildList {
            addAll(command.drop(1))
            if (!pendingConnect.isNullOrBlank()) {
                add("--autoconnect")
                add(pendingConnect)
            }
        }.joinToString(" ") { quote(it) }
        val directory = File(".").absoluteFile.parent
        AppLog.i("Admin", "Перезапуск с повышением прав: " + command[0] + " " + parameters)
        val result = runCatching {
            Shell32.INSTANCE.ShellExecuteW(null, "runas", command[0], parameters, System.getProperty("user.dir"), 1)
        }.getOrNull()
        val ok = result != null && Pointer.nativeValue(result) > 32
        if (!ok) AppLog.w("Admin", "UAC отклонён или оболочка не запущена: " + command[0])
        return ok
    }

    /** Команда запуска этой же копии приложения. */
    private fun selfCommand(): List<String> {
        val candidate = ProcessHandle.current().info().command().orElse(null)
        if (candidate != null && candidate.lowercase().endsWith(".exe") &&
            !candidate.lowercase().endsWith("java.exe") && !candidate.lowercase().endsWith("javaw.exe")
        ) {
            return listOf(candidate)
        }
        System.getProperty("jpackage.app-path")?.let { return listOf(it) }
        val java = File(System.getProperty("java.home"), "bin/java.exe").absolutePath
        return listOf(java, "-cp", System.getProperty("java.class.path"), "xbar.desktop.MainKt")
    }

    private fun quote(value: String): String = if (value.contains(' ')) "\"" + value + "\"" else value
}
