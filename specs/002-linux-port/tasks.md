# Tasks: Linux-порт X-BAR

**Input**: Design documents from `/specs/002-linux-port/`  
**Prerequisites**: [plan.md](./plan.md), [spec.md](./spec.md), [research.md](./research.md), [data-model.md](./data-model.md), [contracts/](./contracts/), [quickstart.md](./quickstart.md)

**Tests**: включены — FR-028 и SC-012 требуют проверяемых платформенных решений и
сохранения Windows-тестов. Тесты пишутся до реализации и должны падать.

**Organization**: задачи сгруппированы по user story; каждая story — независимый инкремент.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: можно выполнять параллельно (разные файлы, нет зависимости от незавершённых задач).
- **[Story]**: `[US1]`…`[US5]`; в Setup/Foundational/Polish метки нет.
- В описании — точный путь к файлу.

## Path Conventions

Single project: `src/main/kotlin/xbar/desktop/`, `src/test/kotlin/xbar/desktop/`,
`core/`, `build.gradle.kts`, `.github/workflows/`, `scripts/ci/`.

---

## Phase 1: Setup

**Purpose**: ресурсы, сборка и базовые проверки, без которых Linux-артефакт не собрать.

- [x] T001 Добавить Linux-ядро `core/linux/xray` (Xray v26.11.9 x86_64, из Xray-linux-64.zip) и `core/linux/LICENSE`; выставить исполняемый бит; проверить `./core/linux/xray version` и зафиксировать SHA-256 в `core/linux/README.md`.
- [x] T002 Разделить `core/` на `core/common/` (geoip.dat, geosite.dat, LICENSE, README), `core/windows/` (xray.exe, wintun.dll, xray_no_window.*) и `core/linux/`; перенести файлы `git mv`, не меняя содержимое.
- [x] T003 Обновить `build.gradle.kts`: `targetFormats(Msi, Deb)`; `linux { packageName = "x-bar"; debMaintainer; appCategory = "Network"; shortcut = true; iconFile icon.png }`; `packageVersion = project.version.toString()`; JDK fallback `System.getProperty("java.home")`; раздельный `syncAppResources` (`common/core`, `windows/core`, `linux/core`; источники `core/common`, `core/windows`, `core/linux`); `onlyIf` для MSI/zip; задачи `collectDeb`, `portableTar` (GZIP, корень `X-BAR/`, `filePermissions unix("0755")`); `release` зависит от четырёх задач.
- [x] T004 Поднять версию до `1.1.0`: `src/main/kotlin/xbar/desktop/ui/AppVersion.kt`, `version`/`packageVersion` в `build.gradle.kts`, `README.md`; добавить `docs/releases/v1.1.0.md` (двуязычный, без раздела проверок).
- [x] T005 Добавить `src/main/resources/icon.png` 256×256 ARGB для Linux (тот же знак, что `icon.ico`), проверить, что jpackage deb/tar его принимает.
- [x] T006 Починить компиляцию `src/test/kotlin/xbar/desktop/ui/AppUiTest.kt`: убрать лишний импорт `androidx.compose.ui.test.onNode`; заменить прямое присваивание приватного `model.activeServerId` на публичный сценарий (профиль `lastServerId` или `selectServer`) без побочной записи; `./gradlew test` зелёный на Windows.
- [x] T007 Добавить `--smoke-test` в `src/main/kotlin/xbar/desktop/Main.kt`: разобрать `args`/`sun.java.command` до `application`, вызвать `Paths.ensureDirs()`, `AppLog.i("App", "Smoke OK")`, выйти с кодом 0; окно/трей/ядро не запускать; root в этом режиме разрешён (FR-021).

---

## Phase 2: Foundational (blocking prerequisites)

**Purpose**: платформенный фасад, пути, ядро и логи. Без этого нельзя начинать ни одну story.

