# Contract: Update helper

**Feature**: `002-linux-port` | **Date**: 2026-12-12  
**Producer**: `AppModel.installUpdate`  
**Consumer**: `updates/update-result.txt` ← `AppModel.reportInstallResult`

Обновление всегда выполняется **вне** текущего процесса: helper ждёт завершения PID,
ставит пакет, перезапускает приложение и пишет результат. GUI не работает под root;
повышение прав — только `pkexec`/UAC по действию пользователя.

## Общий контракт результата

Файл `<dataDir>/updates/update-result.txt`, UTF-8 без BOM, атомарная запись
(`.tmp` → rename):

```text
code=0
ok=true
version=1.1.0
```

| Поле | Тип | Значение |
|------|-----|----------|
| `code` | Int | код установщика/helper'а; 0 — успех |
| `ok` | Boolean | `true` только при `code=0` и подтверждённой версии |
| `version` | String | ожидаемая версия `X.Y.Z` |

- `AppModel.reportInstallResult` читает файл при старте, удаляет его и показывает toast:
  «X-BAR обновлён до `version`» или «Обновление `version` не установилось (код `code`)».
- Файл создаётся в `updates/` (XDG/`%APPDATA%`), не в каталоге установки.
- При отсутствии файла — тихий старт (первый запуск/обновление не запускалось).
- Лог helper'а: `<dataDir>/updates/install-update.log`, дописывается, без секретов.

## Windows (без изменения поведения)

`<dataDir>/updates/install-update.ps1` (UTF-8 **с BOM** — PowerShell 5.1):
1. Ждёт PID `$pid` (до 60 с, `Get-Process -Id`).
2. `Start-Process msiexec.exe -ArgumentList @('/i',('"' + $msi + '"'),'/qb','/norestart') -Verb RunAs -Wait -PassThru`.
3. Проверяет `ExitCode` (0/3010) и `VersionInfo.FileVersion` установленного `X-BAR.exe`.
4. Если запущен portable (`jpackage.app-path` вне `%ProgramFiles%\X-BAR`) — копирует
   `Get-ChildItem -LiteralPath $installedDir -Force | Copy-Item -Destination $portableTarget -Recurse -Force`.
5. Запускает `$portableTarget\X-BAR.exe` или `$installedDir\X-BAR.exe`; пишет результат.
6. При ошибке — запускает старый exe, `ok=false`, `code`.

**Не менять**: stale-проверку (`isStaleInstaller`), BOM, `-Verb RunAs`, портативное
копирование. Linux-порт не должен регрессировать этот путь.

## Linux: deb (системная установка)

`<dataDir>/updates/install-update.sh`, режим `0700`, `#!/bin/sh`, `set -eu`.

Аргументы: `PID`, `DEB`, `VERSION`, `RESULT`, `LOG`.

```sh
#!/bin/sh
set -eu
pid="$1"; deb="$2"; version="$3"; result="$4"; log="$5"
log_line() { printf '%s %s\n' "$(date -u +%FT%TZ)" "$*" >>"$log"; }
write_result() {
  code="$1"; ok="$2"
  tmp="$result.tmp.$$"
  printf 'code=%s\nok=%s\nversion=%s\n' "$code" "$ok" "$version" >"$tmp"
  mv "$tmp" "$result"
}
fail() { log_line "FAIL: $*"; write_result "${1:-1}" false; exit 1; }

trap 'fail 1' HUP INT TERM
i=0
while kill -0 "$pid" 2>/dev/null; do
  i=$((i+1)); [ "$i" -gt 120 ] && fail 2
  sleep 0.5
done

log_line "pkexec dpkg -i $deb"
if ! pkexec dpkg -i "$deb" >>"$log" 2>&1; then
  fail 3
fi
write_result 0 true
nohup /opt/x-bar/bin/x-bar >/dev/null 2>&1 &
```

- `dpkg` ставит в `/opt/x-bar`; `postinst` повторно выдаёт capabilities (`FR-017`).
- `pkexec` 126/127 → `fail 3`; текст в лог, старая версия остаётся.
- Если `/opt/x-bar/bin/x-bar` отсутствует — fallback `command -v x-bar`; иначе `fail 4`
  **после** успешной установки, но с `ok=true` и предупреждением (приложение можно
  запустить вручную). Не удалять установленный пакет.
- `nohup` + `&`: helper не держит дочерний процесс; `setsid` не обязателен.

## Linux: tar.gz (портативная установка)

Тот же helper, аргументы: `PID`, `ARCHIVE`, `VERSION`, `APP_ROOT`, `LAUNCH`, `RESULT`,
`LOG`.

```sh
#!/bin/sh
set -eu
pid="$1"; archive="$2"; version="$3"; app_root="$4"; launch="$5"; result="$6"; log="$7"
...
wait_for_pid "$pid" 120

stage="$(dirname "$archive")/staging-$version-$$"
rm -rf "$stage"; mkdir -p "$stage"
tar -xzf "$archive" -C "$stage" || fail 3
[ -x "$stage/x-bar/bin/x-bar" ] || fail 4

old="$app_root.old.$$"
mv "$app_root" "$old" || fail 5
if mv "$stage/X-BAR" "$app_root"; then
  rm -rf "$old"
else
  mv "$old" "$app_root" || log_line "CRITICAL: rollback failed"
  fail 6
fi
rm -rf "$stage"
write_result 0 true
nohup "$launch" >/dev/null 2>&1 &
```

- Архив содержит один корневой каталог `X-BAR/` (проверяется при сборке).
- `app_root` — каталог, где лежит `bin/x-bar`; helper не трогает `dataDir`.
- `tar` сохраняет executable-бит; после распаковки проверяется `-x`.
- При ошибке `mv` — rollback; `ok=false`; старая версия остаётся.
- `launch` — абсолютный путь `<app_root>/bin/x-bar`; пробелы/кириллица передаются
  отдельным аргументом, без `eval`.

## Запуск helper'а

```kotlin
ProcessBuilder("/bin/sh", helper.toString(), pid, file.toString(), version,
               appRoot.toString(), launch.toString(), result.toString(), log.toString())
    .redirectErrorStream(true)
    .start()
```

- Helper пишется в `updates/` с правами `rwx------`; родитель `updates/` — `0700`.
- Никаких `sh -c` со склейкой путей; всё — отдельные аргументы.
- Windows: `powershell.exe -NoProfile -ExecutionPolicy Bypass -File <helper> -Pid …`.

## Проверки

- Unit: `writeResultFile`/`parseInstallResult` (общий с Windows), `buildLinuxUpdateScript`
  содержит `pkexec dpkg`/`tar -xzf`, не содержит `eval`, корректно цитирует путь с пробелом.
- Integration (Linux CI): поддельный `tar.gz` → helper распаковывает, проверяет `-x`,
  пишет `ok=true`; битый архив → `ok=false` и старый каталог на месте.
- Живой тест: обновление deb/tar на Ubuntu VM; UAC/pkexec нажимает пользователь.
- `reportInstallResult`: `ok=true` → toast; `ok=false` → код; файл удалён.
