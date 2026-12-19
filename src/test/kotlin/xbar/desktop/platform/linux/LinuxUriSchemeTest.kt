package xbar.desktop.platform.linux

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner

class LinuxUriSchemeTest {

    @Test
    fun desktopEntryRegistersUrlHandler() {
        val tmp = Files.createTempDirectory("xbar-uri-entry")
        val paths = LinuxPaths(env = mapOf("HOME" to tmp.toString()), userHome = tmp)
        val entry = LinuxUriScheme(paths).desktopEntry("/opt/X BAR/bin/x-bar")
        assertTrue(entry.startsWith("[Desktop Entry]\n"))
        assertTrue(entry.contains("Name=X-BAR\n"))
        assertTrue(entry.contains("Exec=\"/opt/X BAR/bin/x-bar\" %u\n"))
        assertTrue(entry.contains("NoDisplay=true\n"))
        assertTrue(entry.contains("MimeType=x-scheme-handler/xbar;\n"))
    }

    @Test
    fun mimeDefaultIsInsertedReplacedAndPreservesOtherSections() {
        val empty = LinuxUriScheme.upsertMimeDefault("")
        assertEquals("[Default Applications]\nx-scheme-handler/xbar=x-bar-url.desktop\n", empty)

        val existing = "[Added Associations]\ntext/plain=org.gnome.TextEditor.desktop\n\n" +
            "[Default Applications]\ntext/html=firefox.desktop\nx-scheme-handler/xbar=old.desktop\n" +
            "\n[Removed Associations]\nimage/png=foo.desktop\n"
        val updated = LinuxUriScheme.upsertMimeDefault(existing)
        assertTrue(updated.contains("[Default Applications]\ntext/html=firefox.desktop\nx-scheme-handler/xbar=x-bar-url.desktop"))
        assertTrue(updated.contains("text/plain=org.gnome.TextEditor.desktop"))
        assertTrue(updated.contains("[Removed Associations]\nimage/png=foo.desktop"))
        assertEquals(1, updated.lines().count { it.startsWith("x-scheme-handler/xbar=") })

        val withOther = "[Added Associations]\ntext/plain=a.desktop\n"
        val appended = LinuxUriScheme.upsertMimeDefault(withOther)
        assertTrue(appended.contains("text/plain=a.desktop\n\n[Default Applications]\nx-scheme-handler/xbar=x-bar-url.desktop\n"))
    }

    @Test
    fun registerWritesDesktopFileAndFallsBackToMimeAppsWhenXdgMimeFails() {
        val tmp = Files.createTempDirectory("xbar-uri-register")
        val exe = tmp.resolve("app/bin/x-bar")
        Files.createDirectories(exe.parent)
        Files.writeString(exe, "#!/bin/sh\n")
        val commands = mutableListOf<List<String>>()
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.toString(), "XDG_DATA_HOME" to tmp.resolve("data").toString(), "XDG_CONFIG_HOME" to tmp.resolve("config").toString()),
            appPath = exe.toString(),
            userHome = tmp,
        )
        val scheme = LinuxUriScheme(paths, FakeCommandRunner { command ->
            commands.add(command)
            CommandResult(1, "", "xdg-mime not found")
        })
        val result = scheme.register()
        assertTrue(result.ok, result.message)
        assertEquals(listOf(listOf("xdg-mime", "default", "x-bar-url.desktop", "x-scheme-handler/xbar")), commands)
        val desktop = tmp.resolve("data/applications/x-bar-url.desktop")
        assertTrue(Files.isRegularFile(desktop))
        val entry = Files.readString(desktop, StandardCharsets.UTF_8)
        assertEquals(scheme.desktopEntry(paths.appRoot.resolve("bin").resolve("x-bar").toString()), entry)
        assertTrue(entry.contains("%u"), entry)
        val mime = Files.readString(tmp.resolve("config/mimeapps.list"), StandardCharsets.UTF_8)
        assertTrue(mime.contains("x-scheme-handler/xbar=x-bar-url.desktop"))
    }

    @Test
    fun registerFailsWithoutInstalledExecutable() {
        val tmp = Files.createTempDirectory("xbar-uri-missing")
        val paths = LinuxPaths(env = mapOf("HOME" to tmp.toString()), appPath = tmp.resolve("app/bin/x-bar").toString(), userHome = tmp)
        var called = false
        val result = LinuxUriScheme(paths, FakeCommandRunner { called = true; CommandResult(0, "", "") }).register()
        assertFalse(result.ok)
        assertFalse(called)
        assertFalse(Files.exists(tmp.resolve("data/applications/x-bar-url.desktop")))
        assertTrue(result.message.orEmpty().contains("нет файла"))
    }
}
