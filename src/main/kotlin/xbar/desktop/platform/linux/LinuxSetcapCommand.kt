package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path

/** Capabilities, минимально нужные xray для TUN (research.md §4). */
internal const val LINUX_TUN_CAPABILITIES = "cap_net_admin,cap_net_raw+ep"

/**
 * Команда выдачи capabilities: pkexec + setcap и отдельные аргументы, без `sh -c`.
 * Тот же список показывается пользователю в [xbar.desktop.platform.TunAccess.Missing.command].
 */
internal fun linuxSetcapCommand(core: Path): List<String> = listOf(
    LinuxPrivilegeTools.PKEXEC_PATH,
    "/usr/sbin/setcap",
    LINUX_TUN_CAPABILITIES,
    core.toString(),
)

/**
 * Инструменты выдачи прав и проверка их наличия (ТЗ п.3). Стандартные пути вместо
 * `command -v`: Kotlin-код не запускает шелл, а тесты на Windows-хосте не должны
 * ломаться об отсутствующие в PATH файлы. Шов [LinuxPrivilegeCheck] подменяется
 * в тестах; [LinuxPrivilegeTools] — реальная проверка путей.
 */
internal object LinuxPrivilegeTools {
    const val PKEXEC_PATH = "/usr/bin/pkexec"
    val pkexecPath: Path = Path.of(PKEXEC_PATH)
    val setcapPath: Path = Path.of("/usr/sbin/setcap")
    val getcapCandidates: List<String> = listOf(
        "/usr/sbin/getcap",
        "/usr/bin/getcap",
        "/sbin/getcap",
        "/bin/getcap",
    )

    /** На Debian 13 pkexec — отдельный пакет; на старых системах он входит в policykit-1. */
    const val INSTALL_HINT = "sudo apt-get install pkexec libcap2-bin"

    fun pkexecMissing(): Boolean = !Files.isExecutable(pkexecPath)

    fun setcapMissing(): Boolean = !Files.isExecutable(setcapPath)

    /** getcap ищется абсолютными путями: GUI-сессии часто не содержат /usr/sbin в PATH. */
    fun getcapPath(): String? = getcapCandidates.firstOrNull { Files.isExecutable(Path.of(it)) }

    fun getcapMissing(): Boolean = getcapPath() == null

    /** Причина, если pkexec, setcap или getcap отсутствует; null — все доступны. */
    fun missingReason(): String? {
        val missing = mutableListOf<String>()
        if (pkexecMissing()) missing += "pkexec"
        if (setcapMissing()) missing += "setcap"
        if (getcapMissing()) missing += "getcap"
        if (missing.isEmpty()) return null
        return "нет " + missing.joinToString(" и ") + ": установите " + INSTALL_HINT +
            " (на старых дистрибутивах pkexec входит в policykit-1)"
    }
}

/** Шов проверки наличия инструментов прав: [missingReason] null — всё доступно. */
fun interface LinuxPrivilegeCheck {
    fun missingReason(): String?
}
