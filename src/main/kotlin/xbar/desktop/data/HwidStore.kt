package xbar.desktop.data

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest

/**
 * HWID по контракту file-formats.md: SHA-256(имя машины | версия Windows | идентификатор установки | "xbar")
 * → 32 hex в верхнем регистре. Хранится в %APPDATA%\X-BAR\hwid.txt, короткий файл пересоздаётся.
 */
object HwidStore {
    @Volatile
    var value: String? = null
        private set

    @Synchronized
    fun load(): String {
        value?.let { return it }
        val existing = runCatching {
            if (Files.exists(Paths.hwidFile)) Files.readString(Paths.hwidFile, StandardCharsets.UTF_8).trim() else ""
        }.getOrDefault("")
        val hwid = if (existing.length >= 16) existing else compute().also { write(it) }
        value = hwid
        return hwid
    }

    private fun write(hwid: String) {
        runCatching {
            Paths.ensureDirs()
            Files.write(Paths.hwidFile, hwid.toByteArray(StandardCharsets.UTF_8))
        }
    }

    private fun compute(): String {
        val machineName = System.getenv("COMPUTERNAME") ?: ""
        val osVersion = System.getProperty("os.version") ?: ""
        val installId = machineGuid() ?: System.getProperty("user.name", "") + machineName
        val raw = machineName + "|" + osVersion + "|" + installId + "|xbar"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { b -> "%02X".format(b) }.take(32)
    }

    /** HKLM\SOFTWARE\Microsoft\Cryptography\MachineGuid через reg.exe (без лишней зависимости). */
    private fun machineGuid(): String? = runCatching {
        val process = ProcessBuilder("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid")
            .redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor()
        Regex("""MachineGuid\s+REG_SZ\s+([0-9a-fA-F-]{36})""").find(text)?.groupValues?.get(1)
    }.getOrNull()
}
