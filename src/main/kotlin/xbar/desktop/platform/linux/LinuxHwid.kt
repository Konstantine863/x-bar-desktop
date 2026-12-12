package xbar.desktop.platform.linux

import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import xbar.desktop.data.AppLog

/**
 * HWID Linux (FR-011, research.md §2): SHA-256(/etc/machine-id + hostname + os-release + os.version + "xbar").
 * Fallback machine-id — /var/lib/dbus/machine-id, затем только hostname и версия ОС с записью в журнал.
 * Сырой machine-id в журнал не попадает: пишем лишь источник.
 */
class LinuxHwid(
    private val machineIdFile: Path = Path.of("/etc/machine-id"),
    private val fallbackMachineIdFile: Path = Path.of("/var/lib/dbus/machine-id"),
    private val osReleaseFile: Path = Path.of("/etc/os-release"),
    private val hostname: () -> String = { detectHostname() },
    private val osVersion: () -> String = { System.getProperty("os.version").orEmpty() },
) {
    fun read(): String {
        val (machineId, source) = readMachineId()
        if (machineId == null) {
            AppLog.w(TAG, "machine-id не найден: HWID считается из hostname и версии ОС")
        } else {
            AppLog.d(TAG, "HWID: machine-id прочитан из " + source)
        }
        val raw = buildString {
            append(machineId.orEmpty())
            append('|')
            append(hostname().trim())
            append('|')
            append(readText(osReleaseFile).trim())
            append('|')
            append(osVersion().trim())
            append("|xbar")
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { byte -> "%02X".format(byte) }.take(32)
    }

    /** Первый непустой machine-id: /etc/machine-id, затем /var/lib/dbus/machine-id. */
    private fun readMachineId(): Pair<String?, Path?> {
        for (file in listOf(machineIdFile, fallbackMachineIdFile)) {
            val id = readText(file).trim()
            if (id.isNotEmpty()) return id to file
        }
        return null to null
    }

    private fun readText(file: Path): String =
        runCatching { Files.readString(file, StandardCharsets.UTF_8) }.getOrDefault("")

    private companion object {
        const val TAG = "HwidLinux"

        fun detectHostname(): String {
            val env = System.getenv("HOSTNAME")
            if (!env.isNullOrBlank()) return env
            return runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("")
        }
    }
}
