package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.AppLog
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T025 / FR-011: HWID Linux = SHA-256(machine-id | hostname | os-release | версия ОС).
 * Fallback — /var/lib/dbus/machine-id; сырой machine-id в журнал не пишется.
 */
class LinuxHwidTest {

    private val tmp: Path = Files.createTempDirectory("xbar-hwid")
    private val machineId = "0123456789abcdef0123456789abcdef"

    private fun file(name: String, text: String): Path {
        val path = tmp.resolve(name)
        Files.writeString(path, text)
        return path
    }

    private fun hwid(
        machineIdFile: Path = file("machine-id", machineId + "\n"),
        fallbackFile: Path = tmp.resolve("dbus-machine-id"),
        osReleaseFile: Path = file("os-release", "NAME=\"Test Linux\"\nVERSION_ID=\"1.0\"\n"),
        host: String = "host1",
        version: String = "6.1.0",
    ) = LinuxHwid(
        machineIdFile = machineIdFile,
        fallbackMachineIdFile = fallbackFile,
        osReleaseFile = osReleaseFile,
        hostname = { host },
        osVersion = { version },
    )

    /** Читает HWID с журналом в подменённом dataDir и возвращает (id, журнал). */
    private fun readWithLog(store: LinuxHwid): Pair<String, String> {
        val dataDir = Files.createTempDirectory("xbar-hwid-log")
        Platforms.overrideForTests(FakePlatform(dataDir = dataDir))
        val verbose = AppLog.verbose
        AppLog.verbose = true
        try {
            val value = store.read()
            val logFile = dataDir.resolve("logs").resolve("app.log")
            val log = runCatching { Files.readString(logFile) }.getOrDefault("")
            return value to log
        } finally {
            AppLog.verbose = verbose
            Platforms.resetForTests()
        }
    }

    @Test
    fun returnsDeterministicSha256Prefix() {
        val store = hwid()
        val first = store.read()
        val second = store.read()
        assertEquals(first, second)
        assertEquals(32, first.length, first)
        assertTrue(Regex("[0-9A-F]{32}").matches(first), first)
    }

    @Test
    fun machineIdAndHostnameAffectResult() {
        val base = hwid().read()
        assertFalse(base == hwid(machineIdFile = file("machine-id-2", "fedcba9876543210fedcba9876543210")).read())
        assertFalse(base == hwid(host = "host2").read())
    }

    @Test
    fun fallbackDbusMachineIdIsUsedWhenEtcMissing() {
        val fallback = file("dbus-machine-id", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
        val store = hwid(machineIdFile = tmp.resolve("no-such-machine-id"), fallbackFile = fallback)
        val (value, log) = readWithLog(store)
        assertEquals(32, value.length, value)
        assertTrue(Regex("[0-9A-F]{32}").matches(value), value)
        assertTrue(log.contains("HWID: machine-id прочитан из " + fallback), log)
        assertFalse(log.contains("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"), log)
    }

    @Test
    fun noMachineIdStillProducesStableIdAndWarns() {
        val store = hwid(machineIdFile = tmp.resolve("missing"), fallbackFile = tmp.resolve("missing-too"))
        val (value, log) = readWithLog(store)
        assertEquals(32, value.length, value)
        assertTrue(Regex("[0-9A-F]{32}").matches(value), value)
        assertTrue(log.contains("machine-id не найден"), log)
    }

    @Test
    fun rawMachineIdIsNotWrittenToLog() {
        val (_, log) = readWithLog(hwid())
        assertTrue(log.contains("HWID: machine-id прочитан из"), log)
        assertFalse(log.contains(machineId), "сырой machine-id попал в журнал: " + log)
    }
}
