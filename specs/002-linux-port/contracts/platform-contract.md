# Contract: Platform

**Feature**: `002-linux-port` | **Date**: 2026-12-12  
**Consumers**: `AppModel`, `MainKt`, `XrayRunner`, `UpdateService`, UI-экраны

Платформенный слой — **единственное** место, где код знает про ОС. UI, модель и ядро
вызывают `Platform`; прямые `if (isWindows)`, `System.getProperty("os.name")`,
`%APPDATA%`, `powershell`, `gsettings` в них запрещены (кроме `Platforms`).

## Kotlin surface

```kotlin
package xbar.desktop.platform

interface Platform {
    val os: OsFamily                 // WINDOWS, LINUX, UNSUPPORTED
    val arch: Arch                   // X64, ARM64, OTHER
    val osLabel: String              // "Windows", "Linux"
    val dataDir: Path                // профиль, логи, updates, lock
    val appRoot: Path                // каталог установки (bin/lib/…)
    val coreExecutable: Path         // xray.exe / xray
    val installKind: InstallKind     // WINDOWS_MSI, LINUX_DEB, PORTABLE

    fun isElevated(): Boolean
    fun tunAccess(): TunAccess
    fun requestTunAccess(connectTo: String?): TunRequestResult
    fun restartElevated(connectTo: String?)

    val tunElevationMode: TunElevationMode // RESTART_APP (UAC) или GRANT_CAPABILITIES (pkexec)
    val perAppProxySupported: Boolean     // маршрутизация по процессу — только Windows

    val systemProxySupported: Boolean
    fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult
    fun autostartEnabled(): Boolean
    fun setAutostart(enabled: Boolean): OperationResult

    fun applyTitleBar(window: Window, dark: Boolean): Boolean
    fun traySupported(): Boolean
    fun hwid(): String
    fun installedApps(selected: Set<String>): List<InstalledApp>

    fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset?
    fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult
    fun assistantRuntime(): AssistantRuntime

    val identity: PlatformIdentity      // снимок для журнала; coreDir = coreExecutable.parent
}
```

`Platforms.current` выбирает реализацию по `os.name` один раз; `Platforms.overrideForTests(p)`
подменяет её в тестах и сбрасывается после. Реализации: `WindowsPlatform` (делегирует в
`xbar.desktop.win.*`) и `LinuxPlatform` (пакет `platform.linux`).

## Типы

```kotlin
enum class OsFamily { WINDOWS, LINUX, UNSUPPORTED }
enum class Arch { X64, ARM64, OTHER }
enum class InstallKind { WINDOWS_MSI, LINUX_DEB, PORTABLE }
enum class TunElevationMode { RESTART_APP, GRANT_CAPABILITIES }

sealed interface TunAccess {
    data object Granted : TunAccess
    data class Missing(val command: List<String>, val reason: String) : TunAccess
    data class Unsupported(val reason: String) : TunAccess
    data class Unknown(val reason: String) : TunAccess
}

data class TunRequestResult(
    val outcome: Outcome,            // GRANTED, DENIED, RESTARTING, FAILED
    val message: String? = null,
    val exitCode: Int? = null
) { enum class Outcome { GRANTED, DENIED, RESTARTING, FAILED } }

data class ProxyResult(val ok: Boolean, val supported: Boolean, val message: String? = null)
data class OperationResult(val ok: Boolean, val message: String? = null)
data class UpdateLaunchResult(val launched: Boolean, val message: String? = null)

data class ReleaseAsset(
    val name: String, val url: String, val size: Long,
    val sha256: String?, val kind: AssetKind
)
enum class AssetKind { MSI, WINDOWS_ZIP, LINUX_DEB, LINUX_TAR_GZ }

data class AssistantRuntime(
    val archiveRegex: Regex, val binaryName: String, val archiveKind: ArchiveKind
)
```

`InstalledApp` и `ReleaseAsset` переиспользуют существующие типы, где возможно; иначе
минимальные неизменяемые data-классы без логики.

## Поведение по методам