- [x] T008 Создать `src/main/kotlin/xbar/desktop/platform/Platform.kt`: `OsFamily`, `Arch`, `InstallKind`, `TunAccess` (Granted/Missing/Unsupported/Unknown), `TunRequestResult`, `ProxyResult`, `OperationResult`, `UpdateLaunchResult`, `AssetKind`, `AssistantRuntime` и интерфейс `Platform` по контракту; поля `PlatformIdentity.os`, `PlatformIdentity.arch`, `PlatformIdentity.osLabel` — [data-model.md](./data-model.md).
- [x] T009 Создать `src/main/kotlin/xbar/desktop/platform/Platforms.kt`: ленивое определение по `os.name`, `current`, `overrideForTests(p)`/`resetForTests()`; неизвестная ОС → `UNSUPPORTED`, без падения; тест `PlatformDetectionTest.kt`.
- [x] T010 Создать `src/main/kotlin/xbar/desktop/platform/WindowsPlatform.kt` — тонкие делегаты в `xbar.desktop.win.*` (`Admin`, `SystemProxy`, `Autostart`, `TitleBar`, `InstalledApps`, `TrayApp`, `UpdateInstaller`); поведение Windows не меняется; `hwid()` делегирует в `HwidStore`.
- [x] T011 Создать `platform/linux/LinuxPlatform.kt` и `LinuxPaths.kt`: XDG `dataDir`, `appRoot`, `coreDir`/`coreExecutable` (кандидаты `lib/app/resources/core/xray`, `resources/core/xray`, `core/xray`), `installKind` (deb/portable), `isElevated`, `traySupported`, `applyTitleBar` no-op, `installedApps` пустой; поля `PlatformIdentity.dataDir`, `PlatformIdentity.appRoot`, `PlatformIdentity.coreDir`, `PlatformIdentity.coreExecutable`, `PlatformIdentity.installKind` — [data-model.md](./data-model.md).
- [x] T012 Перевести `src/main/kotlin/xbar/desktop/data/Paths.kt` на `Platforms.current.dataDir`/`appRoot` (лениво, без цикла инициализации), убрать жёсткий `APPDATA`; `coreDir` и `xrayExe` — из `Platform.coreExecutable`; `updatesDir`/`logsDir`/`instanceFile` остаются в dataDir; тест на XDG и `%APPDATA%`.
- [x] T013 Обновить `src/main/kotlin/xbar/desktop/data/AppLog.kt`: при старте писать `platform=`, `os.version`, `install=`, `core=`; маскировать URL/UUID/токены; `ApplicationLogTest` на отсутствие секретов.
- [x] T014 Перевести `src/main/kotlin/xbar/desktop/core/XrayRunner.kt` на `Platform.coreExecutable` и `ProcessBuilder(listOf(core, "run", "-c", cfg))`; Linux — без окон/`cmd`; остановка процесса и дочерних; логи `xray.log`; тест команды (fake `Platform`).
- [x] T015 Исправить `src/main/kotlin/xbar/desktop/core/XrayConfig.kt`/`XrayCore.kt`: `ensureHttpInbound = settings.systemProxy && !useTun`; при `true` всегда добавлять HTTP-inbound на `httpPort`, даже если `settings.httpInbound=false`; тест `XrayConfigHttpInboundTest.kt` (порт 10809 присутствует, socks 10808).
- [x] T016 Перевести `connectInternal` в `src/main/kotlin/xbar/desktop/model/AppModel.kt` на `Platform`: `tunAccess`, `coreExecutable`, `setSystemProxy`; убрать прямые `Admin`/`SystemProxy`/`Paths`-пути из ветки подключения; Windows-путь остаётся через `WindowsPlatform`; тест `AppModelConnectPlatformTest.kt`.
- [x] T017 Обновить `src/main/kotlin/xbar/desktop/Main.kt`: проверка root через `Platform.isElevated()` (кроме `--smoke-test`), `applyTitleBar`, `traySupported` и `TrayApp` через фасад; при отсутствии трея — `toast`, не падать; `--tray` работает как аргумент.
- [x] T018 Сделать `Strings` OS-нейтральными: `X-BAR для <osLabel>`, `Установка`/`ядро` без «Windows»; `SettingsScreen`/«О приложении» берут `Platform.osLabel`; `AppUiTest` проверяет текст.
- [x] T019 Создать тестовые швы: `src/test/kotlin/xbar/desktop/platform/FakePlatform.kt`, `CommandRunner`/`CommandResult` и `FakeCommandRunner`; `LinuxPlatform` принимает их в конструкторе; тест, что `Platforms.overrideForTests` восстанавливается.
- [x] T020 Добавить проверку архитектуры/ядра в `LinuxPlatform`: `Arch` != X64 или нет `coreExecutable` → `Error`/`Unsupported` с сообщением, без `ProcessBuilder`; тест `LinuxPlatformArchTest.kt` (FR-030).

