package xbar.desktop.platform.linux

import java.nio.file.Path

/** Capabilities, минимально нужные xray для TUN (research.md §4). */
internal const val LINUX_TUN_CAPABILITIES = "cap_net_admin,cap_net_raw+ep"

/**
 * Команда выдачи capabilities: pkexec + setcap и отдельные аргументы, без `sh -c`.
 * Тот же список показывается пользователю в [xbar.desktop.platform.TunAccess.Missing.command].
 */
internal fun linuxSetcapCommand(core: Path): List<String> = listOf(
    "pkexec",
    "/usr/sbin/setcap",
    LINUX_TUN_CAPABILITIES,
    core.toString(),
)
