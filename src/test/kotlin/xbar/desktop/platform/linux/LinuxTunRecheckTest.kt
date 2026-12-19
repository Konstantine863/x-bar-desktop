package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult

/**
 * T040: после выдачи capabilities и после обновления (которое заменяет core/xray)
 * статус перечитывается, а не берётся из кэша. Сброшенные caps => снова Missing.
 */
class LinuxTunRecheckTest {
    private fun coreUnder(dir: Path): Path {
        val core = dir.resolve("lib/app/resources/core/xray")
        core.parent.createDirectories()
        Files.writeString(core, "xray")
        return core
    }

    private fun paths(dir: Path): LinuxPaths =
        LinuxPaths(env = mapOf("HOME" to dir.toString()), appPath = null, cwd = dir)

    private fun access(dir: Path, runner: FakeCommandRunner): LinuxTunAccess =
        LinuxTunAccess(paths(dir), runner, LinuxTunFileProbe { LinuxTunFileFacts.safe() }, getcapPath = null)

    @Test
    fun `после setcap повторное чтение показывает Granted, а сброс caps - снова Missing`() {
        val dir = Files.createTempDirectory("tun-recheck")
        coreUnder(dir)
        var caps = ""
        val runner = FakeCommandRunner { command ->
            if (command.first() == "getcap") CommandResult(0, caps, "") else {
                caps = "cap_net_admin,cap_net_raw=ep"
                CommandResult(0, "", "")
            }
        }
        val tun = access(dir, runner)

        val granted = tun.request(null)
        assertEquals(TunRequestResult.Outcome.GRANTED, granted.outcome)
        assertEquals(TunAccess.Granted, tun.status())

        // Обновление deb заменило core/xray: capabilities сброшены.
        caps = ""
        val afterUpdate = assertIs<TunAccess.Missing>(tun.status())
        assertEquals(paths(dir).coreExecutable.toString(), afterUpdate.command.last())
    }

    @Test
    fun `смена владельца или прав core перечитывается и даёт Unsupported`() {
        val dir = Files.createTempDirectory("tun-recheck")
        coreUnder(dir)
        var facts = LinuxTunFileFacts.safe()
        val runner = FakeCommandRunner { CommandResult(0, "cap_net_admin,cap_net_raw=ep", "") }
        val tun = LinuxTunAccess(paths(dir), runner, LinuxTunFileProbe { facts }, getcapPath = null)
        assertEquals(TunAccess.Granted, tun.status())

        // Обновление распаковало core/xray с чужим владельцем или записью группе.
        facts = LinuxTunFileFacts(true, true, coreRootOwned = false, groupWritable = false, othersWritable = false)
        val afterUpdate = assertIs<TunAccess.Unsupported>(tun.status())
        assertEquals("небезопасные права: core/xray не принадлежит root", afterUpdate.reason)
    }

    @Test
    fun `статус не кэшируется между вызовами`() {
        val dir = Files.createTempDirectory("tun-recheck")
        coreUnder(dir)
        var calls = 0
        val runner = FakeCommandRunner {
            calls += 1
            if (calls == 1) CommandResult(0, "cap_net_admin,cap_net_raw=ep", "") else CommandResult(0, "", "")
        }
        val tun = access(dir, runner)
        assertEquals(TunAccess.Granted, tun.status())
        assertIs<TunAccess.Missing>(tun.status())
        assertEquals(2, calls)
    }
}