**Checkpoint**: фасад собирается, Windows-тесты зелёные, Linux-класс компилируется; можно начинать US1.

---

## Phase 3: User Story 1 — Установка и прокси-режим на Linux (P1) 🎯 MVP

**Goal**: Linux-пакет запускается без root, подписка и прокси-режим работают.

**Independent Test**: на Ubuntu 22.04/24.04 установить deb или распаковать tar.gz, добавить
подписку, подключиться, проверить `socks5h://127.0.0.1:10808` и `~/.config/X-BAR/profile.json`.

- [x] T021 [P] [US1] Дописать `LinuxPathsTest.kt`: `XDG_CONFIG_HOME` переопределяет `~/.config`, пустой/относительный XDG игнорируется, `dataDir` заканчивается на `X-BAR`, `appRoot` для deb (`/opt/x-bar`) и portable; цитата `PlatformIdentity.dataDir` — [data-model.md](./data-model.md).
- [x] T022 [P] [US1] Дописать `LinuxPlatform`: поиск ядра по трём кандидатам, `Files.isExecutable`, `coreExecutable` выбирается один раз; `coreDir` в лог; тест `LinuxCorePathTest.kt`; цитата `PlatformIdentity.coreExecutable` — [data-model.md](./data-model.md).
- [ ] T023 [US1] Проверить запуск/остановку Linux-ядра: `XrayRunner` стартует `xray run -c`, `destroy()`/`destroyForcibly()`, не оставляет процесс; `XrayRunnerLinuxTest.kt` с fake-бинарником.
- [x] T024 [US1] Проверить локальный прокси: при `systemProxy=true` и `useTun=false` конфиг содержит HTTP-inbound `10809`; `connectInternal` включает системный прокси только если порт слушает; `XrayConfigHttpInboundTest` + `AppModelProxyOrderTest`; цитата `ProxyResult.ok` — [data-model.md](./data-model.md).
- [x] T025 [US1] Реализовать `LinuxPlatform.hwid()`: `/etc/machine-id` + hostname + `/etc/os-release`, SHA-256, fallback на `/var/lib/dbus/machine-id`/hostname; сырой id не логируется; `LinuxHwidTest.kt`; цитата `PlatformIdentity` — [data-model.md](./data-model.md).
- [x] T026 [US1] Проверить `InstanceLock` в XDG: второй запуск не создаёт второй туннель, lock освобождается при выходе; `InstanceLockLinuxTest.kt`.
- [ ] T027 [US1] Собрать и проверить deb: `./gradlew packageDeb` на Ubuntu 22.04, установить `sudo apt install ./x-bar_1.1.0_amd64.deb`, запустить `/opt/x-bar/bin/x-bar`; лаунчер `x-bar` (не `X-BAR`), `/usr/share/applications/x-bar.desktop`, иконка; `bin/x-bar` исполняемый.
- [ ] T028 [US1] Собрать и проверить portable tar.gz: `./gradlew portableTar`, архив с корнем `X-BAR/`, `bin/x-bar` и `lib/runtime/bin/java` с `0755`, `core/xray` исполняемый; распаковать в `$HOME/Applications` и запустить; тест `PortableArchiveTest.kt` (имена/права).
- [x] T029 [US1] Убедиться, что deb не содержит `xray.exe`/`wintun.dll`, а Windows-артефакт — Linux-`xray`; `PackageContentTest.kt`/CI-проверка; цитата `PlatformIdentity.coreExecutable` — [data-model.md](./data-model.md).
- [ ] T030 [US1] Прогнать Compose UI на Linux под `xvfb-run`: `AppUiTest` (6 тестов) + `--smoke-test` упакованного `bin/x-bar`; отчёт `build/reports/tests/test`; цитата `PlatformIdentity.osLabel` — [data-model.md](./data-model.md).
- [x] T031 [US1] Проверить ошибки US1: нет ядра/нет прав на dataDir/неподдерживаемая архитектура → `Error` с текстом, без stacktrace; `LinuxStartupErrorTest.kt`; цитата `PlatformIdentity.arch` — [data-model.md](./data-model.md).
- [ ] T032 [US1] Пройти `quickstart.md` `1–4` на чистой Ubuntu 22.04 и 24.04; зафиксировать результаты (SC-001, SC-002).
- [x] T033 [US1] Обновить `README.md`: установка deb/tar, запуск `x-bar`, путь `~/.config/X-BAR`, прокси-порты; без обещаний TUN (US2).

