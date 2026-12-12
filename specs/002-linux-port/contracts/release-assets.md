# Contract: Release assets

**Feature**: `002-linux-port` | **Date**: 2026-12-12  
**Producer**: `.github/workflows/release.yml`  
**Consumer**: `UpdateService`, `Platform.chooseUpdateAsset`, `AppModel.installUpdate`

Один тег `vX.Y.Z` публикует **четыре** пакета и общий `SHA256SUMS.txt`. Версия одна для
Windows и Linux: `src/main/kotlin/xbar/desktop/ui/AppVersion.kt` и
`build.gradle.kts` (`version`/`packageVersion`) должны совпадать.

## Имена и содержимое

| Платформа | Файл | Шаблон | Содержимое |
|-----------|------|--------|------------|
| Windows MSI | `X-BAR-<version>.msi` | `^X-BAR-\d+\.\d+\.\d+\.msi$` | jpackage MSI, `X-BAR.exe`, runtime, `app/X-BAR.cfg`, `resources/core/xray.exe`, `wintun.dll`, geo-ассеты |
| Windows portable | `X-BAR-<version>-win-x64-portable.zip` | `^X-BAR-\d+\.\d+\.\d+-win-x64-portable\.zip$` | каталог `X-BAR/` с `app/`, `runtime/`, `bin/X-BAR.exe` |
| Linux deb | `x-bar_<version>_amd64.deb` | `^x-bar_\d+\.\d+\.\d+(-\d+)?_amd64\.deb$` | `/opt/x-bar/`: `bin/x-bar`, `lib/`, `resources/core/xray`; `/usr/share/applications/x-bar.desktop`; `postinst` |
| Linux portable | `X-BAR-<version>-linux-x64-portable.tar.gz` | `^X-BAR-\d+\.\d+\.\d+-linux-x64-portable\.tar\.gz$` | каталог `X-BAR/`: `bin/x-bar`, `lib/`, `resources/core/xray` |
| Контрольные суммы | `SHA256SUMS.txt` | `^SHA256SUMS\.txt$` | строки `<sha256>  <filename>` для всех четырёх |

jpackage может добавить Debian-ревизию (`x-bar_1.0.4-1_amd64.deb`); job `publish` переименовывает файл в канонический `x-bar_<version>_amd64.deb` до расчёта `SHA256SUMS.txt`.

**Состав пакетов (FR-022, SC-009)**:
- Linux-пакет **не содержит** `xray.exe`, `wintun.dll`, `xray_no_window.*`.
- Windows-пакет **не содержит** Linux-`xray`.
- Общие `geoip.dat`, `geosite.dat`, `LICENSE`, `README` — в обоих.
- `core/linux/xray` — Xray v26.11.9 x86_64, исполняемый бит сохранён в tar/deb.
- `core/common` и `core/windows`/`core/linux` раскладываются через
  `appResourcesRootDir=build/appResources` и `syncAppResources`; jpackage кладёт их в
  `<app>/lib/app/resources/core`.

## Выбор ассета

```kotlin
fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset?
```

Алгоритм (детерминированный, без сети):
1. Отбросить `SHA256SUMS.txt`, файлы без `browser_download_url`, `size <= 0` и версию,
   которая не новее текущей (`compareVersionNames`).
2. Windows + `InstallKind.WINDOWS_MSI` → первый `MSI`; `PORTABLE` → сначала `MSI` (обновляет установленную копию), если его нет — Windows zip.
3. Linux + `LINUX_DEB` → `LINUX_DEB`; `PORTABLE` → `LINUX_TAR_GZ`.
4. Если подходящего нет — `null` (UI: «Для вашей платформы нет обновления»), не
   подставлять чужой пакет.
5. Один и тот же `AssetKind` не может быть выбран на другой ОС; `chooseUpdateAsset`
   проверяет `Platform.os`.

**Инвариант**: `.msi` никогда не выбирается на Linux; `.deb`/`.tar.gz` — на Windows.

## SHA-256

- `UpdateService` скачивает `.part`, считает SHA-256, сравнивает с `asset.sha256` из
  GitHub API (или строкой `SHA256SUMS.txt`, если API не дал digest).
- Несовпадение/отсутствие SHA → файл удаляется, установка не запускается, ошибка в
  UI/лог (`FR-014`).
- `SHA256SUMS.txt` — авторитет для ручной проверки; формат GNU coreutils, два пробела.
- В лог пишется имя файла и первые 12 символов хеша; полный хеш — только в `update.log`.

## Release workflow

```yaml
on:
  push:
    tags: ["v*.*.*"]
jobs:
  windows:  # windows-latest, JDK 21, .\gradlew.bat test, packageMsi, portableZip
  linux:    # ubuntu-22.04, JDK 21, ./gradlew test, packageDeb, linuxPortable
  publish:  # needs: [windows, linux]; мягкая проверка всех 4 файлов + SHA256SUMS.txt; gh release create/edit
```

- `publish` запускается только после успеха обоих job'ов (FR-019).
- Артефакты скачиваются в `dist/`; `SHA256SUMS.txt` генерируется из фактических файлов.
- Тело релиза — `docs/releases/<version>.md`; без блока «Проверки» (правило репозитория).
- Тег `vX.Y.Z` и `AppVersion.VERSION`/`packageVersion` проверяются в `publish`; при
  расхождении — fail.
- Повторный запуск идемпотентен: `gh release upload --clobber` после проверки имён.

## Проверки в CI

- `unzip -l`/`tar -tzf`/`dpkg-deb -c`: наличие `xray` и отсутствие `xray.exe`/`wintun.dll`
  в Linux; обратное — в Windows.
- `--smoke-test` упакованного `bin/x-bar` (Linux, `xvfb-run`) и `X-BAR.exe` (Windows).
- `SHA256SUMS.txt` пересчитывается и сверяется с опубликованным.
- `metadata` job проверяет `.github/workflows/ci.yml` (существующий `Test-CiWorkflow.ps1`).

## Ошибки

| Ситуация | Поведение |
|----------|-----------|
| Нет Linux-ассета | `Available` не предлагается; текст «нет пакета для Linux» |
| Неверный SHA | установка отменена, `.part` удалён |
| `dpkg`/`tar` отсутствует | helper пишет `ok=false code=…`; старая версия работает |
| Нет прав на `/opt/x-bar` | `pkexec`; отказ → `ok=false`, старая версия |
| Диск заполнен | ошибка скачивания/распаковки, staging удалён |
| Тег не совпал с версией | release job падает, артефакты не публикуются |
