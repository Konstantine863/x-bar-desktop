package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult

class LinuxTunAccessTest {
    private fun root(): Path = Files.createTempDirectory("tun-access")

    private fun paths(dir: Path, coreExists: Boolean = true): LinuxPaths {
        val core = dir.resolve("lib/app/resources/core/xray")
        core.parent.createDirectories()
        if (coreExists) Files.writeString(core, "xray")
        return LinuxPaths(env = mapOf("HOME" to dir.toString()), appPath = null, cwd = dir)
    }

    private fun access(
        dir: Path,
        runner: FakeCommandRunner = FakeCommandRunner(),
        probe: LinuxTunFileProbe = LinuxTunFileProbe { LinuxTunFileFacts.safe() },
        coreExists: Boolean = true,
        getcapPath: String? = null,
    ): LinuxTunAccess = LinuxTunAccess(paths(dir, coreExists), runner, probe, getcapPath = getcapPath)

    private fun getcap(caps: String): (List<String>) -> CommandResult = { CommandResult(0, caps, "") }

    @Test
    fun `без dev-net-tun - Unsupported`() {
        val status = access(root(), probe = LinuxTunFileProbe { LinuxTunFileFacts.safe(tunPresent = false) }).status()
        assertEquals("нет /dev/net/tun", assertIs<TunAccess.Unsupported>(status).reason)
    }

    @Test
    fun `core с записью группе или не root - Unsupported`() {
        val groupWritable = LinuxTunFileFacts(true, true, true, groupWritable = true, othersWritable = false)
        assertIs<TunAccess.Unsupported>(access(root(), probe = LinuxTunFileProbe { groupWritable }).status())

        val notRoot = LinuxTunFileFacts(true, true, coreRootOwned = false, groupWritable = false, othersWritable = false)
        val reason = assertIs<TunAccess.Unsupported>(access(root(), probe = LinuxTunFileProbe { notRoot }).status()).reason
        assertTrue(reason.contains("небезопасные права"), reason)
    }

    @Test
    fun `нет getcap - Unknown`() {
        val runner = FakeCommandRunner { CommandResult(127, "", "getcap: command not found") }
        val status = access(root(), runner).status()
        assertEquals("getcap не найден", assertIs<TunAccess.Unknown>(status).reason)
    }

    @Test
    fun `оба cap_net_admin и cap_net_raw - Granted без кэша`() {
        val runner = FakeCommandRunner(getcap("/tmp/core/xray cap_net_admin,cap_net_raw=ep"))
        val dir = root()
        assertEquals(TunAccess.Granted, access(dir, runner).status())
        // T040: повторный вызов перечитывает getcap, ответ не кэшируется.
        assertEquals(TunAccess.Granted, access(dir, runner).status())
        assertEquals(2, runner.calls.size)
        assertEquals(listOf("getcap", paths(dir).coreExecutable.toString()), runner.calls.first())
    }

    @Test
    fun `getcap запускается по абсолютному пути, а не по PATH`() {
        val dir = root()
        val runner = FakeCommandRunner(getcap("/x cap_net_admin,cap_net_raw=ep"))
        assertEquals(TunAccess.Granted, access(dir, runner, getcapPath = "/usr/sbin/getcap").status())
        assertEquals(listOf("/usr/sbin/getcap", paths(dir).coreExecutable.toString()), runner.calls.single())
    }

    @Test
    fun `частичные capabilities - Missing с командой setcap из отдельных аргументов`() {
        val runner = FakeCommandRunner(getcap("/tmp/core/xray cap_net_admin=ep"))
        val dir = root()
        val missing = assertIs<TunAccess.Missing>(access(dir, runner).status())
        val core = paths(dir).coreExecutable
        assertEquals(listOf("/usr/bin/pkexec", "/usr/sbin/setcap", "cap_net_admin,cap_net_raw+ep", core.toString()), missing.command)
        assertTrue(missing.reason.contains("capabilities"), missing.reason)
    }

