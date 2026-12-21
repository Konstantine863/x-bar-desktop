package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.InstanceLock
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T026 / FR-012: блокировка единственного экземпляра живёт в XDG-каталоге данных
 * (dataDir/instance.json), а не в домашнем каталоге рядом с профилем.
 */
class InstanceLockLinuxTest {

    private fun useDataDir(block: (Path) -> Unit) {
        val dataDir = Files.createTempDirectory("xbar-instance-lock")
        Platforms.overrideForTests(FakePlatform(dataDir = dataDir))
        try {
            block(dataDir)
        } finally {
            InstanceLock.release()
            Platforms.resetForTests()
        }
    }

    @Test
    fun acquiresLockInXdgDataDirAndReleasesIt() = useDataDir { dataDir ->
        val instanceFile = dataDir.resolve("instance.json")
        assertTrue(InstanceLock.acquire())
        assertTrue(Files.isRegularFile(instanceFile), instanceFile.toString())
        // Windows блокирует чтение залоченного байтового диапазона (mandatory lock):
        // содержимое сверяем там, где ОС это позволяет; главное — файл в XDG-каталоге.
        val content = runCatching { Files.readString(instanceFile) }.getOrNull()
        if (content != null) {
            assertEquals(ProcessHandle.current().pid().toString(), content.trim())
        }

        InstanceLock.release()
        assertFalse(Files.exists(instanceFile), "после release файл блокировки удаляется")

        assertTrue(InstanceLock.acquire(), "повторный запуск после release должен работать")
    }

    @Test
    fun livePidFromPreviousRunBlocksSecondInstance() = useDataDir { dataDir ->
        val parent = ProcessHandle.current().parent().orElse(null) ?: return@useDataDir
        val instanceFile = dataDir.resolve("instance.json")
        Files.writeString(instanceFile, parent.pid().toString())

        assertFalse(
            InstanceLock.acquire(),
            "живой PID " + parent.pid() + " из instance.json должен блокировать второй экземпляр",
        )
    }

    @Test
    fun releaseWithoutOwnedLockKeepsNewInstanceFile() = useDataDir { dataDir ->
        val instanceFile = dataDir.resolve("instance.json")
        InstanceLock.release()
        Files.writeString(instanceFile, "999999")
        InstanceLock.release()
        assertTrue(Files.exists(instanceFile), "release без своей блокировки не должен удалять файл нового экземпляра")
    }
}
