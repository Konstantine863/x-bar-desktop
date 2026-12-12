# Data Model: Linux-порт X-BAR

**Feature**: `002-linux-port` | **Date**: 2026-12-12  
**Source**: [spec.md](./spec.md), [research.md](./research.md)

Модель описывает **платформенный слой**, а не новый формат профиля. Пользовательские
данные остаются в существующем `Profile`/`Settings`; новые сущности живут в памяти и не
сериализуются, кроме `update-result.txt` (контракт обновления).

## PlatformIdentity

| Поле | Тип | Инвариант |
|------|-----|-----------|
| `os` | `OsFamily { WINDOWS, LINUX, UNSUPPORTED }` | определяется по `os.name`, не по коду UI |
| `arch` | `Arch { X64, ARM64, OTHER }` | Linux-поддержка только `X64`; иначе TUN/ядро Unsupported |
| `appRoot` | `Path` | Windows — каталог `X-BAR.exe`; Linux — каталог с `bin/` и `lib/` |
| `dataDir` | `Path` | Windows `%APPDATA%\X-BAR`; Linux `${XDG_CONFIG_HOME:-$HOME/.config}/X-BAR`; должен быть записываемым |
| `coreDir` | `Path` | Windows `<appRoot>/resources/core`; Linux `<appRoot>/lib/app/resources/core` (плюс fallback-кандидаты) |
| `coreExecutable` | `Path` | Windows `xray.exe`; Linux `xray`; файл существует и исполняемый на Linux |
| `installKind` | `InstallKind { WINDOWS_MSI, LINUX_DEB, PORTABLE }` | deb определяется по `/opt/x-bar` + `dpkg-query`; иначе portable |
| `osLabel` | `String` | «Windows»/«Linux» для UI и логов |

**Инварианты**:
- `dataDir` не находится внутри каталога установки (кроме portable, где это допустимо
  только для обновлений, но профиль всё равно в XDG).
- `coreExecutable` не запускается, если `arch` неподдерживаемая.
- `installKind` определяет способ обновления; при неопределённости — `PORTABLE`.

## TunAccess (sealed)

| Вариант | Поля | Смысл |
|---------|------|-------|
| `Granted` | — | права есть, TUN можно запускать |
| `Missing` | `command: List<String>`, `reason: String` | прав нет; показать команду/кнопку `pkexec` |
| `Unsupported` | `reason: String` | нет `/dev/net/tun`, не та архитектура, нет xray, либо `xray` user-writable (риск root-эскалации) |
| `Unknown` | `reason: String` | не удалось проверить (`getcap` нет и т.п.) — трактуется как Missing с ручной командой |

**Инвариант**: `useTun` в конфиге = `settings.useTun && tunAccess is Granted`. Отказ
`pkexec` не меняет `settings.useTun` молча; UI показывает ошибку.

## TunRequestResult

| Поле | Тип | Смысл |
|------|-----|-------|
| `outcome` | `Granted / Denied / Restarting / Failed` | результат действия пользователя |
| `message` | `String?` | текст для UI/лога |
| `exitCode` | `Int?` | код `pkexec`/`setcap` (126/127 — отказ/нет агента) |

## TunElevationMode

| Значение | Платформа | Смысл |
|----------|-----------|-------|
| `RESTART_APP` | Windows | UAC перезапускает приложение с правами администратора |
| `GRANT_CAPABILITIES` | Linux | `pkexec setcap cap_net_admin,cap_net_raw+ep` на root-owned `xray`; GUI не запускается от root |

**Инвариант**: UI выбирает текст и кнопку по `Platform.tunElevationMode`, а не по `os`.

## ProxyResult

| Поле | Тип | Смысл |
|------|-----|-------|
| `ok` | `Boolean` | настройка реально применена |
| `supported` | `Boolean` | окружение поддерживает автоматический прокси |
| `message` | `String?` | причина отказа/предупреждение |

