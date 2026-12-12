package xbar.desktop.data

import java.nio.file.Files
import java.nio.file.Path
import xbar.desktop.platform.Platforms

/**
 * Каталоги приложения из Platform (data-model.md):
 *  - Linux: XDG_CONFIG_HOME (или ~/.config)/X-BAR и каталог с bin/;
 *  - Windows: %APPDATA%\X-BAR и каталог X-BAR.exe.
 * Все свойства — get(): подмена Platforms.overrideForTests должна менять пути сразу.
 */
object Paths {
    val dataDir: Path get() = Platforms.current.dataDir

    // Профиль порта — отдельный файл: settings.json в том же каталоге принадлежит WPF-версии,
    // и перезапись общего файла уничтожала её настройки (включая ссылку подписки).
    val settingsFile: Path get() = dataDir.resolve("profile.json")
    /** settings.json прежней WPF-версии: читается только для разовой миграции, никогда не перезаписывается. */
    val legacySettingsFile: Path get() = dataDir.resolve("settings.json")
    val hwidFile: Path get() = dataDir.resolve("hwid.txt")
    val instanceFile: Path get() = dataDir.resolve("instance.json")
    val logsDir: Path get() = dataDir.resolve("logs")
    val appLog: Path get() = logsDir.resolve("app.log")
    val xrayLog: Path get() = dataDir.resolve("xray.log")

    /** Каталог приложения: каталог X-BAR.exe (Windows) или каталог с bin/ (Linux). */
    val appDir: Path get() = Platforms.current.appRoot

    /** Каталог ядра — рядом с исполняемым файлом ядра (coreExecutable). */
    val coreDir: Path get() = Platforms.current.coreExecutable.parent ?: Platforms.current.appRoot
    val xrayExe: Path get() = Platforms.current.coreExecutable
    /** Конфиг ядра — в пользовательском каталоге: каталог приложения (deb: /opt/x-bar/...) root-owned. */
    val runJson: Path get() = dataDir.resolve("run.json")

    /** Помощник: скачанные модель и llama.cpp лежат вне сборки (контракт assistant-model.md). */
    val assistantDir: Path get() = dataDir.resolve("assistant")
    val assistantModelsDir: Path get() = assistantDir.resolve("models")
    val assistantBinDir: Path get() = assistantDir.resolve("bin")
    val assistantLog: Path get() = assistantDir.resolve("llama-server.log")

    /** Скачанные установщики обновлений: переживают перезапуск, чтобы не качать 120 МБ повторно. */
    val updatesDir: Path get() = dataDir.resolve("updates")

    fun ensureDirs() {
        Files.createDirectories(dataDir)
        Files.createDirectories(logsDir)
    }
}
