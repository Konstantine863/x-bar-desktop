package xbar.desktop.platform.windows

import java.awt.Window
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import xbar.desktop.core.buildUpdateHelperScript
import xbar.desktop.core.portableTargetDir
import xbar.desktop.data.AppLog
import xbar.desktop.data.HwidStore
import xbar.desktop.platform.Arch
import xbar.desktop.platform.ArchiveKind
import xbar.desktop.platform.AssetKind
import xbar.desktop.platform.AssistantRuntime
import xbar.desktop.platform.InstallKind
import xbar.desktop.platform.InstalledApp
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.OperationResult
import xbar.desktop.platform.Platform
import xbar.desktop.platform.ProxyResult
import xbar.desktop.platform.ReleaseAsset
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult
import xbar.desktop.platform.UpdateLaunchResult
import xbar.desktop.win.Admin
import xbar.desktop.win.Autostart
import xbar.desktop.win.InstalledApps
import xbar.desktop.win.SystemProxy
import xbar.desktop.win.TitleBar

/**
 * Windows-реализация Platform: только тонкие делегаты в xbar.desktop.win.*.
 * Своё здесь — вычисление путей (без data.Paths, чтобы не было цикла инициализации).
 */
class WindowsPlatform(installKindOverride: InstallKind? = null) : Platform {

    override val os: OsFamily = OsFamily.WINDOWS
    override val arch: Arch = Arch.X64
    override val osLabel: String = "Windows"

    override val dataDir: Path =
        Path.of(System.getenv("APPDATA") ?: System.getProperty("user.home")).resolve("X-BAR")

    override val appRoot: Path =
        System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { Path.of(it).parent }
            ?: Path.of("").toAbsolutePath()

    private val core: Pair<Path, Path> = detectCore(appRoot)
    override val coreExecutable: Path = core.first

    override val installKind: InstallKind = installKindOverride ?: detectInstallKind()

    override fun isElevated(): Boolean = runCatching { Admin.isElevated }.getOrDefault(false)

    override fun tunAccess(): TunAccess =
        if (isElevated()) {
            TunAccess.Granted
        } else {
            TunAccess.Missing(emptyList(), "Требуются права администратора (UAC)")
        }

    override fun requestTunAccess(connectTo: String?): TunRequestResult = try {
        if (Admin.restartElevated(connectTo)) {
            TunRequestResult(TunRequestResult.Outcome.RESTARTING)
        } else {
            TunRequestResult(
                TunRequestResult.Outcome.DENIED,
                "Запуск с правами администратора отменён",
            )
        }
    } catch (t: Throwable) {
        AppLog.e(TAG, "Перезапуск с UAC не удался", t)
        TunRequestResult(TunRequestResult.Outcome.FAILED, t.message)
    }

    override fun restartElevated(connectTo: String?) {
        runCatching { Admin.restartElevated(connectTo) }
            .onFailure { AppLog.e(TAG, "Перезапуск с UAC не удался", it) }
    }

    override val systemProxySupported: Boolean = true

    override fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult = try {
        if (enabled) SystemProxy.enable(host, port) else SystemProxy.disable()
        ProxyResult(true, true)
    } catch (t: Throwable) {
        ProxyResult(false, true, t.message ?: "Системный прокси не изменён")
    }

    override fun autostartEnabled(): Boolean =
        runCatching { Autostart.isEnabled() }.getOrDefault(false)

    override fun setAutostart(enabled: Boolean): OperationResult = try {
        Autostart.setEnabled(enabled)
        OperationResult(true)
    } catch (t: Throwable) {
        OperationResult(false, t.message ?: "Автозапуск не изменён")
    }

    override fun registerUriScheme(): OperationResult {
        val exe = Autostart.appExecutable()
            ?: return OperationResult(false, "Схема xbar:// не зарегистрирована: запуск не из X-BAR.exe")
        return if (WindowsUriScheme.register(exe)) {
            AppLog.i(TAG, "Схема xbar:// зарегистрирована: $exe")
            OperationResult(true)
        } else {
            OperationResult(false, "Схема xbar:// не зарегистрирована в реестре")
        }
    }

    override fun applyTitleBar(window: Window, dark: Boolean): Boolean =
        runCatching { TitleBar.applyDarkMode(window, dark) }.getOrDefault(false)

