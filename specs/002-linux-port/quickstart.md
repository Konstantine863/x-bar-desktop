# Quickstart: Linux-порт X-BAR

**Feature**: `002-linux-port` | **Date**: 2026-12-12

Проверка после реализации. Команды — из корня репозитория. GUI **никогда** не запускать
под `sudo`/root; `pkexec` вызывается только из UI по действию пользователя.

## 0. Сборка и тесты

### Windows

```powershell
.\gradlew.bat -g C:\gradle-home test
.\gradlew.bat -g C:\gradle-home packageMsi
.\gradlew.bat -g C:\gradle-home portableZip
```

`-g C:\gradle-home` — обход кириллицы в `%USERPROFILE%\.gradle` на этой машине; в CI не
нужен. Ожидаемо: `BUILD SUCCESSFUL`, MSI/zip в `build/compose/binaries/main/`.

### Linux (Ubuntu 22.04/24.04, JDK 21)

```bash
./gradlew test
./gradlew packageDeb
./gradlew linuxPortable
```

Ожидаемо: `build/compose/binaries/main/deb/x-bar_1.1.0_amd64.deb`,
`build/compose/binaries/main/X-BAR-1.1.0-linux-x64-portable.tar.gz`.

## 1. Smoke-тест без GUI

```bash
# Linux
xvfb-run -a ./build/compose/binaries/main/app/x-bar/bin/x-bar --smoke-test
echo $?   # 0
tail -n 5 ~/.config/X-BAR/logs/app.log   # есть "Smoke OK"

# Windows
& ".\build\compose\binaries\main\X-BAR\X-BAR.exe" --smoke-test
$LASTEXITCODE   # 0
Get-Content "$env:APPDATA\X-BAR\logs\app.log" -Tail 5
```

`--smoke-test`: `Paths.ensureDirs()`, запись `Smoke OK`, выход 0, окно не открывается,
туннель не запускается. Работает и под root (единственное исключение).

## 2. Установка Linux deb (US1)

```bash
sudo apt install ./x-bar_1.1.0_amd64.deb
x-bar
```

Ожидаемо:
- окно открывается без запроса пароля; в `~/.config/X-BAR/logs/app.log` — `platform=linux`,
  `install=deb`;
- процесс не от root: `ps -o user= -C x-bar` → ваш пользователь;
- `/usr/share/applications/x-bar.desktop` существует; иконка в меню;
- `getcap /opt/x-bar/lib/app/resources/core/xray` содержит
  `cap_net_admin,cap_net_raw+ep` (если postinst смог; иначе — `Missing` с командой).

## 3. Портативный tar.gz (US1)

```bash
tar -xzf X-BAR-1.1.0-linux-x64-portable.tar.gz -C "$HOME/Applications"
"$HOME/Applications/X-BAR/bin/x-bar"
```

Ожидаемо: профиль в `~/.config/X-BAR`, установка не требует root, `install=portable`.
TUN для portable в `$HOME` не предлагается: `core/xray` user-writable, это дало бы
локальную root-эскалацию через capabilities.

## 4. Консольный режим (CLI)

`add` и `connect` работают только при закрытом GUI: выйти из окна и трея, иначе CLI
выведет ошибку о запущенном экземпляре (InstanceLock). Профиль прежний — `~/.config/X-BAR`.

1. `x-bar cli add <url>` → подписка сохранена в общий профиль.
2. `x-bar cli list` → провайдеры, группы и серверы со сквозными номерами.
3. `x-bar cli connect <номер>` — туннель в этом терминале; в другом терминале:
   ```bash
   curl --socks5 127.0.0.1:10808 https://ifconfig.me
   ```
   Ожидаемо: внешний IP — сервера, а не провайдера.
4. `Ctrl+C` → туннель остановлен, порты закрыты: `ss -ltnp | grep -E '10808|10809'` пуст.
5. Системный прокси (GNOME) после `Ctrl+C`:
   ```bash
   gsettings get org.gnome.system.proxy mode   # none
   ```
6. TUN: с выданными `cap_net_admin,cap_net_raw` на `core/xray` `connect` использует TUN;
   без capabilities — просит переключиться на режим «Прокси».

## 5. Прокси-режим (US1)

1. «Добавить провайдера» → URL подписки Bar-Com → «Сохранить».
2. Выбрать узел → «Подключиться» (режим «Прокси»).
3. Проверить:
   ```bash
   ss -ltnp | grep -E '10808|10809'
   curl -x socks5h://127.0.0.1:10808 https://ifconfig.me
   ```