**Инвариант**: `ok=true` только после успешного кода команды; `ok=false` не скрывается
UI. Для GNOME/KDE команды идемпотентны; перед изменением сохраняются прежние значения,
выключение — `mode none` / `ProxyType 0` с восстановлением сохранённого. Если X-BAR прокси
не включал (`snapshot == null && !applied && !touched`), выключение не выполняет команд и
не затирает чужой ручной прокси.

## AutostartEntry

| Поле | Тип | Инвариант |
|------|-----|-----------|
| `path` | `Path` | `${XDG_CONFIG_HOME:-$HOME/.config}/autostart/x-bar.desktop` |
| `execPath` | `Path` | абсолютный путь к `bin/x-bar` |
| `args` | `List<String>` | ровно `--tray`; `Main.kt` должен реально обрабатывать этот флаг |
| `enabled` | `Boolean` | наличие файла + `X-GNOME-Autostart-enabled=true` |

**Инвариант**: путь в `Exec` экранирован; пробелы/кириллица не ломают запуск.

## ReleaseAsset / UpdatePackage

| Поле | Тип | Инвариант |
|------|-----|-----------|
| `name` | `String` | соответствует шаблону платформы |
| `url` | `String` | HTTPS GitHub Releases |
| `size` | `Long` | > 0 |
| `sha256` | `String?` | 64 hex; если есть — обязателен к проверке |
| `kind` | `AssetKind { MSI, WINDOWS_ZIP, LINUX_DEB, LINUX_TAR_GZ }` | выбран платформой |
| `version` | `String` | из тега/имени; сравнивается `compareVersionNames` |

**Инвариант**: Windows выбирает только MSI; Linux deb — `x-bar_<v>_amd64.deb`; Linux
portable — `X-BAR-<v>-linux-x64-portable.tar.gz`. Скачивание — `.part` → SHA-256 → rename.

## UpdatePackage

| Поле | Тип | Смысл |
|------|-----|-------|
| `file` | `Path` | скачанный пакет в `updates/` |
| `version` | `String` | ожидаемая версия |
| `kind` | `AssetKind` | способ установки |
| `stagingDir` | `Path?` | временный каталог tar.gz |
| `resultFile` | `Path` | `updates/update-result.txt` |

**Инвариант**: при ошибке `file` может быть удалён, но текущая установка не повреждается;
`resultFile` пишется helper'ом и удаляется после прочтения.

## AssistantRuntime

| Поле | Тип | Инвариант |
|------|-----|-----------|
| `archiveRegex` | `Regex` | Windows `bin-win-cpu-x64\.zip`; Linux `bin-ubuntu-x64\.tar\.gz` |
| `binaryName` | `String` | `llama-server.exe` / `llama-server` |
| `archiveKind` | `ZIP / TAR_GZ` | определяет распаковку |

## PerAppSupport

В коде это флаг `Platform.perAppProxySupported: Boolean`, без отдельного enum.

| Значение | Смысл |
|----------|-------|
| `true` | Windows: текущий каталог `InstalledApps` |
| `false` | Linux v1: секция скрыта с пояснением «весь трафик в туннель»; остальные правила TUN работают |

## Связи

```text
PlatformIdentity 1 ── * TunAccess (по запросу)
PlatformIdentity 1 ── 1 ProxyController
PlatformIdentity 1 ── 1 AutostartController
PlatformIdentity 1 ── 1 UpdateInstaller
PlatformIdentity 1 ── 1 AssistantRuntime
ReleaseAsset 1 ── 1 UpdatePackage ── 1 update-result.txt
```

## Валидация

- `dataDir` и `coreDir` проверяются при старте; ошибка — в лог и UI, без падения.
- `coreExecutable`: `Files.isExecutable` на Linux; иначе `Error` «ядро не найдено».
- `version`: `compareVersionNames`; stale-пакет удаляется, как в текущем Windows-коде.
- `sha256`: несовпадение — установка отменена, файл удалён.
- `update-result.txt`: `ok`/`code`/`version`; неизвестный формат — игнор с логом.
- `.desktop`: `Exec` не содержит неэкранированных `$`/```/`"`; тест на путь с пробелом.
- `getcap`: вывод содержит `cap_net_admin` и `cap_net_raw`; иначе Missing.
