package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import xbar.desktop.data.AppLog
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.ProcessCommandRunner
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult

/**
 * Факты о файлах, от которых зависит TUN. Вынесены в шов, чтобы проверять
 * сценарии на Windows-хосте: /dev/net/tun и POSIX-права там недоступны.
 */
data class LinuxTunFileFacts(
    val tunPresent: Boolean,
    val coreRegular: Boolean,
    val coreRootOwned: Boolean,
    val groupWritable: Boolean,
    val othersWritable: Boolean,
) {
    /** capabilities на core/xray допустимы только для root-owned файла без записи группе/всем. */
    val coreSafe: Boolean
        get() = coreRegular && coreRootOwned && !groupWritable && !othersWritable

    companion object {
        /** Безопасное состояние по умолчанию для тестов и явных вызовов. */
        fun safe(tunPresent: Boolean = true): LinuxTunFileFacts =
            LinuxTunFileFacts(tunPresent, true, true, false, false)
    }
}

fun interface LinuxTunFileProbe {
    fun inspect(core: Path): LinuxTunFileFacts
}

/** Реальная проверка: /dev/net/tun и POSIX-владелец/права core/xray. */
object SystemLinuxTunFileProbe : LinuxTunFileProbe {
    private val tunDevice: Path = Path.of("/dev/net/tun")

    override fun inspect(core: Path): LinuxTunFileFacts {
        val tunPresent = Files.exists(tunDevice)
        var coreRegular = false
        var rootOwned = false
        var groupWritable = false
        var othersWritable = false
        try {
            coreRegular = Files.isRegularFile(core)
            rootOwned = (Files.getAttribute(core, "unix:uid") as? Int) == 0
            val permissions = Files.getPosixFilePermissions(core)
            groupWritable = PosixFilePermission.GROUP_WRITE in permissions
            othersWritable = PosixFilePermission.OTHERS_WRITE in permissions
        } catch (_: Exception) {
            // Нет POSIX-атрибутов или прав на чтение: TUN не выдаём (fail-closed).
        }
        return LinuxTunFileFacts(tunPresent, coreRegular, rootOwned, groupWritable, othersWritable)
    }
}

/**
 * TUN-права Linux: /dev/net/tun, getcap на xray и выдача capabilities через
 * `pkexec /usr/sbin/setcap`. Результат не кэшируется: обновление deb заменяет
 * core/xray и сбрасывает capabilities, поэтому каждый вызов перечитывает getcap
 * и owner/perm (T040).
 */
