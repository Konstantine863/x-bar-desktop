package xbar.desktop.platform.windows

import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.ProcessCommandRunner

/** Регистрация схемы xbar:// в HKCU\Software\Classes (без прав администратора). */
object WindowsUriScheme {
    const val SCHEME = "xbar"

    internal fun commands(exe: String): List<List<String>> = listOf(
        listOf("reg", "add", "HKCU\\Software\\Classes\\$SCHEME", "/ve", "/t", "REG_SZ", "/d", "URL:X-BAR", "/f"),
        listOf("reg", "add", "HKCU\\Software\\Classes\\$SCHEME", "/v", "URL Protocol", "/t", "REG_SZ", "/d", "", "/f"),
        listOf(
            "reg", "add", "HKCU\\Software\\Classes\\$SCHEME\\shell\\open\\command",
            "/ve", "/t", "REG_SZ", "/d", "\"$exe\" \"%1\"", "/f",
        ),
    )

    fun register(exe: String, runner: CommandRunner = ProcessCommandRunner): Boolean =
        commands(exe).all { runner.run(it).code == 0 }
}
