package xbar.desktop.platform.windows

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner

class WindowsUriSchemeTest {

    @Test
    fun commandsRegisterSchemeAndHandlerInCurrentUser() {
        val exe = "C:\\Program Files\\X-BAR\\X-BAR.exe"
        val commands = WindowsUriScheme.commands(exe)
        assertEquals(3, commands.size)
        commands.forEach { assertEquals("reg", it.first()) }
        assertTrue(commands[0].contains("HKCU\\Software\\Classes\\xbar"))
        assertTrue(commands[0].contains("URL:X-BAR"))
        assertTrue(commands[1].containsAll(listOf("URL Protocol", "/t", "REG_SZ", "", "/f")))
        val handler = commands[2]
        assertTrue(handler.contains("HKCU\\Software\\Classes\\xbar\\shell\\open\\command"))
        assertEquals("\"$exe\" \"%1\"", handler[handler.indexOf("/d") + 1])
    }

    @Test
    fun registerRequiresAllThreeCommands() {
        val calls = mutableListOf<List<String>>()
        assertTrue(WindowsUriScheme.register("C:\\X-BAR.exe", FakeCommandRunner { calls.add(it); CommandResult(0, "", "") }))
        assertEquals(3, calls.size)
        assertFalse(WindowsUriScheme.register("C:\\X-BAR.exe", FakeCommandRunner { CommandResult(1, "", "") }))
    }
}
