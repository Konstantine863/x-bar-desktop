package xbar.desktop.platform.windows

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner

class WindowsUriSchemeTest {

    @Test
    fun regFileRegistersSchemeAndQuotedHandlerInCurrentUser() {
        val exe = "C:\\Program Files\\X-BAR\\X-BAR.exe"
        val text = WindowsUriScheme.regFileContent(exe)
        assertTrue(text.startsWith("Windows Registry Editor Version 5.00\r\n"))
        assertTrue(text.contains("[HKEY_CURRENT_USER\\Software\\Classes\\xbar]\r\n"))
        assertTrue(text.contains("@=\"URL:X-BAR\""))
        assertTrue(text.contains("\"URL Protocol\"=\"\""))
        assertTrue(text.contains("[HKEY_CURRENT_USER\\Software\\Classes\\xbar\\shell\\open\\command]\r\n"))
        assertTrue(text.contains("@=\"\\\"C:\\\\Program Files\\\\X-BAR\\\\X-BAR.exe\\\" \\\"%1\\\"\""))
    }

    @Test
    fun registerImportsUtf16RegFileAndDeletesIt() {
        val calls = mutableListOf<List<String>>()
        val seen = mutableListOf<ByteArray>()
        val ok = WindowsUriScheme.register("C:\\X-BAR.exe", FakeCommandRunner { command ->
            calls.add(command)
            seen.add(Files.readAllBytes(Path.of(command.last())))
            CommandResult(0, "", "")
        })
        assertTrue(ok)
        assertEquals(1, calls.size)
        assertEquals(listOf("reg", "import"), calls[0].take(2))
        assertEquals(0xFF.toByte(), seen[0][0])
        assertEquals(0xFE.toByte(), seen[0][1])
        val text = String(seen[0], 2, seen[0].size - 2, StandardCharsets.UTF_16LE)
        assertTrue(text.contains("@=\"\\\"C:\\\\X-BAR.exe\\\" \\\"%1\\\"\""))
        assertFalse(Files.exists(Path.of(calls[0].last())))
    }

    @Test
    fun registerFailsWhenImportFails() {
        assertFalse(WindowsUriScheme.register("C:\\X-BAR.exe", FakeCommandRunner { CommandResult(1, "", "") }))
    }
}
