package xbar.desktop.platform.linux

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinuxSetcapCommandTest {
    private val core: Path = Path.of("/opt/x-bar/lib/app/resources/core/xray")

    @Test
    fun `setcap вызывается через pkexec с отдельными аргументами`() {
        assertEquals(
            listOf(
                "/usr/bin/pkexec",
                "/usr/sbin/setcap",
                "cap_net_admin,cap_net_raw+ep",
                core.toString(),
            ),
            linuxSetcapCommand(core),
        )
    }

    @Test
    fun `нет оболочки, операторов и объединения аргументов`() {
        val command = linuxSetcapCommand(core)
        assertFalse(command.any { it == "sh" || it == "-c" || it == "bash" }, command.toString())
        assertFalse(command.any { it.contains(";") || it.contains("&&") || it.contains("|") }, command.toString())
        // Путь ядра — один аргумент, а не часть строки команды.
        assertEquals(4, command.size)
        assertTrue(command.last() == core.toString())
    }

    @Test
    fun `capabilities ровно те, что нужны TUN`() {
        assertEquals("cap_net_admin,cap_net_raw+ep", LINUX_TUN_CAPABILITIES)
    }

    @Test
    fun `путь другого ядра подставляется целиком`() {
        val other = Path.of("/opt/x-bar/lib/app/core/xray")
        assertEquals(other.toString(), linuxSetcapCommand(other).last())
    }
}
