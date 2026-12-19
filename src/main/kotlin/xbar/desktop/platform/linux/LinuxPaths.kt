package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path

/**
 * Пути Linux-сборки (data-model.md, PlatformIdentity):
 *  - dataDir: XDG_CONFIG_HOME (или ~/.config) + /X-BAR; относительный XDG игнорируется;
 *  - appRoot: каталог с bin/ и lib/ (рядом с bin/x-bar);
 *  - ядро: три кандидата (contracts/platform-contract.md), выбор один раз.
 */
class LinuxPaths(
    env: Map<String, String> = System.getenv(),
    appPath: String? = System.getProperty("jpackage.app-path"),
    cwd: Path = Path.of("").toAbsolutePath(),
    userHome: Path = Path.of(System.getProperty("user.home")),
) {
    val home: Path = env["HOME"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: userHome

    // jpackage.app-path может быть симлинком (/usr/bin/x-bar -> /opt/x-bar/bin/x-bar):
    // разрешаем реальный путь, иначе parent.parent даёт /usr вместо /opt/x-bar.
    val appRoot: Path = appPath
        ?.takeIf { it.isNotBlank() }
        ?.let { raw ->
            val path = Path.of(raw)
            // Несуществующий путь (тесты, будущее обновление) оставляем как есть.
            runCatching { path.toRealPath() }.getOrElse { path }
        }
        ?.parent
        ?.parent
        ?: cwd

    // XDG-спецификация: относительный путь в переменной недействителен и игнорируется.
    // Проверяем root, а не isAbsolute: на Windows /tmp/conf тоже корневой, и тесты
    // Linux-путей должны вести себя одинаково на обеих ОС.
    private val xdgConfigHome: Path? = env["XDG_CONFIG_HOME"]
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Path.of(it) }.getOrNull() }
        ?.takeIf { it.root != null }

    val dataDir: Path = (xdgConfigHome ?: home.resolve(".config")).resolve("X-BAR")

    /** Кандидаты расположения ядра: jpackage-раскладка и два fallback из контракта. */
    val candidateCoreDirs: List<Path> = listOf(
        appRoot.resolve("lib").resolve("app").resolve("resources").resolve("core"),
        appRoot.resolve("lib").resolve("app").resolve("core"),
        appRoot.resolve("resources").resolve("core"),
    )

    private val coreFiles: List<Path> = candidateCoreDirs
        .map { it.resolve(CORE_NAME) }
        .filter { Files.isRegularFile(it) }

    /** Исполняемый кандидат важнее неисполняемого; выбор фиксируется при создании. */
    val coreExecutable: Path =
        coreFiles.firstOrNull { Files.isExecutable(it) }
            ?: coreFiles.firstOrNull()
            ?: candidateCoreDirs.first().resolve(CORE_NAME)

    val coreDir: Path = coreExecutable.parent ?: appRoot

    /** XDG_CONFIG_HOME/autostart (или ~/.config/autostart): файл автозапуска (AutostartEntry в data-model.md). */
    val autostartDir: Path = (xdgConfigHome ?: home.resolve(".config")).resolve("autostart")

    private val xdgDataHome: Path? = env["XDG_DATA_HOME"]
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { Path.of(it) }.getOrNull() }
        ?.takeIf { it.root != null }

    /** Пользовательские .desktop-файлы (обработчик xbar://). */
    val applicationsDir: Path = (xdgDataHome ?: home.resolve(".local").resolve("share")).resolve("applications")

    /** XDG-настройки ассоциаций MIME (fallback, если xdg-mime недоступен). */
    val mimeAppsFile: Path = (xdgConfigHome ?: home.resolve(".config")).resolve("mimeapps.list")

    private companion object {
        const val CORE_NAME = "xray"
    }
}
