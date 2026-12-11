package xbar.desktop.data

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Каталоги приложения.
 *  - профиль: %APPDATA%\X-BAR (settings.json, hwid.txt, журналы) — контракт file-formats.md;
 *  - ядро: <каталог приложения>\core (xray.exe и run.json рядом с ним).
 */
object Paths {
    val dataDir: Path = Paths.get(System.getenv("APPDATA") ?: System.getProperty("user.home")).resolve("X-BAR")
    // Профиль порта — отдельный файл: settings.json в том же каталоге принадлежит WPF-версии,
    // и перезапись общего файла уничтожала её настройки (включая ссылку подписки).
    val settingsFile: Path = dataDir.resolve("profile.json")
    /** settings.json прежней WPF-версии: читается только для разовой миграции, никогда не перезаписывается. */
    val legacySettingsFile: Path = dataDir.resolve("settings.json")
    val hwidFile: Path = dataDir.resolve("hwid.txt")
    val instanceFile: Path = dataDir.resolve("instance.json")
    val logsDir: Path = dataDir.resolve("logs")
    val appLog: Path = logsDir.resolve("app.log")
    val xrayLog: Path = dataDir.resolve("xray.log")

    /** Каталог приложения: jpackage.app-path в MSI-сборке, иначе рабочий каталог dev-запуска. */
    val appDir: Path by lazy {
        val packaged = System.getProperty("jpackage.app-path")
        if (packaged != null) Paths.get(packaged).parent ?: Paths.get(".").toAbsolutePath() else Paths.get("").toAbsolutePath()
    }

    /**
     * Ядро: рядом с exe (портативная сборка и dev-запуск) либо в app-content jpackage
     * (MSI раскладывает ресурсы в app/resources).
     */
    val coreDir: Path by lazy {
        val candidates = listOf(
            appDir.resolve("core"),
            appDir.resolve("resources").resolve("core"),
            appDir.resolve("app").resolve("resources").resolve("core"),
        )
        candidates.firstOrNull { Files.isDirectory(it) } ?: candidates.first()
    }
    val xrayExe: Path by lazy { coreDir.resolve("xray.exe") }
    val runJson: Path by lazy { coreDir.resolve("run.json") }

    /** Помощник: скачанные модель и llama.cpp лежат вне сборки (контракт assistant-model.md). */
    val assistantDir: Path = dataDir.resolve("assistant")
    val assistantModelsDir: Path = assistantDir.resolve("models")
    val assistantBinDir: Path = assistantDir.resolve("bin")
    val assistantLog: Path = assistantDir.resolve("llama-server.log")

    /** Скачанные установщики обновлений: переживают перезапуск, чтобы не качать 120 МБ повторно. */
    val updatesDir: Path = dataDir.resolve("updates")

    fun ensureDirs() {
        Files.createDirectories(dataDir)
        Files.createDirectories(logsDir)
    }
}
