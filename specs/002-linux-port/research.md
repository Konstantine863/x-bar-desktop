# Phase 0 Research: Linux-порт X-BAR

**Feature**: `002-linux-port`  
**Date**: 2026-12-12  
**Input**: [spec.md](./spec.md), [constitution v2.0.0](../../.specify/memory/constitution.md)

## 1. Одна кодовая база и платформенный слой

**Decision**: Оставить один Gradle-модуль и один Compose UI. Добавить пакет
`xbar.desktop.platform` с интерфейсом `Platform` и реализациями
`WindowsPlatform`/`LinuxPlatform`. Весь платформенный код вызывается через
`Platforms.current`; прямые импорты `xbar.desktop.win.*` из UI/модели убираются.

**Rationale**: UI и модель уже почти не знают об ОС; точек всего несколько
(`Admin`, `SystemProxy`, `Autostart`, `TitleBar`, `Paths`, `UpdateService`,
`UpdateInstaller`, `AssistantModel`, `InstalledApps`). Один фасад даёт одну точку
подмены в тестах и не требует двух приложений.

**Alternatives considered**:
- Отдельный `desktop-linux` модуль с общим `shared` — лишняя модульность, дублирование
  ресурсов и риск разъезда UI.
- `expect/actual` Kotlin Multiplatform — проект JVM-only; интерфейс проще и тестируется
  без KMP-плагина.
- Ветвления `if (isWindows)` по месту — нарушает принцип III и расползается по UI.

## 2. Каталоги, HWID, единственный экземпляр

**Decision**:
- Linux: `${XDG_CONFIG_HOME:-$HOME/.config}/X-BAR` (профиль, логи, updates, lock).
- Windows: сохранить `%APPDATA%\X-BAR`.
- Linux HWID: `SHA-256(/etc/machine-id + hostname + os.version + "xbar")`, 32 hex;
  fallback — `/var/lib/dbus/machine-id`, затем hostname+os.version с записью в лог.
- Lock-файл: тот же `FileLock` + PID в каталоге данных.

**Rationale**: XDG — стандарт freedesktop; `/etc/machine-id` стабилен и не требует root.
Lock уже переносим.

**Alternatives considered**: `~/.local/share` — данные приложения, но профиль и логи
логичнее держать в конфиге; `$HOME/.x-bar` — не XDG.

## 3. Ядро xray и структура app image

**Decision**: Добавить `core/linux/xray` — официальный `Xray-linux-64.zip` из
Xray-core **v26.11.9** (та же версия, что `core/xray.exe`), с проверкой SHA-256 и
лицензией. Общие `geoip.dat`, `geosite.dat`, `LICENSE` остаются в `core/`.
Сборка stage-ит `core` под текущую ОС:
- Windows: `xray.exe`, `wintun.dll`, geo, лицензии;
- Linux: `xray`, geo, лицензии; `xray.exe`/`wintun.dll` не попадают.

Linux app image (jpackage): `x-bar/bin/x-bar`, `x-bar/lib/app/x-bar.cfg`,
`x-bar/lib/app/resources/core/xray`; app-root — каталог, содержащий `bin` и `lib`. Это отличается
от Windows, где `X-BAR.exe` и `core` лежат в корне. `LinuxPlatform.appRoot()` вычисляет
корень от `jpackage.app-path` (`.../bin/x-bar` → `...`) и проверяет
`lib/app/core/xray`, `core/xray`, `resources/core/xray`.

**Rationale**: версия ядра должна совпадать на обеих ОС; пакет не должен тащить чужой
бинарник; jpackage-раскладка Linux отличается, и текущий `Paths.coreDir` её не покрывает.

**Alternatives considered**: скачивать xray при сборке — ломает offline-сборку и
воспроизводимость; класть оба бинарника в один `core` — +35 МБ и нарушение состава пакета.

## 4. TUN: capabilities вместо root

**Decision**: Linux TUN запускается бинарником xray с
`cap_net_admin,cap_net_raw+ep`. Права выдаёт:
- `.deb` postinst при установке пакета (установка — явное действие пользователя);
- portable — только если `core/xray` root-owned и не writable; иначе TUN `Unsupported`
  (capabilities на user-writable файле = локальная root-эскалация).
- Compose 1.7.3 не экспонирует `resourceDir`/`packageDeps`, поэтому postinst добавляется
  post-processing'ом `.deb` (задача `patchDebPostinst`) либо права выдаются в рантайме
  через `pkexec`.

