# Implementation Plan: Linux-порт X-BAR

**Branch**: `002-linux-port` | **Date**: 2026-12-12 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/002-linux-port/spec.md`

## Summary

Добавить Linux x86_64 как вторую целевую платформу X-BAR, не создавая второе приложение:
один Kotlin/Compose UI, один Gradle-модуль, общий профиль и общая версия. Платформенные
различия (пути XDG, xray/xray.exe, TUN через capabilities, системный прокси GNOME/KDE,
автозапуск `.desktop`, трей, HWID, обновления deb/tar.gz, llama.cpp) изолируются в
`xbar.desktop.platform`; UI и модель вызывают только фасад. Windows-поведение и MSI-обновление
сохраняются. Один тег `v1.1.0` публикует MSI + Windows zip + Linux deb + Linux tar.gz и общий
`SHA256SUMS.txt`; обе платформы обновляются из одного GitHub Release.

## Technical Context

**Language/Version**: Kotlin 2.1.21, JVM 21 (Gradle toolchain), Compose Multiplatform Desktop
1.7.3.

**Primary Dependencies**: существующие — Compose Desktop (currentOs, material3,
materialIconsExtended), kotlinx-serialization-json 1.8.1, kotlinx-coroutines-swing 1.8.0,
JNA 5.14.0 + jna-platform. Новых runtime-зависимостей нет: Linux-операции выполняются через
`ProcessBuilder` (`pkexec`, `setcap`, `getcap`, `gsettings`, `kwriteconfig5/6`, `dbus-send`,
`dpkg`, `tar`) и стандартный JDK.

**Storage**: JSON-профиль `profile.json`, логи `logs/app.log`, `updates/`, lock-файл.
Windows — `%APPDATA%\\X-BAR`; Linux — `${XDG_CONFIG_HOME:-$HOME/.config}/X-BAR`.

**Testing**: JUnit 5.11.3, Compose UI test, unit-тесты платформенного слоя с fake-`Platform`
и fake-командами; Linux UI/smoke — под `xvfb-run`. Живые проверки TUN/system proxy — на
Ubuntu VM.

**Target Platform**: Windows 10/11 x64; Linux x86_64, Ubuntu 22.04/24.04 и Debian 12
(glibc 2.35+). X11 и Wayland (Wayland — best-effort для трея).

**Project Type**: desktop-приложение (single Gradle module).

**Performance Goals**: холодный старт ≤ 3 с на SSD; подключение к узлу ≤ 5 с при доступной
сети; UI не блокируется сетевыми/платформенными операциями; обновление не теряет профиль.

**Constraints**: GUI никогда не работает под root; TUN — только capabilities по явному
действию; никаких Windows DLL/реестра на Linux; пакет Linux не содержит `xray.exe`/
`wintun.dll`, пакет Windows — Linux-`xray`; один тег/версия; SHA-256 для обновлений;
секреты не логируются; glibc-совместимость с Ubuntu 22.04.

**Scale/Scope**: одна подписка, до ~500 узлов, 6 экранов; две платформы, два формата
пакетов на каждой; ~10 платформенных операций.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Принцип | Проверка | Статус |
|---------|----------|--------|
| I. Одна подписка — один провайдер | Порт не добавляет провайдеров, списков и импорта; профиль и парсер не меняются | PASS |
| II. Состояние туннеля — правда | TUN/proxy статусы берутся из реального процесса xray и проверки прав; моки не добавляются | PASS |
| III. Кроссплатформенный нативный стек | Один Kotlin/Compose UI; различия ОС только в `platform`; без WPF/Android | PASS |
| IV. Повышение прав только с согласия | Linux — `pkexec setcap` из действия пользователя; GUI не root; отказ polkit не подменяется | PASS |
| V. Настройки — данные | Профиль в XDG; пути и платформенные флаги не хардкодятся в UI | PASS |
| VI. Один код — две платформы, один релиз | Общий тег/версия; релиз только после обеих сборок; артефакты обеих ОС | PASS |

Нарушений нет; Complexity Tracking пуст. Повторная проверка после Phase 1: платформенный
слой не раздваивает UI, per-app на Linux явно ограничен, релизный контракт общий — PASS.

## Project Structure

### Documentation (this feature)

```text
specs/002-linux-port/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── platform-contract.md
│   ├── release-assets.md
│   └── update-helper.md
└── tasks.md
```

### Source Code (repository root)

```text
src/main/kotlin/xbar/desktop/
├── Main.kt                         # args, --smoke-test, root guard, platform tray/title
├── platform/
│   ├── Platform.kt                 # interface + типы TunAccess/ProxyResult/UpdateKind
│   ├── Platforms.kt                # detect/current/overrideForTests
│   ├── WindowsPlatform.kt          # адаптер к xbar.desktop.win.*
│   └── linux/
│       ├── LinuxPlatform.kt
│       ├── LinuxPaths.kt           # XDG, app-root, core/xray, install kind
│       ├── LinuxTunAccess.kt       # getcap/setcap/pkexec
│       ├── LinuxSystemProxy.kt     # gsettings/kwriteconfig
│       ├── LinuxAutostart.kt       # .desktop
│       ├── LinuxUpdateInstaller.kt # tar.gz/deb helper
│       └── LinuxInstalledApps.kt   # Unsupported в v1
├── win/                            # существующие Windows-реализации (без переноса логики в UI)
├── core/                           # XrayRunner/XrayConfig/UpdateService/AssistantModel
├── data/                           # Paths/ProfileStore/AppLog/HwidStore/InstanceLock
├── model/                          # AppModel
└── ui/                             # Compose-экраны, Strings, тема

