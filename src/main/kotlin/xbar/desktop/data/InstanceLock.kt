package xbar.desktop.data

import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.file.Files

/** Один экземпляр приложения: второй запуск видит занятый файл и завершается. */
object InstanceLock {

    private var file: RandomAccessFile? = null
    private var lock: FileLock? = null

    @Synchronized
    fun acquire(): Boolean {
        if (lock?.isValid == true) return true
        if (otherInstanceRunning()) {
            AppLog.w("Instance", "Уже запущен другой экземпляр — этот завершается")
            return false
        }
        return runCatching {
            Paths.ensureDirs()
            val handle = RandomAccessFile(Paths.instanceFile.toFile(), "rw")
            val acquired = handle.channel.tryLock()
            if (acquired == null) {
                handle.close()
                false
            } else {
                file = handle
                lock = acquired
                handle.setLength(0)
                handle.writeBytes(ProcessHandle.current().pid().toString())
                true
            }
        }.getOrElse {
            AppLog.w("Instance", "Не удалось взять блокировку: " + it.message)
            // Файл занят живым экземпляром — выходим; иначе работаем без блокировки.
            !otherInstanceRunning()
        }
    }

    /** В файле блокировки записан PID прошлого запуска: если он жив, второй экземпляр не нужен. */
    private fun otherInstanceRunning(): Boolean {
        val pid = runCatching { Paths.instanceFile.toFile().readText().trim().toLong() }.getOrNull() ?: return false
        if (pid == ProcessHandle.current().pid()) return false
        return ProcessHandle.of(pid).map { it.isAlive }.orElse(false)
    }

    @Synchronized
    fun release() {
        // Файл принадлежит этому процессу, только пока у него есть действующая блокировка:
        // после release в restartElevated старый экземпляр не должен удалять файл нового.
        val owned = lock?.isValid == true
        runCatching { lock?.release() }
        runCatching { file?.close() }
        lock = null
        file = null
        if (!owned) return
        val path = Paths.instanceFile
        val ours = runCatching { Files.readString(path).trim() }.getOrNull() == ProcessHandle.current().pid().toString()
        if (ours) runCatching { Files.deleteIfExists(path) }
    }
}