4. «Отключиться» → порты закрыты, `app.log` содержит `disconnect`.
5. Перезапустить → профиль и выбранный узел на месте.

Ожидаемо: состояние «Подключено» соответствует реальному процессу xray; при
`systemProxy=true` и `httpInbound=false` порт 10809 **не** открывается — это дефект,
который закрывает `ensureHttpInbound` (см. tasks).

## 6. TUN (US2)

1. Настройки → «Настройки туннеля» → включить TUN. Должен появиться диалог с
   объяснением `cap_net_admin,cap_net_raw` и кнопкой «Выдать права».
2. Нажать, ввести пароль polkit.
3. ```bash
   getcap /opt/x-bar/lib/app/resources/core/xray
   ```
   Ожидаемо: `cap_net_admin,cap_net_raw+ep`.
4. Подключиться в TUN; `ip addr show X-BAR`, `ip route` — трафик через интерфейс.
5. Отменить `pkexec` при следующей попытке → состояние «Ошибка», точная причина,
   приложение остаётся в прокси-режиме; `settings.useTun` не подменяется.

Если `/dev/net/tun` нет: TUN `Unsupported`, прокси работает.

## 7. Системный прокси (US3)

GNOME:
```bash
gsettings get org.gnome.system.proxy mode
gsettings get org.gnome.system.proxy.http host
gsettings get org.gnome.system.proxy.http port
```
После включения: `manual`, `127.0.0.1`, `10809`; после выключения: `none`.

KDE:
```bash
kreadconfig6 --file kioslaverc --group 'Proxy Settings' --key ProxyType
```
Ожидаемо: `1` (manual) и `httpProxy=http://127.0.0.1 10809`; выключение → `0`.

Если CLI нет: UI показывает предупреждение, локальный прокси продолжает работать.

## 8. Автозапуск (US3)

```bash
cat ~/.config/autostart/x-bar.desktop
```
Ожидаемо: `Exec="/opt/x-bar/bin/x-bar" --tray` (путь абсолютный, кавычки), `Hidden=false`,
`X-GNOME-Autostart-enabled=true`. После повторного входа — окно/трей.

## 9. Обновление (US4)

1. Собрать версию N+1, опубликовать тег `vN+1` (см. release contract).
2. На версии N: «О приложении» → «Проверить обновления» → «Обновить».
3. Ожидаемо: выбран Linux-ассет (не `.msi`); SHA-256 совпал; helper ждёт PID; после
   перезапуска `update-result.txt` прочитан, toast «X-BAR обновлён до N+1», версия в
   «О приложении» — N+1.
4. Смоделировать сбой (битый SHA/архив): старая версия запускается, toast с кодом.

Проверка выбора:
```bash
grep -E 'chooseUpdateAsset|LINUX_DEB|LINUX_TAR_GZ' ~/.config/X-BAR/logs/app.log
```

## 10. Помощник (US5)

1. Настройки → «Помощник» → «Скачать (…)».
2. Ожидаемо: скачан `llama-*-bin-ubuntu-x64.tar.gz`, распакован `llama-server`,
   `chmod +x`, сервер слушает локальный порт, ответ отображается.
3. Удалить бинарник из архива (тест) → «В архиве нет llama-server», без падения.

## 11. Регрессия Windows

```powershell
.\gradlew.bat -g C:\gradle-home test
& ".\build\compose\binaries\main\X-BAR\X-BAR.exe" --smoke-test
```
Плюс вручную: MSI-обновление, UAC, системный прокси, автозапуск, TUN — без изменений.
`%APPDATA%\X-BAR\profile.json` и `update-result.txt` на месте.

## 12. CI

- `ci.yml`: `build` (windows+linux, тесты), `distributable` (сборка + smoke), `metadata`.
- `release.yml`: `windows` + `linux` → `publish`; в релизе ровно 4 пакета + `SHA256SUMS.txt`.
- Проверить, что Linux-пакет не содержит `xray.exe`/`wintun.dll`, Windows — Linux-`xray`.

## Известные ограничения v1.1.0

- Per-app на Linux недоступен (секция скрыта/пояснение); остальные правила TUN работают.
- Wayland-трей — best-effort; отсутствие не ломает окно.
- Автоматический системный прокси только GNOME/KDE; универсальный `http_proxy` не
  настраивается.
- ARM/RPM/Flatpak/Snap — вне области.
- Живые `pkexec`/UAC-диалоги в CI не нажимаются; TUN проверяется на VM вручную.