**Checkpoint**: US1 работает независимо; это MVP.

---

## Phase 4: User Story 2 — TUN с явной выдачей прав (P1)

**Goal**: TUN работает через `cap_net_admin,cap_net_raw`, GUI не root, отказ polkit честен.

**Independent Test**: включить TUN, подтвердить `pkexec`, проверить `getcap` и интерфейс
`X-BAR`; отменить `pkexec` — приложение остаётся в прокси и показывает причину.

- [x] T034 [P] [US2] Создать `platform/linux/LinuxTunAccess.kt`: `/dev/net/tun`, `getcap`, оба cap → `Granted`; нет TUN или core не root-owned/writable → `Unsupported`; нет `getcap` → `Unknown`; иначе `Missing(command, reason)`; `LinuxTunAccessTest.kt`; цитаты `TunAccess.Missing.command`, `TunAccess.Missing.reason` — [data-model.md](./data-model.md).
- [x] T035 [P] [US2] Реализовать запуск `pkexec /usr/sbin/setcap cap_net_admin,cap_net_raw+ep <core>` через `CommandRunner`, коды 0/126/127, без `sh -c`; `LinuxSetcapCommandTest.kt`; цитата `TunRequestResult.exitCode` — [data-model.md](./data-model.md).
- [x] T036 [US2] Подключить `LinuxPlatform.requestTunAccess`/`restartElevated`: только по действию пользователя, повторная проверка `getcap`, `RESTARTING` для Windows-совместимости; `TunRequestResult.outcome/message` — [data-model.md](./data-model.md).
- [x] T037 [US2] Исправить `AppModel`: `useTun = settings.useTun && tunAccess is Granted`; при `Missing/Unsupported` — `SessionState.Error` с `reason`, `settings.useTun` не меняется; `AppModelTunTest.kt` (fake `Platform`).
- [x] T038 [US2] Добавить Linux-диалог TUN: объяснение capabilities, кнопка «Выдать права», отмена, текст ошибки polkit; `ui/screens/TunnelScreens.kt`/`Strings.kt`; `TunDialogTest.kt`.
- [x] T039 [US2] Добавить postinst в deb: Gradle-задача `patchDebPostinst` (`dpkg-deb -R` → `DEBIAN/postinst` с `setcap … || true` → `dpkg-deb -b`), зависимость `packageDeb`; тест на Linux, что `dpkg-deb -e` содержит `setcap`; цитата `PlatformIdentity.coreExecutable` — [data-model.md](./data-model.md).
- [x] T040 [US2] После `pkexec`/postinst перечитывать `getcap` и owner/perm, не кэшировать результат; если cap сброшен обновлением — снова `Missing`; `LinuxTunRecheckTest.kt`.
- [x] T041 [US2] Проверить, что root GUI блокируется и в TUN: `Main.kt` `isElevated` → сообщение/выход, кроме `--smoke-test`; `RootGuardTest.kt`.
- [ ] T042 [US2] Живой прогон на Ubuntu VM: `/dev/net/tun`, `pkexec`, `ip addr show X-BAR`, трафик; отказ polkit → прокси; portable с core в `$HOME` → `Unsupported`, TUN не предлагается; зафиксировать SC-003, SC-011; TUN без прав пометить «непроверенным», если сеть нельзя прерывать.

