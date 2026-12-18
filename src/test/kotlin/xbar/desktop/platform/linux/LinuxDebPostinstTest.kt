package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinuxDebPostinstTest {
    private val unpacked: Path = Path.of("unpacked")
    private val rebuilt: Path = Path.of("unpacked.deb")

    @Test
    fun `пересборка сохраняет владельца root через --root-owner-group`() {
        val command = LinuxDebPostinst.repackCommand(unpacked, rebuilt)
        assertEquals("dpkg-deb", command.first())
        assertEquals("--root-owner-group", command[1], "иначе uid/gid сборщика попадёт в data.tar")
        assertEquals("-b", command[2])
        assertEquals(unpacked.toString(), command[3])
        assertEquals(rebuilt.toString(), command[4])
    }

    @Test
    fun `postinst получает setcap с || true для обоих путей ядра`() {
        val script = LinuxDebPostinst.buildPostinst("")
        assertTrue(script.startsWith("#!/bin/sh\n"), script)
        assertTrue(script.contains("# X-BAR: TUN capabilities"))
        assertTrue(script.contains("/opt/x-bar/lib/app/resources/core/xray"))
        assertTrue(script.contains("/opt/x-bar/lib/app/core/xray"))
        assertTrue(script.contains("setcap cap_net_admin,cap_net_raw+ep"))
        assertTrue(script.contains("|| true"), "postinst не должен валить установку")
        assertFalse(script.contains("sh -c"))
    }

    @Test
    fun `вызов xdg-desktop-menu удаляется, чтобы установка не падала`() {
        val existing = "#!/bin/sh\nset -e\ncase \"$1\" in\n  configure)\n    xdg-desktop-menu install /opt/x-bar/lib/x-bar-x-bar.desktop\n    ;;\nesac\nexit 0\n"
        val script = LinuxDebPostinst.buildPostinst(existing)
        assertFalse(script.contains("xdg-desktop-menu install"), script)
        assertTrue(script.contains("exit 0"), script)
    }

    @Test
    fun `повторная правка не дублирует блок`() {
        val once = LinuxDebPostinst.buildPostinst("")
        assertEquals(once, LinuxDebPostinst.buildPostinst(once))
    }

    @Test
    fun `существующий postinst сохраняет shebang и содержимое`() {
        val existing = "#!/bin/bash\necho existing-hook\n"
        val script = LinuxDebPostinst.buildPostinst(existing)
        assertTrue(script.startsWith("#!/bin/bash\n"), script)
        assertTrue(script.contains("echo existing-hook"))
        assertEquals(1, script.lines().count { it == "# X-BAR: TUN capabilities" })
    }

    @Test
    fun `postinst возвращает права 0755 ядру xray`() {
        val script = LinuxDebPostinst.buildPostinst("")
        assertTrue(script.contains("chmod 0755 \"\$core\" || true"), script)
    }

    @Test
    fun `control получает зависимости pkexec и libcap2-bin`() {
        val control = "Package: x-bar\nVersion: 1.1.1\nArchitecture: amd64\nDescription: X-BAR\n"
        val patched = LinuxDebPostinst.buildControl(control)
        assertTrue(patched.contains("Depends: pkexec | policykit-1, libcap2-bin"), patched)
        assertTrue(patched.contains("Architecture: amd64"))
        assertEquals(patched, LinuxDebPostinst.buildControl(patched), "повторная правка не дублирует Depends")
    }

    @Test
    fun `control с существующими Depends дополняется без потери`() {
        val control = "Package: x-bar\nDepends: libgtk-3-0, libcap2-bin\nDescription: X-BAR\n"
        val patched = LinuxDebPostinst.buildControl(control)
        assertTrue(patched.contains("Depends: libgtk-3-0, libcap2-bin, pkexec | policykit-1"), patched)
        assertEquals(1, patched.lines().count { it.startsWith("Depends:") })
        val legacy = LinuxDebPostinst.buildControl("Package: x-bar\nDepends: policykit-1\n")
        assertTrue(legacy.contains("Depends: policykit-1, libcap2-bin"), legacy)
    }

    @Test
    fun `patchDeb распаковывает, правит postinst и собирает с root-owner-group`() {
        val dir = Files.createTempDirectory("deb-postinst")
        val deb = dir.resolve("x-bar_1.1.0_amd64.deb")
        Files.writeString(deb, "old")
        val calls = mutableListOf<List<String>>()
        var postinstDuringRepack = ""
        var menuEntryDuringRepack = ""
        var controlDuringRepack = ""
        var coreModeDuringRepack = ""
        val posix = runCatching { PosixFilePermissions.fromString("rw-r--r--") }.isSuccess &&
            java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

        LinuxDebPostinst.patchDeb(deb, dir) { command ->
            calls += command
            when {
                command[1] == "-R" -> {
                    val out = Path.of(command[3])
                    Files.createDirectories(out.resolve("DEBIAN"))
                    Files.writeString(out.resolve("data"), "payload")
                    Files.writeString(out.resolve("DEBIAN/control"), "Package: x-bar\nVersion: 1.1.1\nDescription: X-BAR\n")
                    val core = out.resolve("opt/x-bar/lib/app/resources/core/xray")
                    Files.createDirectories(core.parent)
                    Files.writeString(core, "xray")
                    if (posix) {
                        Files.setPosixFilePermissions(core, PosixFilePermissions.fromString("rw-r--r--"))
                    }
                    ""
                }
                else -> {
                    postinstDuringRepack = Files.readString(Path.of(command[3]).resolve("DEBIAN/postinst"))
                    menuEntryDuringRepack = Files.readString(Path.of(command[3]).resolve("usr/share/applications/x-bar.desktop"))
                    controlDuringRepack = Files.readString(Path.of(command[3]).resolve("DEBIAN/control"))
                    val core = Path.of(command[3]).resolve("opt/x-bar/lib/app/resources/core/xray")
                    coreModeDuringRepack = runCatching {
                        PosixFilePermissions.toString(Files.getPosixFilePermissions(core))
                    }.getOrDefault("")
                    Files.writeString(Path.of(command[4]), "rebuilt")
                    ""
                }
            }
        }

        assertEquals(2, calls.size)
        assertEquals(listOf("dpkg-deb", "-R"), calls[0].take(2))
        assertTrue(calls[1].contains("--root-owner-group"), calls[1].toString())
        assertTrue(postinstDuringRepack.contains("cap_net_admin,cap_net_raw+ep"))
        assertTrue(menuEntryDuringRepack.contains("Exec=/opt/x-bar/bin/x-bar"), "в deb должен быть ярлык меню")
        assertTrue(controlDuringRepack.contains("Depends: pkexec | policykit-1, libcap2-bin"), controlDuringRepack)
        if (posix) assertEquals("rwxr-xr-x", coreModeDuringRepack, "ядро должно быть исполняемым до упаковки")
        assertEquals("rebuilt", Files.readString(deb))
        assertTrue(Files.list(dir).use { it.toList() }.none { it.fileName.toString().endsWith(".new") })
    }
}