core/
├── common/                         # geoip.dat, geosite.dat, LICENSE
├── windows/                        # xray.exe, wintun.dll, LICENSE-Wintun, .cmd/.ps1/.vbs
└── linux/                          # xray (v26.11.9, x86_64) + LICENSE

src/main/resources/
├── icon.ico                        # Windows
└── icon.png                        # Linux (256x256)

src/test/kotlin/xbar/desktop/
├── platform/
│   ├── PlatformDetectionTest.kt
│   ├── LinuxPathsTest.kt
│   ├── LinuxSystemProxyTest.kt
│   ├── LinuxAutostartTest.kt
│   ├── LinuxTunAccessTest.kt
│   ├── LinuxUpdateInstallerTest.kt
│   └── ReleaseAssetSelectionTest.kt
├── core/
│   ├── XrayConfigHttpInboundTest.kt
│   └── AssistantRuntimeTest.kt
└── ui/AppUiTest.kt                 # существующие 6 UI-тестов (починить компиляцию)

.github/workflows/
├── ci.yml                          # matrix windows+linux, tests, smoke
└── release.yml                     # один релиз, оба набора артефактов

build.gradle.kts                    # targetFormats по ОС, linux-блок, tar/deb задачи
```

**Structure Decision**: single project. Платформенный фасад — один пакет; Windows-код
остаётся в `win` и вызывается только из `WindowsPlatform`, чтобы не переписывать рабочие
JNA-вызовы. Linux-код не попадает в Windows-сборку по ресурсам, но компилируется всегда
(Java-код общий); платформенные операции не вызываются на чужой ОС.

## Phase 0: Research (summary)

Полные решения и альтернативы — [research.md](./research.md). Ключевое:

1. **Platform facade**: `Platform` + `Platforms.current`, fake для тестов; никаких
   `if (isWindows)` в UI/модели.
2. **XDG**: `${XDG_CONFIG_HOME:-$HOME/.config}/X-BAR`; HWID из `/etc/machine-id`.
3. **Ядро**: `core/linux/xray` v26.11.9 (Xray-linux-64.zip, SHA-256), общие geo-ассеты;
   appResources Compose раскладывает `common` + `windows`/`linux` в `resources/core`.
   Linux core: `<app>/lib/app/resources/core/xray` (fallback `lib/app/core/xray`, `resources/core/xray`), app-root — каталог с `bin`/`lib`.
4. **TUN**: `cap_net_admin,cap_net_raw+ep`; deb postinst или `pkexec setcap`; проверка
   `getcap`; GUI не root; TUN запрещён, если `core/xray` user-writable (portable в `$HOME`)
   — иначе локальная root-эскалация; отказ — прокси-режим + причина.
5. **System proxy**: GNOME `gsettings`, KDE `kwriteconfig5/6` + `dbus-send`; сохранять и
   восстанавливать прежние настройки; иначе явное предупреждение. Общий фикс: при `systemProxy && !useTun` конфиг обязан содержать
   HTTP-inbound (сейчас `httpInbound=false` по умолчанию — прокси смотрит в закрытый порт).
6. **Autostart**: `~/.config/autostart/x-bar.desktop`, `Exec="<abs>" --tray`; `--tray`
   нужно реализовать в `Main.kt` (сейчас аргумент не обрабатывается).
7. **Tray**: AWT best-effort, X11/XWayland; отсутствие в Wayland не ломает приложение.
8. **Updates**: ассет по ОС/типу установки; SHA-256; Linux helper `/bin/sh` для tar.gz,
   `pkexec dpkg -i` для deb; общий `update-result.txt`.
9. **CI**: ubuntu-22.04 + windows-latest; Xvfb; smoke `--smoke-test`; один релиз.
10. **Assistant**: `llama-*-bin-ubuntu-x64.tar.gz`, системный `tar`, `llama-server`.
11. **Per-app**: в v1 Linux недоступен с пояснением (каталог Windows-приложений и
    process-правила xray не проверены); остальные правила работают.
12. **Версия**: `1.1.0`.

## Phase 1: Design

### Платформенный контракт

`Platform` — единственная точка различий:

- идентичность: `os`, `arch`, `osLabel`, `dataDir`, `appRoot`, `coreExecutable`;
- права/TUN: `isElevated()`, `tunAccess()`, `requestTunAccess(connectTo)`,
  `restartElevated(connectTo)`;
- интеграция: `setSystemProxy(enabled, host, port)`, `systemProxySupported`,
  `autostartEnabled()`, `setAutostart(enabled)`, `applyTitleBar(window, dark)`,
  `traySupported()`;
- данные: `hwid()`, `installedApps(selected)`;
- обновления: `updateKind`, `chooseUpdateAsset(assets)`,
  `installUpdate(file, version, exePath)`;
- помощник: `assistantRuntime()` (архив, бинарник, тип распаковки).

Детали — [contracts/platform-contract.md](./contracts/platform-contract.md).

### Поток подключения

`AppModel.connectInternal`:
1. `settings.useTun && !platform.tunAccess().usable` → `Error` с точной причиной;
2. `useTun = settings.useTun && platform.tunAccess().usable`;
3. `XrayConfig.buildConfig(..., useTun, ensureHttpInbound = settings.systemProxy && !useTun)`;
4. `XrayRunner.start(config)` с `platform.coreExecutable`;
5. `platform.setSystemProxy(true, "127.0.0.1", settings.httpPort)` при `!useTun && systemProxy`;
6. при отключении — `platform.setSystemProxy(false, ...)`, остановка ядра.

Windows-путь остаётся прежним через `WindowsPlatform`: `Admin.isElevated`,
`Admin.restartElevated`, `SystemProxy`. Linux-путь — capability-проверка и `pkexec`.

### Поток обновления

1. `UpdateService.check` получает `List<Asset>`; `platform.chooseUpdateAsset` выбирает
   MSI/deb/tar.gz.
2. `download` проверяет SHA-256, пишет `.part`, переименовывает.
3. `AppModel.installUpdate`:
   - Windows — текущий PowerShell helper (`msiexec`);
   - Linux deb — `LinuxUpdateInstaller` пишет `install-update.sh`, запускает
     `pkexec dpkg -i` после выхода PID;
   - Linux portable — helper ждёт PID, распаковывает tar.gz в staging, меняет каталог,
     перезапускает `bin/x-bar`.
4. `reportInstallResult` читает общий `update-result.txt` (`ok/code/version`).

Детали — [contracts/update-helper.md](./contracts/update-helper.md),
[contracts/release-assets.md](./contracts/release-assets.md).

### Поток TUN

`LinuxTunAccess`:
- `/dev/net/tun` отсутствует → `Unsupported("нет /dev/net/tun")`;
- `core/xray` не root-owned или group/world-writable → `Unsupported("небезопасные права")`;
- `getcap core/xray` содержит оба cap → `Granted`;
- иначе `Missing(command = pkexec /usr/sbin/setcap cap_net_admin,cap_net_raw+ep <core>/xray)`;
- `requestTunAccess`: `ProcessBuilder(command)`, ждёт код, повторно проверяет; отказ
  polkit (126/127) → `Denied` с текстом.
- deb postinst: `setcap ... /opt/x-bar/lib/app/resources/core/xray || true` (не ломать
  установку, но писать в лог).

### Поток system proxy

`LinuxSystemProxy` определяет окружение:
- `gsettings` доступен и схема `org.gnome.system.proxy` есть → GNOME-команды;
- иначе `kwriteconfig6`/`kwriteconfig5` → KDE-команды + `dbus-send`;
- иначе `supported=false`, `enable` возвращает ошибку, UI показывает предупреждение.
- Перед `enable` сохранить прежние `mode/http/https/socks/ignore-hosts` (GNOME) или
  `ProxyType/...` (KDE); при выключении восстановить их.
- При `enable` проверить, что HTTP-inbound реально слушает `127.0.0.1:httpPort`
  (после старта ядра), иначе не включать прокси и сообщить.

### UI-изменения

- `Strings`/«О приложении»: `X-BAR для Windows` → `X-BAR для <osLabel>`.
- `TunnelScreens` per-app: на Linux секция скрыта/недоступна с пояснением
  «в Linux-версии управление приложениями появится позже; остальные правила работают».
- Tray/title bar: вызовы через `Platform`; при отсутствии трея — информационный toast.

### Ошибки и логи

- Все платформенные ошибки — `AppLog.w/e` с платформой, командой (без секретов) и кодом.
- `update-result.txt`, `install-update.log` — в `updates/`.
- Отказ `pkexec` (126/127), отсутствие `gsettings`, `getcap`, `tar` — понятные сообщения
  пользователю, не стектрейсы.

## Complexity Tracking

> Нарушений конституции нет; таблица пуста.

| Violation | Why Needed | Simpler Alternative Rejected Because |
|-----------|------------|-------------------------------------|
| — | — | — |

## Risks & Mitigations

| Риск | Митигация |
|------|-----------|
| jpackage deb на Ubuntu 22.04/24.04 требует зависимостей, которых нет в minimal-образе | Проверить установку в чистом Docker/VM; явно документировать зависимости; smoke в CI |
| Capabilities сбрасываются при обновлении | postinst для deb; portable helper проверяет `getcap` и просит выдать заново |
| Wayland/GNOME не показывает AWT-трей | `SystemTray.isSupported()`/ошибка add → скрыть, не падать; документировать |
| `pkexec` без polkit-агента | Код 126/127 → текст с ручной командой; не зависать |
| Системный прокси указывает в закрытый HTTP-порт | Общий фикс HTTP-inbound при `systemProxy && !useTun`; тест конфига |
| Разные версии Windows/Linux | Один тег/версия; release workflow собирает оба и публикует только при успехе |
| Кириллица/пробелы в путях | `ProcessBuilder` без shell; кавычки в `.desktop`; тесты путей |
| Размер репозитория +35 МБ | Linux xray только в `core/linux`, в Windows-пакет не попадает; документировать версию/источник |
| Per-app на Linux не проверен | Явно отключить в v1 с пояснением, не показывать пустой список |

## Phase 1 Outputs

- [data-model.md](./data-model.md) — сущности платформенного слоя и инварианты.
- [contracts/platform-contract.md](./contracts/platform-contract.md) — интерфейс и поведение.
- [contracts/release-assets.md](./contracts/release-assets.md) — имена, выбор, SHA-256.
- [contracts/update-helper.md](./contracts/update-helper.md) — helper-скрипты и результат.
- [quickstart.md](./quickstart.md) — проверка на Ubuntu/Windows.
- `tasks.md` — следующий шаг (`/speckit-tasks`).