**Checkpoint**: US2 добавляет TUN, US1 не ломается.

---

## Phase 5: User Story 3 — Интеграция с рабочим столом (P2)

**Goal**: системный прокси GNOME/KDE, автозапуск, трей best-effort.

**Independent Test**: включить/выключить прокси в GNOME/KDE, проверить `gsettings`/
`kwriteconfig`; автозапуск создаёт `x-bar.desktop`; Wayland без трея не падает.

- [x] T043 [P] [US3] Создать `platform/linux/LinuxSystemProxy.kt`: `gsettings` (`org.gnome.system.proxy` mode/http host/port), `kwriteconfig5/6` + `dbus-send`, детект схемы; сохранять текущие значения перед изменением; команды — `List<String>`; `LinuxSystemProxyCommandTest.kt` (GNOME, KDE, none); цитата `ProxyResult.supported` — [data-model.md](./data-model.md).
- [x] T044 [US3] Реализовать `LinuxPlatform.setSystemProxy`: `ok=true` только при коде 0, `supported=false` при отсутствии CLI; выключение — `none`/`ProxyType 0` и восстановление сохранённых значений; `LinuxSystemProxyTest.kt`; цитата `ProxyResult.ok/message` — [data-model.md](./data-model.md).
- [x] T045 [US3] UI: при `supported=false` показывать предупреждение, локальный прокси продолжает работать; не писать «включено» при `ok=false`; `SystemProxyUiTest.kt`.
- [x] T046 [P] [US3] Создать `platform/linux/LinuxAutostart.kt`: `~/.config/autostart/x-bar.desktop`, `Exec="<abs>/bin/x-bar" --tray`, `X-GNOME-Autostart-enabled=true`, экранирование `$`/`"`/`\`/пробелов; `LinuxAutostartTest.kt` (путь с пробелом); цитаты `AutostartEntry.path`, `AutostartEntry.execPath`, `AutostartEntry.args` — [data-model.md](./data-model.md).
- [x] T047 [US3] Подключить `autostartEnabled`/`setAutostart` к `LinuxPlatform` и UI «Автозапуск»; не создавать файл при выключенном toggle; `AutostartUiTest.kt`; цитата `AutostartEntry.enabled` — [data-model.md](./data-model.md).
- [x] T048 [US3] Трей: вынести `TrayIcon`/AWT-часть в общий код или оставить `TrayApp` с `Platform.traySupported`; `SystemTray.isSupported()==false` или `add` бросает → скрыть трей, `toast`, окно работает; `TrayFallbackTest.kt`.
- [x] T049 [US3] `applyTitleBar` на Linux — no-op `false`, без JNA/DWM; `TitleBarTest.kt` проверяет отсутствие `win32` вызовов.
- [x] T050 [US3] Реализовать `--tray` в `Main.kt` (сейчас аргумент не обрабатывается): скрыть окно, показать трей; без трея — показать окно; `TrayArgumentTest.kt`.
- [ ] T051 [US3] Живой прогон GNOME и KDE: `gsettings get org.gnome.system.proxy mode` → `manual/none`; `kreadconfig6` → `1/0`; автозапуск после перелогина; Wayland без трея; зафиксировать SC-004, SC-005.

**Checkpoint**: US3 независим; US1/US2 не меняются.

---

## Phase 6: User Story 4 — Обновления и единый релиз (P2)

**Goal**: Linux обновляется из UI, обе платформы публикуются одним тегом.

**Independent Test**: релиз N+1, на версии N нажать «Обновить», выбрать Linux-ассет,
проверить SHA, helper, перезапуск и версию N+1; Windows-ассет не выбран.

- [x] T052 [P] [US4] Добавить `AssetKind`/`ReleaseAsset` и `chooseUpdateAsset` в `Platform` (+`WindowsPlatform`/`LinuxPlatform`); Windows — MSI/zip, Linux — deb/tar.gz; тест `ReleaseAssetSelectionTest.kt`; цитаты `ReleaseAsset.kind`, `ReleaseAsset.name`, `ReleaseAsset.sha256` — [data-model.md](./data-model.md).
- [x] T053 [US4] Обновить `src/main/kotlin/xbar/desktop/core/UpdateService.kt`: парсить `kind`/`size`/`sha256`/`version`, выбирать через `Platform`, не искать только `.msi`; тексты «нет пакета для платформы»; `UpdateServiceLinuxTest.kt`.
- [x] T054 [P] [US4] Создать `platform/linux/LinuxUpdateInstaller.kt`: генерация `install-update.sh` для deb/tar (`pkexec dpkg -i`, `tar -xzf`, staging, rollback, `chmod 0700`), общий `update-result.txt`; `LinuxUpdateScriptTest.kt` (содержимое, отсутствие `eval`, путь с пробелом); цитаты `UpdatePackage.file`, `UpdatePackage.resultFile` — [data-model.md](./data-model.md).
- [x] T055 [US4] Ветвить `AppModel.installUpdate` по `Platform`: Windows — существующий helper; Linux deb — `pkexec`; Linux portable — tar; `portableTargetDir` для Linux через `appRoot`; stale-check сохраняется; `AppModelUpdateLinuxTest.kt`; цитаты `UpdatePackage.version`, `UpdatePackage.kind` — [data-model.md](./data-model.md).
- [x] T056 [US4] Общий `reportInstallResult`: читать/удалять `update-result.txt`, toast «обновлён до» / «не установилось (код)», не падать на мусоре; `UpdateResultTest.kt`; цитата `UpdatePackage.stagingDir` — [data-model.md](./data-model.md).
- [ ] T057 [US4] Проверить, что deb postinst после обновления снова выдаёт capabilities; обновление tar сохраняет `core/xray` исполнимым; `UpdateCapsTest.kt`/живой прогон.
- [x] T058 [US4] Переделать `.github/workflows/release.yml`: job `windows`, `linux` (ubuntu-22.04, `X_BAR_JDK=$JAVA_HOME`, `release`), `publish` с `needs: [windows, linux]`, `SHA256SUMS.txt` из фактических файлов, `softprops/action-gh-release@v2`; `concurrency` `cancel-in-progress: false`.
- [x] T059 [US4] Проверки состава в CI: Linux — нет `xray.exe`/`wintun.dll`, есть `core/xray`; Windows — наоборот; `dpkg-deb -c`/`tar -tzf`/`unzip -l`; `smoke-test` установленного deb и tar.
- [x] T060 [US4] Обновить `scripts/ci/Test-CiWorkflow.ps1`: 5 обязательных чеков (`Build & unit tests (Linux)`, `Distributable smoke (Linux)`), `README.md` `85–91`; обновить branch protection через `gh api` (5 контекстов) — иначе PR не мержатся.
- [x] T061 [US4] Unit-тесты обновления: несовпадение SHA, отсутствие Linux-ассета, stale-пакет, helper-код 126/127 → `ok=false`, старая версия; `UpdateFlowTest.kt`.
- [ ] T062 [US4] Живой прогон обновления deb и tar на Ubuntu VM (N→N+1), сбой SHA/архива → откат; Windows MSI-обновление не регрессирует; зафиксировать SC-006, SC-007.

**Checkpoint**: US4 независим; релиз одного тега собирает обе ОС.

---

## Phase 7: User Story 5 — Локальный помощник (P3)

**Goal**: Linux скачивает llama.cpp, запускает `llama-server`, отвечает без root.

**Independent Test**: скачать модель, проверить `llama-*-bin-ubuntu-x64.tar.gz`, `llama-server`
исполняемый, ответ в UI; архив без бинарника → понятная ошибка.

- [x] T063 [P] [US5] Добавить `AssistantRuntime` в `Platform`: Windows `bin-win-cpu-x64.zip`/`llama-server.exe`, Linux `bin-ubuntu-x64.tar.gz`/`llama-server`; `AssistantRuntimeTest.kt`; цитаты `AssistantRuntime.archiveRegex`, `AssistantRuntime.binaryName`, `AssistantRuntime.archiveKind` — [data-model.md](./data-model.md).
- [x] T064 [US5] Обновить `src/main/kotlin/xbar/desktop/core/AssistantModel.kt`: выбирать ассет по `Platform.assistantRuntime`, не `pickWindowsAsset` жёстко; `AssistantAssetTest.kt`.
- [x] T065 [US5] Распаковка tar.gz на Linux (`tar` или commons-compress? — без новой зависимости, через `tar`), `chmod +x` `llama-server`, защита от path traversal; `AssistantExtractTest.kt`; цитата `AssistantRuntime.binaryName` — [data-model.md](./data-model.md).
- [x] T066 [US5] UI/ошибки: «В архиве нет llama-server», «Linux-сборка не найдена», кнопка скачивания; `AssistantScreenTest.kt`; заменить «на Windows» в системном промпте на `osLabel`.
- [ ] T067 [US5] Проверить запуск `llama-server` без root, порт, health, ответ; `AssistantLinuxTest.kt`; при отсутствии бинарника — `Failed`, без падения.
- [ ] T068 [US5] Живой прогон на Ubuntu: скачивание модели, вопрос, ответ; зафиксировать SC-010.

**Checkpoint**: US5 не блокирует VPN.

---

## Phase 8: Polish & Cross-Cutting

- [x] T069 [P] Добавить в `.github/workflows/ci.yml` job `build-linux` (ubuntu-22.04, JDK 21, `xvfb-run -a ./gradlew test`) и `distributable-linux` (createDistributable + packageDeb + layout checks + `--smoke-test` + установка deb); старые три job'а не переименовывать (branch protection).
- [x] T070 [P] Добавить в CI проверку `SHA256SUMS.txt` (пересчёт) и `PackageContentTest` на обоих артефактах; отчёты тестов — артефактами при падении.
- [ ] T071 Прогнать Windows-регрессию: `./gradlew.bat -g C:\gradle-home test`, MSI/zip, `--smoke-test`, UAC-обновление, системный прокси, автозапуск, TUN; SC-012.
- [x] T072 Обновить `README.md`: матрица платформ, установка Linux, `x-bar`/`/opt/x-bar`, `~/.config/X-BAR`, TUN capabilities, обновления, 5 чеков; убрать «только Windows».
- [ ] T073 [P] Обновить `docs/releases/1.1.0.md`: двуязычный текст, Linux deb/tar, известные ограничения (per-app, Wayland, GNOME/KDE); без блока проверок.
- [ ] T074 Создать ветку `002-linux-port` (или `feat/linux-port`), PR с описанием, дождаться 5 зелёных чеков; `main` не пушить напрямую.
- [ ] T075 Пройти `quickstart.md` целиком на Windows и Ubuntu 22.04/24.04; зафиксировать SC-001…SC-012, включая непроверяемые (TUN live) как «не проверено».
- [ ] T076 Проверить безопасность: секреты не в логах/`update.log`/`.desktop`; `pkexec` только по действию; `tar`/`unzip` path traversal; `chmod` helper `0700`; `update-result.txt` не исполняется.
- [ ] T077 Проверить производительность: холодный старт ≤ 3 с, подключение ≤ 5 с, UI не блокируется `pkexec`/`dpkg`/`tar` (все — `Dispatchers.IO`).
- [ ] T078 Очистить `dist/` от старых артефактов перед релизом; `git status` — только ожидаемые файлы; `git diff` просмотрен; `core/linux/xray` не попал в Windows-пакет.
- [ ] T079 Обновить `specs/002-linux-port/plan.md`/contracts при расхождениях, найденных реализацией (имена `x-bar`, `SHA256SUMS.txt`, postinst); `speckit-converge` — если что-то осталось.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: без зависимостей, можно начинать сразу.
- **Foundational (Phase 2)**: после Setup; **блокирует все story**.
- **US1 (Phase 3)**: после Foundational; MVP.
- **US2 (Phase 4)**: после Foundational; использует US1-ядро, но проверяется отдельно.
- **US3 (Phase 5)**: после Foundational; не зависит от TUN.
- **US4 (Phase 6)**: после Foundational + T003/T027/T028 (пакеты); может идти параллельно US2/US3.
- **US5 (Phase 7)**: после Foundational; независим.
- **Polish (Phase 8)**: после нужных story.

### User Story Dependencies

- **US1**: нет зависимостей от других story.
- **US2**: зависит от `Platform` и `coreExecutable` (Foundational/US1), но не от US3/US4.
- **US3**: зависит только от `Platform`; локальный прокси US1 желателен для проверки.
- **US4**: зависит от артефактов T027/T028; asset chooser — от `Platform`.
- **US5**: зависит от `Platform`; не блокирует VPN.

### Within Each Story

- Тесты — до реализации; модели/типы — до сервисов; сервисы — до UI.
- После каждой story — `Checkpoint` и независимая проверка.
- Не начинать следующую story, пока текущая не зелёная.

---

## Parallel Opportunities

- Setup: T002/T003/T004/T005/T006/T007 — разные файлы, кроме T002→T003.
- Foundational: T008→T009/T010/T011; T012/T013/T014/T015/T018 — параллельно после T008; T016/T017 — после T010/T011.
- US1: T021/T022/T025/T026 — параллельно; T023/T024 — после T022; T027/T028 — после T003.
- US2: T034/T035 — параллельно; T036/T037/T038 — после них; T039 — отдельно.
- US3: T043/T046/T048/T049 — параллельно; T044/T045/T047/T050 — после.
- US4: T052/T054 — параллельно; T053/T055/T056 — после; T058/T059/T060 — параллельно с кодом.
- US5: T063/T064/T065 — параллельно; T066/T067 — после.

### Parallel Example: US1

```text
Task: T021 LinuxPathsTest.kt
Task: T022 LinuxCorePathTest.kt
Task: T025 LinuxHwidTest.kt
Task: T026 InstanceLockLinuxTest.kt
```

### Parallel Example: US2

```text
Task: T034 LinuxTunAccess.kt
Task: T035 LinuxSetcapCommandTest.kt
Task: T039 patchDebPostinst (Gradle)
```

---

## Implementation Strategy

### MVP First (US1 only)

1. Setup → Foundational.
2. US1 (T021–T033).
3. **STOP**: проверить deb/tar, подписку, прокси, `--smoke-test`, UI.
4. Демо/релиз 1.1.0-linux-preview без TUN.

### Incremental Delivery

1. Setup + Foundational → база.
2. US1 → MVP (прокси).
3. US2 → полноценный VPN (TUN).
4. US3 → удобство рабочего стола.
5. US4 → обновления и единый релиз.
6. US5 → помощник.

### Parallel Team Strategy

- После Foundational: A — US1, B — US2, C — US3, D — US4, E — US5.
- US4 зависит от пакетов T027/T028, поэтому D стартует после T028 или собирает их сам.
- US2/US3 не трогают одни файлы: `LinuxTunAccess` vs `LinuxSystemProxy`/`LinuxAutostart`.

---

## Notes

- `[P]` — разные файлы, нет зависимости от незавершённых задач.
- Каждая story независимо тестируема; не смешивать TUN и прокси в одном PR без нужды.
- Тесты писать до кода; не ослаблять существующие Windows-тесты.
- Коммиты — по логическим группам, двуязычные (английский первым, русский вторым).
- `--smoke-test` — единственный режим, разрешённый под root (CI).
- Живые `pkexec`/UAC-диалоги в CI не нажимаются; TUN — на VM вручную.
- `SHA256SUMS.txt` — существующее имя; не переименовывать без нужды.
- Linux-лаунчер — `bin/x-bar` (jpackage `packageName = "x-bar"`); в документации не путать с Windows `X-BAR.exe`.
