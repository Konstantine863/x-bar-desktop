package xbar.desktop.cli

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platforms

class CliArgsTest {

    @AfterEach
    fun tearDown() = Platforms.resetForTests()

    @Test
    fun parsesFixedCommands() {
        assertEquals(CliCommand.Help, CliArgs.parse(emptyList()))
        assertEquals(CliCommand.Help, CliArgs.parse(listOf("help")))
        assertEquals(CliCommand.Add("https://example.com/sub"), CliArgs.parse(listOf("add", "https://example.com/sub")))
        assertEquals(CliCommand.ListServers, CliArgs.parse(listOf("list")))
        assertEquals(CliCommand.Connect("1"), CliArgs.parse(listOf("connect", "1")))
        assertEquals(CliCommand.Invalid, CliArgs.parse(listOf("unknown")))
        assertEquals(CliCommand.Invalid, CliArgs.parse(listOf("add")))
        assertEquals(CliCommand.Invalid, CliArgs.parse(listOf("list", "extra")))
        assertEquals(CliCommand.Invalid, CliArgs.parse(listOf("help", "extra")))
        assertEquals(CliCommand.Invalid, CliArgs.parse(listOf("connect")))
    }

    @Test
    fun noCommandPrintsHelpAndExitsZero() {
        linuxPlatform()
        val result = runCli(emptyList())
        assertEquals(0, result.code)
        assertTrue(result.out.contains("x-bar cli add <url>"))
        assertTrue(result.err.isEmpty())
    }

    @Test
    fun refusesOnNonLinux() {
        Platforms.overrideForTests(FakePlatform(os = OsFamily.WINDOWS))
        val result = runCli(listOf("list"))
        assertEquals(1, result.code)
        assertTrue(result.err.contains("CLI доступен только в Linux"))
        assertTrue(result.out.isEmpty())
    }

    @Test
    fun unknownCommandPrintsHelpToStderrAndExitsOne() {
        linuxPlatform()
        val result = runCli(listOf("nope"))
        assertEquals(1, result.code)
        assertTrue(result.err.contains("x-bar cli add <url>"))
        assertTrue(result.out.isEmpty())
    }
}
