# X-BAR Desktop

![Windows 10/11](https://img.shields.io/badge/Windows-10%2F11-0078D6?logo=windows&logoColor=white)
![Linux x86_64](https://img.shields.io/badge/Linux-x86__64-FCC624?logo=linux&logoColor=black)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Compose%20Desktop-Material%203-4285F4)
![Version](https://img.shields.io/badge/version-1.2.5-A78BFA)
[![CI](https://github.com/Konstantine863/x-bar-desktop/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Konstantine863/x-bar-desktop/actions/workflows/ci.yml)

Клиент доступа к сети через Xray для Windows и Linux: одна подписка, один провайдер, общий интерфейс на Compose Desktop.
Порт Android-клиента [X-BAR](https://github.com/Konstantine863/x-bar) на нативный десктопный стек.
Репозиторий: [Konstantine863/x-bar-desktop](https://github.com/Konstantine863/x-bar-desktop), релизы — [v1.2.5](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.5).

Скачать последнюю версию для Windows: [X-BAR-windows-setup.msi](https://github.com/Konstantine863/x-bar-desktop/releases/latest/download/X-BAR-windows-setup.msi).

Состояние: туннель через ядро Xray (Windows — `xray.exe`, Linux — `xray`), режимы «Прокси» и «TUN», подписки, пинг и трафик, трей, автозапуск, системный прокси, обновления из приложения, Hysteria2 и фрагментация TLS, «Прокси для приложений» на Windows, ссылки `xbar://` и помощник с локальной моделью (скачивается по требованию и в сборку не входит).
Рамка проекта и принципы — [.specify/memory/constitution.md](.specify/memory/constitution.md), спеки — в `specs/`.

## Скриншоты

| Главный экран | Настройки | Помощник |
|:---:|:---:|:---:|
| ![Главный экран](docs/screenshots/main.png) | ![Настройки](docs/screenshots/settings.png) | ![Помощник](docs/screenshots/assistant.png) |

Данные на снимках демонстрационные: провайдер, группы и узлы заменены на нейтральные.

## Преимущества

- **Полный контроль над подпиской, а не просто «вставить ссылку».** Понимаются ключи `app-management`: сворачивание провайдеров, сортировка, автоподключение, пинг при открытии, интервал обновления, mux, скрытие настроек и URL, per-app список. Ручной выбор пользователя имеет приоритет над подпиской и запоминается отдельными флагами (`*_explicit`), поэтому обновление подписки не перетирает настройки.
- **Два режима работы сети.** «Прокси» — локальный SOCKS/HTTP без прав администратора. «TUN» — весь трафик через виртуальный интерфейс; на Windows это `wintun.dll` и подтверждение UAC, на Linux — capabilities ядра и подтверждение polkit. Без согласия пользователя приложение остаётся на прокси.
- **Один код — две платформы, один релиз.** Общий Kotlin/Compose UI, общий профиль и одна версия; тег `vX.Y.Z` публикует MSI, Windows-zip, Linux deb и Linux tar.gz с общим `SHA256SUMS.txt`.
- **Прокси для приложений на уровне ядра (Windows).** Правила `process` в конфиге Xray: выбранные программы идут через VPN, остальные — напрямую (или наоборот). Смена списка перезапускает ядро, не требуя ручного переподключения. В Linux-версии управление приложениями недоступно — секция скрыта с пояснением.
- **Локальный помощник без облака.** Диагностика по журналу за час/день/неделю или всё время и по настройкам работает без модели; кнопки «Отправить все ошибки» и «Отправить весь лог» передают модели выбранный срез журнала. При желании скачиваются GGUF-модели Qwen2.5 0,5/1,5/3/7 млрд (включая Coder) и `llama-server` — по требованию, в сборку не входят; запросы не уходят на сторонние API.
- **Нативный интерфейс, а не веб-обёртка.** Kotlin + Compose Desktop: темы, акцент, размеры шрифта и окна, фиксация поверх окон, анимация переходов, флаги стран, трей, автозапуск. Анимации привязаны ко времени, поэтому на 120–200 Гц остаются плавными.
- **Совместимость с Xray.** VLESS, VMess, Trojan, Shadowsocks, SOCKS, Hysteria2; TLS и REALITY, gRPC/WebSocket, фрагментация TLS-рукопожатия и остальные схемы Xray 26.11.9. Ядро обновляется отдельно от интерфейса.
- **Обновления ставятся из приложения.** При запуске (если включено автообновление) и по кнопке проверяется последний релиз GitHub; пакет скачивается с проверкой SHA-256 и устанавливается только после действия пользователя: MSI с подтверждением UAC на Windows, deb через `pkexec dpkg -i` или замена портативной копии на Linux. После перезапуска приложение показывает результат установки и проверяет версию.
- **Своя ссылка `xbar://`.** При первом запуске приложение регистрирует обработчик ссылок в профиле пользователя (Windows — `HKCU\Software\Classes\xbar`, Linux — `~/.local/share/applications/x-bar-url.desktop` и `mimeapps.list`). Ссылка `xbar://import?url=<закодированный https-адрес подписки>` или `xbar://import/<ссылка подписки>` открывает окно и сразу добавляет подписку; `xbar://open` просто открывает X-BAR. Если приложение уже запущено (в том числе в трее), второй экземпляр передаёт ссылку работающему окну. При добавлении подписки по ссылке провайдера есть кнопка «Вставить» на всю ширину: она сразу сохраняет http(s)-ссылку из буфера обмена, а если её нет, сообщает «В буфере обмена нет ссылки»; на экране добавления подписки кнопки вертикальные на всю ширину.
- **Предсказуемость и приватность.** Модульные тесты, спецификация и конституция проекта, воспроизводимые MSI, Windows-zip, deb и tar.gz. Профиль локально — `%APPDATA%\X-BAR` или `~/.config/X-BAR` — с резервными копиями и валидацией настроек. Собственной телеметрии нет: сеть нужна для подписки, проверки обновлений и загрузки модели.

**Ограничения:** MSI не подписан (SmartScreen предупредит), модель помощника скачивается отдельно (~0,4–4,7 ГБ), AmneziaWG на десктопе не поддерживается (нужен отдельный движок). TUN требует повышения прав (UAC на Windows, capabilities на Linux); в Linux TUN работает только для deb-установки, портативная копия в домашнем каталоге его не предлагает. «Прокси для приложений» в Linux-версии недоступен. Трей на Wayland — best-effort: без трея окно продолжает работать.

## Платформы

| | Windows 10/11 x64 | Linux x86_64 |
| --- | --- | --- |
| Установка | MSI или портативный zip | deb (Ubuntu/Debian) или портативный tar.gz |
| Лаунчер | `X-BAR.exe` | `x-bar` (deb: `/opt/x-bar/bin/x-bar`) |
| Ядро | `core/xray.exe` + `core/wintun.dll` | `core/xray`; wintun не используется |
| TUN | UAC, адаптер через `wintun.dll` | `cap_net_admin,cap_net_raw` на `core/xray` (postinst или `pkexec`) |
| Системный прокси | WinINet/реестр | GNOME/KDE через `gsettings`/`kwriteconfig`; иначе предупреждение |
| Автозапуск | реестр Windows | `~/.config/autostart/x-bar.desktop` |
| Ссылка `xbar://` | `HKCU\Software\Classes\xbar` | `~/.local/share/applications/x-bar-url.desktop` + `mimeapps.list` |
| Профиль и журналы | `%APPDATA%\X-BAR` | `~/.config/X-BAR` (или `$XDG_CONFIG_HOME/X-BAR`) |
| Обновление | MSI с подтверждением UAC | deb через `pkexec dpkg -i`; tar.gz — замена портативной копии |
| Прокси для приложений | да | нет |

## Стек

| | |
| --- | --- |
| Язык | Kotlin 2.1.21 |
| UI | Compose Multiplatform Desktop 1.7.3 (Material 3) |
| JDK | 21 (Gradle toolchain) |
| Сборка | Gradle wrapper 9.6.0 |
| Артефакты | MSI + Windows zip; Linux deb + tar.gz; `packageName` — `X-BAR` для Windows и `x-bar` для Linux; версия 1.2.5 |
| Ядро | Xray 26.11.9: `core/xray.exe` + `core/wintun.dll` (Windows), `core/linux/xray` x86_64 (Linux) |

## Структура

```
src/main/kotlin/xbar/desktop/
  Main.kt        точка входа: окно, трей, выход/закрытие
  model/         AppModel: состояние сеанса, настройки, узлы, пинг
  core/          xray: конфиг (XrayConfig), процесс (XrayCore), статистика, помощник и модель
  data/          пути, профиль и настройки, бэкап, журнал
  platform/      выбор платформы и Linux-реализации: пути XDG, TUN capabilities, GNOME/KDE, автозапуск
  win/           Windows: права администратора, системный прокси, автозапуск
  ui/            Compose-экраны, строки, тема
  sub/           подписка: HTTP, base64, разбор VLESS → узлы
src/main/resources/   icon.ico (Windows), icon.png (Linux), шрифты
core/
  common/        geoip.dat, geosite.dat, LICENSE
  windows/       xray.exe, wintun.dll, LICENSE-Wintun, xray_no_window.*
  linux/         xray (x86_64) + LICENSE
src/test/kotlin/      JUnit 5: подписка, конфиг, правила помощника, per-app, платформенный слой, настройки
specs/                артефакты спек-кита: spec.md, plan.md, tasks.md
.specify/             конституция, шаблоны и скрипты spec-kit
```

Правило раскладки: `Main.kt` — единственный файл в корне пакета, остальная логика живёт в подпакетах по назначению. Платформенные различия изолированы в `platform/` и `win/`: UI и модель не содержат ветвлений по имени ОС.

## Сборка

Windows:

```powershell
.\gradlew.bat run                  # запуск окна из исходников
.\gradlew.bat createDistributable  # портативная сборка: build/compose/binaries/main/app/X-BAR
.\gradlew.bat packageMsi           # MSI: build/compose/binaries/main/msi/X-BAR-1.2.5.msi
.\gradlew.bat portableZip          # zip: dist/X-BAR-1.2.5-win-x64-portable.zip
.\gradlew.bat test                 # модульные тесты (JUnit 5)
```

Linux (Ubuntu 22.04/24.04, JDK 21 с `jpackage`):

```bash
./gradlew run                        # запуск окна из исходников
./gradlew createDistributable        # app image: build/compose/binaries/main/app/x-bar
./gradlew packageDeb                 # deb: build/compose/binaries/main/deb/x-bar_1.2.5_amd64.deb
./gradlew linuxPortable              # tar.gz: build/compose/binaries/main/X-BAR-1.2.5-linux-x64-portable.tar.gz
xvfb-run -a ./gradlew test           # тесты с виртуальным дисплеем
```

Особенности окружения:

- В системе может быть только одна JDK (например, JBR 25 из Android Studio), а проекту нужна 21. Поэтому в `settings.gradle.kts` подключён `org.gradle.toolchains.foojay-resolver-convention 1.0.0` — Gradle сам скачает JDK 21. Версия 0.9.0 на Gradle 9.6 падает (`JvmVendorSpec.IBM_SEMERU`).
- Пакетирование запускать на JDK 21 (`JAVA_HOME` = скачанный Gradle'ом Adoptium): у JBR 25 нет `jpackage`. В CI переменная `X_BAR_JDK` выставляется из `JAVA_HOME`.
- WiX для MSI ставить не нужно — плагин сам скачивает `wix311-binaries`. Для deb на Linux нужны штатные `dpkg-deb` и `tar`.
- `androidx.*` резолвится из Google Maven (`google()`); `maven.pkg.jetbrains.space` больше не существует.
- Первый запуск тянет дистрибутив Gradle 9.6.0 и зависимости Compose — нужна сеть. UI-тесты запускаются под `xvfb-run`.

## CI и релизы

Каждый push в `main` и каждый pull request запускают [`ci.yml`](.github/workflows/ci.yml) на `windows-latest` и `ubuntu-22.04`. Пять обязательных чеков:

1. **Build & unit tests** — Windows, JDK 21, `gradlew test`; при падении отчёты тестов уходят артефактом.
2. **Build & unit tests (Linux)** — `ubuntu-22.04`, JDK 21, `xvfb-run -a ./gradlew test`; отчёты тестов — артефактом при падении.
3. **Distributable smoke** — Windows: `createDistributable`, раскладка образа, наличие `xray.exe`/`wintun.dll` и отсутствие Linux-`xray`.
4. **Distributable smoke (Linux)** — `createDistributable` + `packageDeb` + `linuxPortable`; состав проверяется через `dpkg-deb -c` и `tar -tzf` (нет `xray.exe`/`wintun.dll`, есть `core/xray`, postinst с `setcap`); `--smoke-test` app image, установленного deb и распакованного tar.gz.
5. **Release metadata** — [`scripts/ci/Test-CiWorkflow.ps1`](scripts/ci/Test-CiWorkflow.ps1): версия, двуязычные заметки, пять имён чеков, контракт workflow, README.

Все пять имён должны быть обязательными контекстами branch protection для `main`; иначе PR не мержится. Значок CI — в шапке README.

`main` защищён: прямые push запрещены, изменения идут через ветку и pull request, мерж только merge-коммитом. Полные правила — [docs/AGENT-WORKFLOW.md](docs/AGENT-WORKFLOW.md).

Релиз: версия поднимается отдельным коммитом в `build.gradle.kts` и `ui/AppVersion.kt`, двуязычные заметки кладутся в `docs/releases/v<version>.md`, после зелёного PR ставится тег `vX.Y.Z` на merge-коммит. [`release.yml`](.github/workflows/release.yml) проверяет совпадение тега и версии, собирает пакеты в job'ах Windows и Linux и публикует GitHub Release только после успеха обоих (`publish` с `needs: [windows, linux]`). В релизе ровно четыре пакета и `SHA256SUMS.txt`, пересчитанный из фактических файлов и проверенный через `sha256sum --check`. MSI не подписывается — SmartScreen и UAC остаются.

## Установка на Linux

### deb

```bash
sudo apt install ./x-bar_1.2.5_amd64.deb
x-bar
```

Пакет ставится в `/opt/x-bar`, ярлык — `/usr/share/applications/x-bar.desktop`. Приложение работает от обычного пользователя; пароль спрашивается только на установку пакета. Для TUN пакет тянет зависимости `pkexec` (или `policykit-1` на старых системах) и `libcap2-bin`; если какого-то инструмента нет, экран TUN и установщик обновлений подсказывают `sudo apt-get install pkexec libcap2-bin`.

| Что | Где |
| --- | --- |
| Лаунчер | `/opt/x-bar/bin/x-bar` |
| Ядро Xray | `/opt/x-bar/lib/app/resources/core/xray` |
| Профиль | `~/.config/X-BAR/profile.json` |
| Журналы | `~/.config/X-BAR/logs/app.log` |
| Удаление | `sudo apt remove x-bar` (профиль в `~/.config/X-BAR` остаётся) |

### Портативный tar.gz

```bash
tar -xzf X-BAR-1.2.5-linux-x64-portable.tar.gz -C "$HOME/Applications"
"$HOME/Applications/X-BAR/bin/x-bar"
```

Root не нужен; профиль и журналы — в `~/.config/X-BAR`. Портативная копия не предлагает TUN: её `core/xray` лежит в домашнем каталоге и доступен на запись, поэтому capabilities на нём были бы локальной root-эскалацией.

### Локальные порты

Ядро слушает только loopback — наружу эти порты не открываются.

| Порт | Назначение |
| --- | --- |
| 10808 | SOCKS5 — для приложений с ручной настройкой прокси |
| 10809 | HTTP — на него указывает системный прокси в режиме «Прокси» |
| 10085 | stats API ядра — только для статистики в интерфейсе |

Порты SOCKS и HTTP меняются в настройках. При включённом системном прокси X-BAR направляет систему на HTTP-порт (10809) и снимает настройку при отключении; порт 10085 служебный и для проксирования не используется.

### TUN и capabilities

TUN на Linux запускает ядро с `cap_net_admin,cap_net_raw`. Если deb postinst смог выдать права:

```bash
getcap /opt/x-bar/lib/app/resources/core/xray
# /opt/x-bar/lib/app/resources/core/xray cap_net_admin,cap_net_raw+ep
```

Экран TUN проверяет, что `pkexec` и `/usr/sbin/setcap` доступны. Если строки `getcap` нет, приложение показывает причину и кнопку «Выдать права»; по нажатию выполняет `pkexec setcap cap_net_admin,cap_net_raw+ep <core>/xray` и повторно проверяет права. Отказ polkit оставляет приложение в режиме «Прокси» с точной причиной; вывод `pkexec`/`setcap` при кодах 126/127 пишется в журнал. GUI никогда не запускается под root. Живой TUN в CI не проверяется: в Actions нет polkit-сессии и прав CAP_NET_ADMIN, поэтому его проверяют вручную на Ubuntu VM. Если окружение не позволяет TUN, приложение остаётся в прокси-режиме и объясняет почему.

## Консоль (Linux)

Консольный режим — для серверов и минимальных систем, где нет рабочего стола: без окна, но с тем же профилем, ядром и настройками, что у GUI.

```bash
x-bar cli add <url>            # добавить/загрузить подписку по ссылке
x-bar cli list                 # провайдеры, группы и серверы со сквозными номерами
x-bar cli connect <номер|имя>  # подключиться и держать туннель в этом терминале
x-bar cli help                 # справка
```

Пример `x-bar cli list`:

```text
Провайдеры: 1, узлов: 2
1. BAR-COM — 2 узла
   [1] ОСНОВНЫЕ · Основные подключения · VLESS · example.com:443
   [2] ОСНОВНЫЕ · Резерв · VLESS · example.org:443
```

Подключение — по сквозному номеру из `[N]` или точному имени (регистронезависимо): `x-bar cli connect 2` или `x-bar cli connect "Резерв"`. Трафик идёт, пока терминал открыт; `Ctrl+C` отключает туннель. В режиме TUN (если в настройках он выбран) ядро запускается только при выданных capabilities `cap_net_admin,cap_net_raw`; иначе CLI просит режим «Прокси». При включённом системном прокси (GNOME/KDE) CLI включает его на время работы и восстанавливает при `Ctrl+C`. Порты по умолчанию — SOCKS5 `127.0.0.1:10808` и HTTP `127.0.0.1:10809`; значения берутся из настроек.

Ограничения:

- только Linux: в Windows-сборке `cli` отвечает «CLI доступен только в Linux» и завершается с кодом 1;
- `add` и `connect` требуют закрытого GUI — приложение одно на пользователя (InstanceLock), при запущенном окне CLI выводит понятную ошибку;
- `add` сохраняет подписку в тот же профиль, что и GUI: `~/.config/X-BAR` или `$XDG_CONFIG_HOME/X-BAR`.

## Готовые дистрибутивы

`dist/` (в git не попадает):

| Файл | Что внутри |
| --- | --- |
| `X-BAR-1.2.5.msi` | установщик Windows, ставит в `Program Files\X-BAR` вместе с рантаймом JRE 21 |
| `X-BAR-1.2.5-win-x64-portable.zip` | портативная Windows-сборка: распаковать и запустить `X-BAR\X-BAR.exe` |
| `x-bar_1.2.5_amd64.deb` | Linux-установщик в `/opt/x-bar`, ярлык и postinst с capabilities; `core/xray` исполняемый (0755), зависимости `pkexec | policykit-1, libcap2-bin` |
| `X-BAR-1.2.5-linux-x64-portable.tar.gz` | портативная Linux-сборка: распаковать и запустить `X-BAR/bin/x-bar` |
| `SHA256SUMS.txt` | SHA-256 всех четырёх пакетов, формат `<hash>  <file>` |

Проверка скачанного пакета: `sha256sum -c SHA256SUMS.txt` (Windows — `Get-FileHash`).

## Релизы

| Версия | Что изменилось |
| --- | --- |
| [v1.2.5](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.5) | групповой пинг через прокси: выборка до 4 узлов группы замеряется одним временным Xray (у каждого узла свой SOCKS-порт), для `proxy-head`/`proxy-get` — HTTP HEAD/GET (GET читает тело), две попытки режима Double идут параллельно; URL проверки и таймаут пинга (5–30 с) из параметров подписки (`check-url-via-proxy`, `proxy-ping-timeout`), замер группы ограничен 5 с |
| [v1.2.4](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.4) | настройка «Сворачивать в трей» (кнопка закрытия прячет окно в трей); цвет шрифта настроек применяется к меню трея и экрану серверов; чётче текст меню трея (градационное сглаживание вместо LCD-AA); внешний IP запрашивается параллельно с таймаутом 10 с; групповой пинг идёт параллельно (до 8 групп одновременно) |
| [v1.2.3](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.3) | исправлена ошибка «локальный порт занят»: перед запуском ядра проверяются SOCKS/HTTP-порты и порт stats API, занятые порты заменяются свободными и сохраняются в профиль; при перехвате порта между проверкой и запуском — повторная попытка на других портах; тот же подбор в CLI |
| [v1.2.2](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.2) | ссылка `xbar://import/<ссылка>` без параметра `url`; помощник: периоды журнала, отправка всех ошибок и всего лога, 8 моделей Qwen2.5 (включая Coder 0,5–7B) с вкладками «Рекомендуемые/Лёгкие/Тяжёлые», llama-server запускается с контекстом 8192 токенов, число потоков инференса (`-t`) — не больше половины ядер процессора (минимум 1), диагностика, отправляемая модели, ограничена 1200/6000 символами с явной пометкой усечения и приоритетом находок, вкладка «Скачанные», single-flight фоновых запросов с уведомлением трея и пунктом «Помощник» в меню трея, переключатель «Показывать процесс модели» в режиме разработчика; пункт «Лицензии» и `THIRD_PARTY_NOTICES.txt`; проверка обновлений при каждом запуске при включённом автообновлении; подписки: кнопка «Вставить» на всю ширину и вертикальные кнопки на всю ширину на экране добавления; объявление провайдера сохраняет переносы строк, каждая строка по центру; исправлена гонка блокировки единственного экземпляра после перезапуска с UAC (две копии не конфликтуют за локальные порты, при занятом порте понятное сообщение) |
| [v1.2.1](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.1) | исправлена регистрация ссылки `xbar://` в Windows: обработчик записывается через `.reg`, ссылка открывает X-BAR и передаётся уже запущенному экземпляру |
| [v1.2.0](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.2.0) | своя ссылка `xbar://`: открытие окна и импорт подписки из браузера, регистрация в Windows и Linux, передача ссылки уже запущенному приложению |
| [v1.1.2](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.1.2) | исправление TUN на Linux: `getcap` и `pkexec` запускаются по абсолютным путям, `getcap` проверяется до запуска, в журнал пишется фактическая ошибка |
| [v1.1.1](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.1.1) | исправления Linux deb: исполняемый `core/xray` (0755), зависимости pkexec/libcap2-bin, понятные ошибки при отсутствии pkexec/setcap в TUN и автообновлении; tar.gz-обновления не блокируются |
| [v1.1.0](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.1.0) | Linux-порт: deb и tar.gz, общий релиз с Windows, TUN через capabilities, GNOME/KDE, автозапуск, обновления deb/tar |
| [v1.0.4](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.0.4) | проверочный релиз: проверка обновления с 1.0.1 через страницу релизов; код идентичен 1.0.3 |
| [v1.0.3](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.0.3) | исправлено обновление портативной копии: помощник получает папку exe, ставит MSI, копирует файлы обратно и запускает новую версию; устаревший установщик отклоняется |
| [v1.0.2](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.0.2) | настройки подписки применяются при каждом обновлении; объявление провайдера по центру |
| [v1.0.1](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.0.1) | автообновление с установкой MSI, Hysteria2, фрагментация TLS, локи подписки |
| [v1.0.0](https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.0.0) | первый публичный релиз |

## Компоненты ядра

| Файл | Размер | Лицензия |
| --- | --- | --- |
| `core/windows/xray.exe` | 33 МБ | MPL-2.0 (`core/common/LICENSE`) |
| `core/linux/xray` | ~35 МБ | MPL-2.0 (`core/linux/LICENSE`) |
| `core/common/geosite.dat` | 7,4 МБ | часть Xray-core |
| `core/common/geoip.dat` | 2,8 МБ | часть Xray-core |
| `core/windows/wintun.dll` | 0,4 МБ | Prebuilt Binaries License (`core/windows/LICENSE-Wintun`) |

Ядро поставляется готовыми бинарниками и не модифицируется. Windows-сборка получает `xray.exe` и `wintun.dll`, Linux-сборка — только `xray`; чужой бинарник в пакет не попадает (это проверяют CI и релизный workflow). Подробности — [NOTICE](NOTICE).

## Прокси для приложений

Отдельного драйвера перехвата нет: в режиме TUN приложение собирает правила маршрутизации Xray с полем `process` (имена процессов Windows без `.exe`). Режим «Вкл» отправляет отмеченные приложения через узел, «Обход» — напрямую, инверсия меняет выбор. Правила действуют только в TUN; в режиме прокси список сохраняется, но не применяется. Изменение списка на подключённом TUN перезапускает ядро. В Linux-версии каталог Windows-приложений и `process`-правила не проверены, поэтому секция скрыта с пояснением; остальные правила TUN работают.

## Ключи подписки (app-management)

Параметры, которые шлёт панель, теперь действуют, а не просто показываются: сортировка и вид пинга (`subscriptions-sort-type`, `ping-type`, `ping-result`), пинг при открытии списка и при подключении, автообновление (`Profile-Update-Interval` + `auto_update`), автоподключение (`subscription-autoconnect`), готовый конфиг (`custom-tunnel-config`, `rawConfigs` группы), исключения из TUN (`exclude-local-networks-enable`, `exclude-routes`) и «Прокси для приложений» (`per-app-proxy-*`).

Правило одно: **ручной выбор пользователя > параметр подписки > умолчание**. Явность выбора хранят флаги `*_explicit` и `per_app_chosen` в `settings.json`; у старых профилей они доопределяются при чтении (значение, отличное от умолчания, считается выбором). Маршрут из подписки можно отключить переключателем в «Настройки → Ключи подписки».

Не реализуемо на десктопе и пишется только в журнал: `include-all-networks-enable=false` (TUN всегда маршрутизирует `0.0.0.0/0`) и `tun-enable` (режим TUN на десктопе выбирает пользователь).

## Локальный помощник

Помощник отвечает по правилам (журнал, состояние туннеля, настройки) и, если скачана модель, — через локальный `llama-server`. Модель и бинарник **не входят** в пакеты: они скачиваются на экране «Помощник» по команде, в `%APPDATA%\X-BAR\assistant\{bin,models}` на Windows и `~/.config/X-BAR/assistant/{bin,models}` на Linux. Бинарник — `llama-server.exe` (Windows) или `llama-server` из `llama-*-bin-ubuntu-x64.tar.gz` (Linux).

| Модель | Файл | Примерно |
| --- | --- | --- |
| 0,5B | `qwen2.5-0.5b-instruct-q4_k_m.gguf` | 420 МБ |
| 0,5B Coder | `qwen2.5-coder-0.5b-instruct-q4_k_m.gguf` | 420 МБ |
| 1,5B | `qwen2.5-1.5b-instruct-q4_k_m.gguf` | 1,1 ГБ |
| 1,5B Coder | `qwen2.5-coder-1.5b-instruct-q4_k_m.gguf` | 1,1 ГБ |
| 3B | `qwen2.5-3b-instruct-q4_k_m.gguf` | 2,0 ГБ |
| 3B Coder | `qwen2.5-coder-3b-instruct-q4_k_m.gguf` | 2,0 ГБ |
| 7B | `Qwen2.5-7B-Instruct-Q4_K_M.gguf` | 4,7 ГБ |
| 7B Coder | `Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf` | 4,7 ГБ |

В карточке модели доступны вкладки «Рекомендуемые» (1,5B, 1,5B Coder, 3B, 7B), «Лёгкие» (0,5B/1,5B и их Coder-варианты) и «Тяжёлые» (3B/7B и их Coder-варианты). Сервер слушает `127.0.0.1:18080`…`18089`, при выходе приложения останавливается. Сеть нужна только для загрузки.

llama-server запускается с контекстом 8192 токенов, число потоков инференса (`-t`) — не больше половины ядер процессора (минимум 1). Диагностика, отправляемая модели, ограничена 1200/6000 символами с явной пометкой усечения и приоритетом находок. Скачанные модели лежат на вкладке «Скачанные»; фоновые запросы выполняются single-flight, о завершении уведомляет трей, в меню трея есть пункт «Помощник». В режиме разработчика — переключатель «Показывать процесс модели» и хвост журнала llama-server.

## Обновления

Проверка идёт при запуске (если включено автообновление) и по кнопке «Проверить» в настройках. Последний релиз берётся из GitHub Releases (`repo_url`, по умолчанию `Konstantine863/x-bar-desktop`); ассет выбирается по платформе и типу установки, скачивается с проверкой размера и SHA-256, прогресс виден в настройках.

- **Windows:** MSI скачивается в `%APPDATA%\X-BAR\updates`; «Установить» запускает помощник PowerShell, который ждёт выхода X-BAR, ставит MSI с запросом UAC, проверяет код возврата и версию установленного `X-BAR.exe`, после чего запускает приложение и показывает результат. Портативная копия получает установленные файлы обратно.
- **Linux deb:** пакет скачивается в `~/.config/X-BAR/updates`; «Установить» запускает `pkexec dpkg -i` после выхода приложения, postinst заново выдаёт capabilities и права 0755 на `core/xray`, затем новая версия запускается и показывает результат. Если `pkexec` не найден, установка не стартует и приложение сразу показывает, что установить.
- **Linux tar.gz:** портативная копия распаковывается в staging и заменяется после выхода приложения; `core/xray` сохраняет исполняемый бит, capabilities молча не выдаются.

Результат установки — общий `update-result.txt` (`ok/code/version`, при ошибке ещё `message`): «обновлён до …» или «не установилось, код …: причина». Скачанный пакет не новее текущей версии удаляется. Подпись MSI отсутствует, поэтому Windows покажет предупреждение SmartScreen и запрос UAC.

## Что перенесено из Android 1.0.12–1.0.14

Android-версия ушла с 1.0.8 на 1.0.14; на десктоп перенесены сетевые и интерфейсные изменения, которые имеют смысл на обеих платформах:

- Hysteria2 (URI `hysteria2://`/`hy2://`, VLESS с `type=hysteria`, панельные JSON-конфиги; TLS/REALITY-поля, `sni`, `insecure`, `obfs=salamander`).
- Фрагментация TLS из подписки (`fragmentation-enable/length/interval/packets`): валидные параметры панели важнее локальных, в настройках появился диалог с проверкой формата.
- Блокировки из подписки: `subscriptions-collapse=0` не даёт свернуть провайдера, `subscriptions-pin` блокирует закрепление.
- Срок хранения журнала (1/3/7/14/30 дней, по умолчанию 7) с чисткой `app.log`/`app.log.1` и сохранением стектрейсов.
- Автообновление приложения (см. выше) — в Android это `UpdateManager`, на десктопе MSI или deb/tar.gz.
- Ссылка `xbar://import/<ссылка>` (путь вместо параметра) и помощник: периоды журнала «Час/День/Неделя/Всё», кнопки «Отправить все ошибки» и «Отправить весь лог», каталог из 8 моделей с вкладками «Рекомендуемые/Лёгкие/Тяжёлые».

Осознанно не переносится: AmneziaWG (нужен нативный `amneziawg-go`; в десктопной сборке нет отдельного движка), Android-уведомления в фоне, ARM-модели помощника и Android-специфичные исправления (TV-режим, шаринг, 32-битные сборки, тема при старте).

## Флаги стран

Windows не рисует эмодзи-флаги, поэтому бейдж страны рисуется кодом (`ui/components/Flags.kt`) по настоящей раскладке: горизонтальные и вертикальные полосы, скандинавский крест (Финляндия, Швеция, Норвегия), швейцарский крест, кантон США, треугольник Чехии, юнион-джек и полумесяц Турции. Код берётся из эмодзи в названии группы или из слова-кода (RU, PL, …); неизвестная страна — серая плашка. На Linux эмодзи-флаги работают, если в системе есть цветной шрифт эмодзи; иначе используется та же рисованная раскладка.

## Оформление окна

- Заголовок нативного окна на Windows красится в тёмный цвет по теме (DWM, `win/TitleBar.kt`), иначе Windows рисует белый заголовок поверх тёмного интерфейса. На Linux заголовок остаётся системным — JNA/DWM-вызовы не выполняются.
- Переходы между экранами анимируются: новый экран въезжает сбоку с плавным появлением, назад — в обратную сторону (`AnimatedContent` в `Main.kt`, 240 мс). Настройки анимации не имеют — она включается/выключается вместе с системным «Уменьшить движение» (Windows).
- Трей: AWT на обеих платформах; на Wayland без поддержки трея иконка не создаётся, окно продолжает работать.

## Поддержать проект

X-BAR развивается как открытый проект. Если вы хотите поддержать его разработку, можно отправить средства на адрес, общий для сетей Ethereum и BNB Smart Chain:

- **Мой адрес в сети Ethereum для получения:** `0xF7740eed62dB7876fcBf7F82EbAD838bB51D91dA`
- **Мой адрес в сети BNB Smart Chain для получения:** `0xF7740eed62dB7876fcBf7F82EbAD838bB51D91dA`

Отправляйте только активы в соответствующих сетях (Ethereum / BNB Smart Chain). Перед переводом проверьте адрес и сеть в кошельке.

## Лицензия

GPL-3.0 — см. [LICENSE](LICENSE). Компоненты и их лицензии — в [NOTICE](NOTICE); в приложении есть пункт «Лицензии», а полный перечень сторонних лицензий приложен файлом `THIRD_PARTY_NOTICES.txt`.