class LinuxTunAccess(
    private val paths: LinuxPaths,
    private val runner: CommandRunner = ProcessCommandRunner,
    private val probe: LinuxTunFileProbe = SystemLinuxTunFileProbe,
    private val privilegeCheck: LinuxPrivilegeCheck = LinuxPrivilegeCheck { null },
    private val getcapPath: String? = LinuxPrivilegeTools.getcapPath(),
) {
    fun status(): TunAccess {
        val core = paths.coreExecutable
        val facts = probe.inspect(core)
        if (!facts.tunPresent) return TunAccess.Unsupported("нет /dev/net/tun")
        if (!facts.coreSafe) return TunAccess.Unsupported(unsafeReason(core, facts))

        // Инструменты выдачи прав должны существовать заранее: иначе кнопка
        // «Выдать права» бессмысленна, а пользователь не поймёт причину (ТЗ п.3).
        privilegeCheck.missingReason()?.let { reason ->
            AppLog.w(TAG, "Инструменты прав недоступны: " + reason)
            return TunAccess.Unsupported(reason)
        }

        val getcap = runner.run(listOf(getcapPath ?: "getcap", core.toString()))
        if (getcap.code != 0) {
            val detail = getcap.stderr.ifBlank { getcap.stdout }.trim()
            AppLog.w(TAG, "getcap завершился с кодом " + getcap.code + (if (detail.isEmpty()) "" else ": " + detail))
            val reason = if (getcap.code == 127) {
                "getcap не найден"
            } else {
                "getcap завершился с кодом " + getcap.code + (if (detail.isEmpty()) "" else ": " + detail)
            }
            return TunAccess.Unknown(reason.trim())
        }
        if (hasBothCapabilities(getcap.stdout)) return TunAccess.Granted
        return TunAccess.Missing(
            linuxSetcapCommand(core),
            "нет capabilities cap_net_admin,cap_net_raw: выдайте права через pkexec setcap",
        )
    }

    fun request(connectTo: String?): TunRequestResult {
        val core = paths.coreExecutable
        when (val before = status()) {
            is TunAccess.Granted -> return TunRequestResult(TunRequestResult.Outcome.GRANTED)
            is TunAccess.Unsupported -> return TunRequestResult(TunRequestResult.Outcome.FAILED, before.reason)
            is TunAccess.Unknown -> return TunRequestResult(TunRequestResult.Outcome.FAILED, before.reason)
            is TunAccess.Missing -> Unit
        }

        val command = linuxSetcapCommand(core)
        val result = runner.run(command)
        return when (result.code) {
            0 -> afterSetcap(core)
            126 -> {
                AppLog.w(TAG, "pkexec отклонён: 126" + stderrSuffix(result))
                TunRequestResult(
                    TunRequestResult.Outcome.DENIED,
                    "Запрос прав отклонён: polkit недоступен или отменён (код 126). Остаёмся в режиме прокси",
                    exitCode = 126,
                )
            }
            127 -> {
                AppLog.w(TAG, "pkexec или setcap не найден: 127" + stderrSuffix(result))
                TunRequestResult(
                    TunRequestResult.Outcome.DENIED,
                    "pkexec или /usr/sbin/setcap не найден (код 127): установите " +
                        LinuxPrivilegeTools.INSTALL_HINT + ". " +
                        "Команда: " + command.joinToString(" "),
                    exitCode = 127,
                )
            }
            else -> {
                val detail = result.stderr.ifBlank { result.stdout }.ifBlank { "без вывода" }
                AppLog.w(TAG, "setcap завершился с кодом " + result.code + ": " + detail)
                TunRequestResult(
                    TunRequestResult.Outcome.FAILED,
                    "setcap завершился с кодом " + result.code + ": " + detail,
                    exitCode = result.code,
                )
            }
        }
    }

    /** После pkexec перечитываем getcap и owner/perm: код 0 ещё не доказывает, что cap появились. */
    private fun afterSetcap(core: Path): TunRequestResult {
        when (val after = status()) {
            is TunAccess.Granted -> {
                AppLog.i(TAG, "capabilities выданы: " + core.fileName)
                return TunRequestResult(TunRequestResult.Outcome.GRANTED, exitCode = 0)
            }
            is TunAccess.Missing -> return notApplied(after.reason)
            is TunAccess.Unsupported -> return notApplied(after.reason)
            is TunAccess.Unknown -> return notApplied(after.reason)
        }
    }

    private fun notApplied(reason: String): TunRequestResult {
        AppLog.w(TAG, "setcap вернул 0, но права не применились: " + reason)
        return TunRequestResult(
            TunRequestResult.Outcome.FAILED,
            "setcap завершился, но capabilities не применились: " + reason,
            exitCode = 0,
        )
    }

    fun restart(connectTo: String?) {
        // GUI не запускается под root (FR-019): перезапуск не нужен, TUN включается setcap.
        AppLog.i(TAG, "Перезапуск GUI под root не выполняется; для TUN выдаются capabilities")
    }

    private fun unsafeReason(core: Path, facts: LinuxTunFileFacts): String = when {
        !facts.coreRegular -> "небезопасные права: ядро не найдено: " + core
        !facts.coreRootOwned -> "небезопасные права: core/xray не принадлежит root"
        else -> "небезопасные права: core/xray доступен на запись группе или всем"
    }

    private fun hasBothCapabilities(getcapOutput: String): Boolean =
        getcapOutput.contains("cap_net_admin") && getcapOutput.contains("cap_net_raw")

    private fun stderrSuffix(result: CommandResult): String =
        if (result.stderr.isNotBlank()) ": " + result.stderr.trim() else ""

    private companion object {
        const val TAG = "TunLinux"
    }
}