Приложение проверяет `getcap <core>/xray` (или пробный запуск TUN) и показывает
`TunAccess`: `Granted`, `Missing(command)`, `Unsupported(reason)`. GUI никогда не
запускается под root; `pkexec` вызывается только из действия пользователя. При отказе
polkit приложение остаётся в прокси-режиме.

**Rationale**: `CAP_NET_ADMIN` покрывает создание TUN, маршруты и адреса;
`CAP_NET_RAW` — ICMP/raw-сокеты, которые могут понадобиться ядру. Это минимально
необходимый набор и не даёт полный root.

**Alternatives considered**: весь GUI через `pkexec` — ломает сессию, X11/Wayland,
файлы профиля становятся root-owned; `sudo xray` — грубее и требует NOPASSWD;
setuid-бинарник — опаснее capabilities.

**Security**: capabilities на user-writable файле — локальная root-эскалация; TUN для portable в `$HOME` запрещён (`Unsupported`), TUN разрешён только если `core/xray` root-owned и не group/world-writable (deb `/opt/x-bar`).

**Risk**: обновление заменяет файл xray и сбрасывает capabilities. Deb postinst
выставляет их заново; portable helper после замены проверяет `getcap` и, если прав не
было, не выдаёт их молча — UI предложит выдать заново.

## 5. Системный прокси GNOME/KDE

**Decision**:
- GNOME: `gsettings set org.gnome.system.proxy mode 'manual'`, `.http host/port`,
  `.https host/port`, `ignore-hosts`; выключение — `mode 'none'`.
- KDE: `kwriteconfig5/6 --file kioslaverc --group 'Proxy Settings' --key ...` +
  `dbus-send --session --type=signal /KIO/Scheduler org.kde.KIO.Scheduler.reparseSlaveConfiguration string:""`; при отсутствии CLI — предупреждение.
- Перед изменением сохранить прежние `mode/http/https/socks/ignore-hosts` (GNOME) или `ProxyType/httpProxy/httpsProxy/socksProxy/NoProxyFor` (KDE) и восстанавливать их при выключении; иначе чужие настройки пользователя теряются.
- Другие окружения: `SystemProxyController.isSupported = false`, UI показывает
  предупреждение; локальный SOCKS/HTTP продолжает работать.

**Root-cause fix**: текущий код включает системный прокси на HTTP-порт 10809, но
`httpInbound` по умолчанию `false`, поэтому HTTP-inbound может отсутствовать. При
`settings.systemProxy && !useTun` конфиг должен гарантированно содержать HTTP-inbound
(даже если пользователь не включал его отдельно), иначе системный прокси указывает в
закрытый порт. Это общий фикс для Windows и Linux.

**Rationale**: gsettings/kwriteconfig — штатные API; не нужно писать в чужие файлы.
Общий фикс устраняет ложное «включено» на обеих ОС.

**Alternatives considered**: `http_proxy` в `environment.d` — не действует на уже
запущенные приложения и требует перелогина; `/etc/environment` — root и глобально.

## 6. Автозапуск

**Decision**: `~/.config/autostart/x-bar.desktop`:
`[Desktop Entry]`, `Type=Application`, `Name=X-BAR`, `Exec="<abs path>" --tray`,
`Terminal=false`, `X-GNOME-Autostart-enabled=true`. Путь экранируется по правилам
`Exec` (кавычки, `\\`, `$`, `\``). Удаление — удалить файл.

`--tray` сейчас в `Main.kt` не обрабатывается: его нужно реализовать (скрыть окно и
показать трей; если трей недоступен — показать окно), иначе автозапуск откроет окно.

**Rationale**: XDG Autostart поддерживают GNOME, KDE, XFCE; не требует root.
**Alternatives considered**: systemd user unit — сложнее и не везде включён; `.bashrc` —
не для GUI-сессии.

## 7. Трей и заголовок окна

**Decision**: Оставить AWT `SystemTray`; при `!SystemTray.isSupported()` или ошибке
`add` — скрыть трей и показать информационное сообщение, приложение работает. На Linux
`TitleBar.applyDarkMode` — no-op (DWM только Windows); тёмная тема рисуется Compose.

**Rationale**: AWT-трей работает только в X11 (legacy XEmbed) и через XWayland; Compose 1.7.3
нативной Wayland-поддержки не имеет. В чистом Wayland/GNOME без extension иконки
может не быть — это ограничение среды, а не приложения; окно остаётся рабочим.

**Alternatives considered**: libappindicator/DBus — новая нативная зависимость и
фрагментация; отказ от трея — потеря паритета с Windows.