    override fun traySupported(): Boolean =
        runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false)

    override fun hwid(): String = runCatching { HwidStore.value ?: HwidStore.load() }.getOrDefault("")

    override fun installedApps(selected: Set<String>): List<InstalledApp> = runCatching {
        runBlocking { InstalledApps.catalog(selected) }.map { InstalledApp(it.key, it.label, it.missing) }
    }.getOrDefault(emptyList())

    override fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset? {
        val https = assets.filter { it.url.startsWith("https://") }
        return when (installKind) {
            InstallKind.PORTABLE ->
                https.firstOrNull { it.kind == AssetKind.MSI }
                    ?: https.firstOrNull { it.kind == AssetKind.WINDOWS_ZIP }
            else -> https.firstOrNull { it.kind == AssetKind.MSI }
        }
    }

    override fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult {
        val packageFile = file.toAbsolutePath()
        if (exePath == null) {
            // Портативная сборка: установщик откроется отдельным окном, X-BAR продолжит работу.
            return try {
                ProcessBuilder("msiexec.exe", "/i", packageFile.toString()).start()
                UpdateLaunchResult(true, "Открыт установщик MSI — завершите установку в его окне")
            } catch (t: Throwable) {
                AppLog.e(TAG, "Установщик MSI не запущен", t)
                UpdateLaunchResult(false, t.message ?: "Не удалось запустить установщик")
            }
        }
        return try {
            val updates = dataDir.resolve("updates")
            val script = updates.resolve("install-update.ps1")
            val result = updates.resolve("update-result.txt")
            Files.createDirectories(updates)
            val exe = exePath.toAbsolutePath().toString()
            val text = buildUpdateHelperScript(
                pid = ProcessHandle.current().pid(),
                msiPath = packageFile.toString(),
                exePath = exe,
                version = version,
                resultPath = result.toString(),
                portableTarget = portableTargetDir(exe),
            )
            // BOM обязателен: PowerShell 5.1 иначе читает кириллицу в пути как ANSI.
            Files.writeString(script, "\uFEFF" + text, StandardCharsets.UTF_8)
            Files.deleteIfExists(result)
            ProcessBuilder(
                "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-File", script.toString(),
            )
                .redirectErrorStream(true)
                .redirectOutput(updates.resolve("install-update.log").toFile())
                .start()
            AppLog.i(TAG, "Помощник установки запущен: " + packageFile.fileName)
            UpdateLaunchResult(true)
        } catch (t: Throwable) {
            AppLog.e(TAG, "Помощник установки не запущен", t)
            UpdateLaunchResult(false, t.message ?: "Не удалось запустить установщик")
        }
    }

    override fun assistantRuntime(): AssistantRuntime =
        AssistantRuntime(Regex("bin-win-cpu-x64\\.zip$"), "llama-server.exe", ArchiveKind.ZIP)

    private fun detectInstallKind(): InstallKind {
        val programFiles = System.getenv("ProgramFiles").orEmpty()
        if (programFiles.isBlank()) return InstallKind.PORTABLE
        val installed = Path.of(programFiles, "X-BAR").toAbsolutePath().normalize().toString()
        val current = appRoot.toAbsolutePath().normalize().toString()
        return if (current.equals(installed, ignoreCase = true)) InstallKind.WINDOWS_MSI else InstallKind.PORTABLE
    }

    private companion object {
        const val TAG = "PlatformWin"
    }
}

/**
 * Каталог ядра Windows и путь к xray.exe.
 * После разделения core на common/windows в dev-запуске бинарник лежит в core/windows,
 * поэтому пустой core/ (в нём теперь только geo-ассеты) не должен выигрывать у него:
 * кандидат принимается, только если в нём реально есть xray.exe.
 * Упакованные раскладки (resources/core, app/resources/core) сохранены как есть.
 */
internal fun detectCore(appRoot: Path): Pair<Path, Path> {
    val candidates = listOf(
        appRoot.resolve("core").resolve("windows"),
        appRoot.resolve("core"),
        appRoot.resolve("resources").resolve("windows").resolve("core"),
        appRoot.resolve("resources").resolve("core"),
        appRoot.resolve("app").resolve("resources").resolve("windows").resolve("core"),
        appRoot.resolve("app").resolve("resources").resolve("core"),
    )
    val dir = candidates.firstOrNull { Files.isRegularFile(it.resolve("xray.exe")) } ?: candidates.first()
    return dir.resolve("xray.exe") to dir
}