    @Test
    fun `pkexec 0 и повторный getcap с caps - GRANTED`() {
        var getcapCalls = 0
        val runner = FakeCommandRunner { command ->
            when (command.first()) {
                "getcap" -> {
                    getcapCalls += 1
                    if (getcapCalls == 1) CommandResult(0, "", "") else CommandResult(0, "cap_net_admin,cap_net_raw=ep", "")
                }
                else -> CommandResult(0, "", "")
            }
        }
        val dir = root()
        val result = access(dir, runner).request(null)
        assertEquals(TunRequestResult.Outcome.GRANTED, result.outcome)
        assertEquals(0, result.exitCode)
        assertEquals(2, runner.calls.count { it.first() == "getcap" })
        val pkexec = runner.calls.single { it.first() == "/usr/bin/pkexec" }
        assertEquals(listOf("/usr/bin/pkexec", "/usr/sbin/setcap", "cap_net_admin,cap_net_raw+ep", paths(dir).coreExecutable.toString()), pkexec)
    }

    @Test
    fun `pkexec 0 но cap сброшены - FAILED, а не Granted`() {
        val runner = FakeCommandRunner { command ->
            if (command.first() == "getcap") CommandResult(0, "", "") else CommandResult(0, "", "")
        }
        val result = access(root(), runner).request(null)
        assertEquals(TunRequestResult.Outcome.FAILED, result.outcome)
        assertEquals(0, result.exitCode)
        assertTrue(result.message.orEmpty().contains("не применились"), result.message.orEmpty())
    }

    @Test
    fun `pkexec 126 - DENIED (отмена или нет polkit)`() {
        val runner = FakeCommandRunner { command ->
            if (command.first() == "getcap") CommandResult(0, "", "") else CommandResult(126, "", "")
        }
        val result = access(root(), runner).request(null)
        assertEquals(TunRequestResult.Outcome.DENIED, result.outcome)
        assertEquals(126, result.exitCode)
    }

    @Test
    fun `pkexec 127 - DENIED (нет pkexec или setcap)`() {
        val runner = FakeCommandRunner { command ->
            if (command.first() == "getcap") CommandResult(0, "", "") else CommandResult(127, "", "")
        }
        val result = access(root(), runner).request(null)
        assertEquals(TunRequestResult.Outcome.DENIED, result.outcome)
        assertEquals(127, result.exitCode)
        assertTrue(result.message.orEmpty().contains("libcap2-bin"), result.message.orEmpty())
    }

    @Test
    fun `уже Granted - request не вызывает pkexec`() {
        val runner = FakeCommandRunner(getcap("cap_net_admin,cap_net_raw=ep"))
        val result = access(root(), runner).request(null)
        assertEquals(TunRequestResult.Outcome.GRANTED, result.outcome)
        assertEquals(listOf("getcap"), runner.calls.map { it.first() })
    }

    @Test
    fun `нет TUN - request возвращает FAILED с причиной`() {
        val result = access(root(), probe = LinuxTunFileProbe { LinuxTunFileFacts.safe(tunPresent = false) }).request(null)
        assertEquals(TunRequestResult.Outcome.FAILED, result.outcome)
        assertEquals("нет /dev/net/tun", result.message)
    }

    @Test
    fun `restart не запускает pkexec`() {
        val runner = FakeCommandRunner(getcap("cap_net_admin,cap_net_raw=ep"))
        access(root(), runner).restart(null)
        assertTrue(runner.calls.isEmpty())
    }

    @Test
    fun `нет pkexec или setcap - Unsupported до getcap`() {
        val runner = FakeCommandRunner(getcap("cap_net_admin,cap_net_raw=ep"))
        val access = LinuxTunAccess(
            paths(root()),
            runner,
            LinuxTunFileProbe { LinuxTunFileFacts.safe() },
            LinuxPrivilegeCheck { "нет pkexec: установите " + LinuxPrivilegeTools.INSTALL_HINT },
        )
        val status = access.status()
        val reason = assertIs<TunAccess.Unsupported>(status).reason
        assertTrue(reason.contains("pkexec"), reason)
        assertTrue(runner.calls.isEmpty(), "без инструментов прав getcap не запускается")
    }
}
