package xbar.desktop.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import xbar.desktop.platform.linux.LinuxPlatform
import xbar.desktop.platform.windows.WindowsPlatform

/** T063: сборка llama.cpp под ОС — имя архива и бинарник внутри. */
class AssistantRuntimeTest {

    @Test
    fun windowsRuntimeUsesZipAndExe() {
        val runtime = WindowsPlatform().assistantRuntime()
        assertTrue(runtime.archiveRegex.containsMatchIn("llama-b4600-bin-win-cpu-x64.zip"), runtime.archiveRegex.pattern)
        assertEquals("llama-server.exe", runtime.binaryName)
        assertEquals(ArchiveKind.ZIP, runtime.archiveKind)
    }

    @Test
    fun linuxRuntimeUsesTarGzAndBareBinary() {
        val runtime = LinuxPlatform().assistantRuntime()
        assertTrue(runtime.archiveRegex.containsMatchIn("llama-b4600-bin-ubuntu-x64.tar.gz"), runtime.archiveRegex.pattern)
        assertEquals("llama-server", runtime.binaryName)
        assertEquals(ArchiveKind.TAR_GZ, runtime.archiveKind)
    }
}