| Метод | Windows | Linux |
|-------|---------|-------|
| `dataDir` | `%APPDATA%\X-BAR` | `${XDG_CONFIG_HOME:-$HOME/.config}/X-BAR` |
| `appRoot` | каталог `X-BAR.exe` | каталог с `bin/x-bar` |
| `coreExecutable` | `appRoot/resources/core/xray.exe` | `appRoot/lib/app/resources/core/xray` + fallback `appRoot/lib/app/core/xray`, `appRoot/resources/core/xray` |
| `isElevated` | `Admin.isElevated` | `ProcessHandle.current().info().user` == "root" (не единственная проверка TUN) |
| `tunElevationMode` | `RESTART_APP` (UAC) | `GRANT_CAPABILITIES` (pkexec setcap) |
| `perAppProxySupported` | `true` | `false` (Linux — весь трафик в туннель) |
| `tunAccess` | `Granted` если elevated, иначе `Missing` (UAC) | `getcap` xray: оба cap → Granted; нет `/dev/net/tun` → Unsupported; core не root-owned/writable → Unsupported (риск escalation); иначе Missing(command=pkexec setcap) |
| `requestTunAccess` | `Admin.restartElevated` → `RESTARTING` | `ProcessBuilder(pkexec, setcap, …)`; код 0 → Granted, 126/127 → Denied |
| `restartElevated` | `Admin.restartElevated` | `pkexec` перезапуск GUI запрещён; для TUN — только setcap, не root GUI |
| `setSystemProxy` | реестр HKCU + wininet | GNOME `gsettings` / KDE `kwriteconfig5/6` + dbus-send; сохранять/восстанавливать прежние значения; иначе `supported=false` |
| `setAutostart` | реестр Run | `~/.config/autostart/x-bar.desktop` |
| `applyTitleBar` | DWM attrs 20/19 | no-op, `false` |
| `traySupported` | `SystemTray.isSupported` | `SystemTray.isSupported` (best-effort; Wayland может быть false) |
| `hwid` | существующий `HwidStore` | `/etc/machine-id` + hostname + `os-release`; SHA-256, не логировать сырой id |
| `installedApps` | `InstalledApps.catalog` | пустой список; `PerAppSupport.Unsupported` |
| `chooseUpdateAsset` | MSI; fallback Windows zip только для portable | deb для `LINUX_DEB`; tar.gz для `PORTABLE` |
| `installUpdate` | существующий PowerShell helper | `LinuxUpdateInstaller`: `install-update.sh` + `pkexec dpkg` или tar |
| `assistantRuntime` | `llama-*-bin-win-cpu-x64.zip`, `llama-server.exe` | `llama-*-bin-ubuntu-x64.tar.gz`, `llama-server` |

## Инварианты

1. `coreExecutable` существует и (Linux) исполняемый; иначе `AppModel` показывает
   `Error`, а не запускает `ProcessBuilder`.
2. `useTun` = `settings.useTun && tunAccess() is Granted`. Отказ `pkexec` не меняет
   `settings.useTun` и не запускает TUN.
3. `setSystemProxy(true)` возвращает `ok=true` только если команда завершилась кодом 0;
   при `ok=false` UI показывает `message`.
4. Linux GUI не запускается от root: `MainKt` проверяет `isElevated()` и завершает с
   сообщением (кроме `--smoke-test`).
5. Все методы, кроме `dataDir`/`appRoot`/`os`, могут блокировать; модель вызывает их из
   `Dispatchers.IO`, UI — через `withContext`, не на EDT.
6. Секреты (URL подписки, UUID, ключи) не попадают в `message`/лог; `AppLog` маскирует.

## Тестовый шов

- `Platforms.overrideForTests(FakePlatform())`; `FakePlatform` в
  `src/test/kotlin/xbar/desktop/platform/FakePlatform.kt`.
- `LinuxPlatform` принимает `CommandRunner` (интерфейс `run(command: List<String>): CommandResult`)
  и `FileSystemProbe`, чтобы тестировать `gsettings`/`getcap`/`tar` без Linux.
- `WindowsPlatform` не тестируется на Linux; его вызовы остаются тонкими делегатами.

## Ошибки

```kotlin
data class CommandResult(val code: Int, val stdout: String, val stderr: String)
```

- `Missing`/`Unknown` содержат готовую команду для показа пользователю.
- `pkexec` 126 — отмена/нет агента; 127 — команда не найдена. Оба → `DENIED` с текстом.
- `getcap` отсутствует → `Unknown("getcap не найден")`; UI предлагает ручную команду.
- `gsettings`/`kwriteconfig` отсутствуют → `ProxyResult(ok=false, supported=false, message=…)`.