## 8. Обновления

**Decision**:
- `UpdateService` выбирает ассет через `Platform.updateAsset(assets, installKind)`:
  Windows — `.msi`; Linux deb — `x-bar_<version>_amd64.deb`; Linux portable —
  `X-BAR-<version>-linux-x64-portable.tar.gz`.
- SHA-256 обязателен; скачивание в `.part`, затем rename.
- Linux helper — `/bin/sh`-скрипт в `updates/`: ждёт PID, проверяет архив,
  распаковывает в `updates/staging`, меняет каталог с backup, перезапускает
  `bin/x-bar`, пишет `update-result.txt`.
- deb helper: `pkexec dpkg -i <file>` (polkit-подтверждение), затем запуск
  `/opt/x-bar/bin/x-bar`; postinst выставляет capabilities.
- Тип установки: `/opt/x-bar` + `dpkg-query -W x-bar` → deb; иначе portable.
- Версия для проверки — из `lib/app/x-bar.cfg` (`jpackage.app-version`) или из имени
  пакета.

**Rationale**: tar.gz не требует root и работает для portable; deb обновляется
пакетным менеджером, чтобы не разъезжаться с системной установкой. Единый
`update-result.txt` сохраняет текущий контракт `reportInstallResult`.

**Alternatives considered**: AppImage — не входит в scope; обновлять deb распаковкой
tar.gz — обходит dpkg и ломает базу пакетов.

## 9. CI и релиз

**Decision**: Матрица `windows-latest` + `ubuntu-22.04` для тестов и сборки.
Linux-тесты — под `xvfb-run`; smoke упакованного приложения — `X-BAR --smoke-test`
(Windows — прямой запуск, Linux — `xvfb-run`). Релизный workflow собирает оба набора,
проверяет версии и состав, затем создаёт один GitHub Release и загружает:
MSI, Windows zip, deb, Linux tar.gz, общий `SHA256SUMS.txt`. Публикация только после
успеха обеих платформ.

**Rationale**: ubuntu-22.04 даёт glibc-совместимость с Ubuntu 22.04+; Xvfb нужен
Compose/Skiko без дисплея; общий тег исключает расхождение версий.

**Alternatives considered**: собирать Linux на windows-раннере — невозможно;
отдельные релизы по ОС — нарушает принцип VI.

## 10. Локальный помощник llama.cpp

**Decision**: Linux-ассет — `llama-b<build>-bin-ubuntu-x64.tar.gz` (проверено на
релизах llama.cpp: b13171 и рядом). Распаковка — системным `tar -xzf` в
`assistant/bin`, поиск `llama-server` рекурсивно, `chmod +x`, запуск
`ProcessBuilder` без root. Windows-ветка сохраняет `bin-win-cpu-x64.zip`.

**Rationale**: не тянем tar-библиотеку в runtime; `tar` есть в базовой системе.
**Alternatives considered**: Apache Commons Compress — новая зависимость ради одной
операции; zip для Linux — upstream его не публикует.

## 11. Per-app routing

**Decision**: В первой Linux-версии экран «Прокси для приложений» скрывается/помечается
недоступным с пояснением: каталог Windows-приложений и семантика `process`-правил
xray на Linux не проверены. Остальные правила (geoip, excluded CIDR, LAN) работают.
Это документированное ограничение, а не молчаливая поломка; отдельная фича может
добавить Linux-каталог через `.desktop`/`/proc`.

**Rationale**: `InstalledApps` читает реестр и `tasklist`; на Linux нужен другой
источник и проверка, что xray матчит имена процессов. Обещать паритет без проверки
нельзя.

**Alternatives considered**: показать пустой список — выглядит как баг; парсить
`.desktop` без проверки xray — риск ложных правил.

## 12. Версия

**Decision**: Фича меняет MINOR: `1.0.4` → `1.1.0`; `AppVersion.VERSION`,
`build.gradle.kts version/packageVersion` и тег `v1.1.0` совпадают. Релиз содержит
обе платформы.

**Rationale**: добавлена платформа и функциональность, обратная совместимость Windows
сохраняется.

## Open questions resolved

- Формат пакетов: deb + tar.gz (amd64). RPM/ARM — out of scope.
- TUN: capabilities + pkexec, не root GUI.
- Системный прокси: GNOME/KDE, иначе предупреждение.
- Обновления: ассет по ОС и типу установки, один релиз.
- Помощник: Linux tar.gz, tar из системы.
- Per-app: отключён в v1 с пояснением.
