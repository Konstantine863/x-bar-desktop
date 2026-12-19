package xbar.desktop.platform

import java.awt.Window
import java.nio.file.Path

/** Семейство ОС: определяется по os.name, не по коду UI. */
enum class OsFamily { WINDOWS, LINUX, UNSUPPORTED }

enum class Arch { X64, ARM64, OTHER }

enum class InstallKind { WINDOWS_MSI, LINUX_DEB, PORTABLE }

/** Права на TUN: готовность, отсутствие (с командой) или невозможность на этой платформе. */
sealed interface TunAccess {
    data object Granted : TunAccess
    data class Missing(val command: List<String>, val reason: String) : TunAccess
    data class Unsupported(val reason: String) : TunAccess
    data class Unknown(val reason: String) : TunAccess
}

data class TunRequestResult(
    val outcome: Outcome,
    val message: String? = null,
    val exitCode: Int? = null,
) {
    enum class Outcome { GRANTED, DENIED, RESTARTING, FAILED }
}

/** Как платформа получает права на TUN: перезапуск приложения (UAC) или выдача capabilities (pkexec). */
enum class TunElevationMode { RESTART_APP, GRANT_CAPABILITIES }

data class ProxyResult(val ok: Boolean, val supported: Boolean, val message: String? = null)
data class OperationResult(val ok: Boolean, val message: String? = null)
data class UpdateLaunchResult(val launched: Boolean, val message: String? = null)

/** Ассет релиза, выбранный платформой под текущий способ установки. */
data class ReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String?,
    val kind: AssetKind,
)

enum class AssetKind { MSI, WINDOWS_ZIP, LINUX_DEB, LINUX_TAR_GZ }
enum class ArchiveKind { ZIP, TAR_GZ }

/** Сборка llama.cpp под ОС: шаблон имени архива и бинарник внутри. */
data class AssistantRuntime(
    val archiveRegex: Regex,
    val binaryName: String,
    val archiveKind: ArchiveKind,
)

/** Установленное приложение для «Прокси для приложений» (Windows). */
data class InstalledApp(val key: String, val label: String, val missing: Boolean = false)

/** Снимок платформы для журнала и тестов (data-model.md, PlatformIdentity). */
data class PlatformIdentity(
    val os: OsFamily,
    val arch: Arch,
    val osLabel: String,
    val appRoot: Path,
    val dataDir: Path,
    val coreDir: Path,
    val coreExecutable: Path,
    val installKind: InstallKind,
)

data class CommandResult(val code: Int, val stdout: String, val stderr: String)

/** Запуск внешней команды: тестовый шов для LinuxPlatform (getcap/gsettings/dpkg). */
fun interface CommandRunner {
    fun run(command: List<String>): CommandResult
}

object ProcessCommandRunner : CommandRunner {
    override fun run(command: List<String>): CommandResult = try {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val code = process.waitFor()
        CommandResult(code, output.trim(), "")
    } catch (e: java.io.IOException) {
        CommandResult(127, "", e.message ?: "команда не найдена")
    } catch (t: Throwable) {
        CommandResult(-1, "", t.javaClass.simpleName + ": " + t.message)
    }
}

/**
 * Единственное место, где код знает про ОС (contracts/platform-contract.md).
 * UI, модель и ядро вызывают только этот интерфейс.
 */
interface Platform {
    val os: OsFamily
    val arch: Arch
    val osLabel: String
    val dataDir: Path
    val appRoot: Path
    val coreExecutable: Path
    val installKind: InstallKind

    fun isElevated(): Boolean
    fun tunAccess(): TunAccess
    fun requestTunAccess(connectTo: String?): TunRequestResult
    fun restartElevated(connectTo: String?)

    /** Способ выдачи прав TUN: UI выбирает текст и кнопку диалога, не проверяя ОС. */
    val tunElevationMode: TunElevationMode
        get() = if (os == OsFamily.WINDOWS) TunElevationMode.RESTART_APP else TunElevationMode.GRANT_CAPABILITIES

    /** «Прокси для приложений» (маршрутизация по процессу) реализован только в Windows. */
    val perAppProxySupported: Boolean
        get() = os == OsFamily.WINDOWS

    val systemProxySupported: Boolean
    fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult
    fun autostartEnabled(): Boolean
    fun setAutostart(enabled: Boolean): OperationResult

    /** Регистрация обработчика xbar:// для текущего пользователя. */
    fun registerUriScheme(): OperationResult = OperationResult(false, "ОС не поддерживается")

    fun applyTitleBar(window: Window, dark: Boolean): Boolean
    fun traySupported(): Boolean
    fun hwid(): String
    fun installedApps(selected: Set<String>): List<InstalledApp>

    fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset?
    fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult
    fun assistantRuntime(): AssistantRuntime

    val identity: PlatformIdentity
        get() = PlatformIdentity(
            os = os,
            arch = arch,
            osLabel = osLabel,
            appRoot = appRoot,
            dataDir = dataDir,
            coreDir = coreExecutable.parent ?: appRoot,
            coreExecutable = coreExecutable,
            installKind = installKind,
        )
}
