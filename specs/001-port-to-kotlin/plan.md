# Implementation Plan: Полный перенос Android-приложения X-BAR на Windows

**Branch**: `001-port-to-kotlin` | **Date**: 2026-12-10 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/001-port-to-kotlin/spec.md`; эталон паритета — приложение А (`appendix-a-ui-parity.md`) и четыре отчёта инвентаризации в `docs/android-parity/`. Эталон кода — Android X-BAR 1.0.8 (`C:\X-BAR`, только чтение).

## Summary

Перенести Android-приложение X-BAR 1.0.8 (Kotlin/Compose, `VpnService` + `libv2ray`) в Windows-приложение Kotlin/Compose Desktop в модуле `C:\X-BAR-desktop`. Интерфейс повторяет эталон по приложению А: список групп серверов как главный экран, 24 темы, семь вложенных экранов настроек, журналы, помощник по правилам, экран разработчика. Ядро — готовый `core\xray.exe` с `wintun.dll`: конфигурация синтезируется по правилам эталона (stats, mux, fragment, sniffing, balancer-каскад); TUN поднимается inbound-ом `tun`, режим прокси дополняется системным прокси Windows. Переключатель «прокси / TUN» взят из WPF-версии 1.0.0 и перенесён под шапку. Прокси для приложений применяется в режиме TUN правилами маршрутизации ядра по имени процесса (без отдельного драйвера); помощник получает локальную модель по требованию (llama.cpp CPU + GGUF Qwen2.5, не входят в сборку), правила остаются запасным путём; QR-сканер в объём не входит.

## Technical Context

**Language/Version**: Kotlin 2.1.21 (jvmToolchain 21 через foojay-resolver 1.0.0), Compose Desktop 1.7.3, Gradle 9.6.0, один модуль, Kotlin DSL. Для `jpackage` нужен полный JDK 21 (`javaHome = System.getenv("X_BAR_JDK") ?: ~/jdk21/jdk-21.0.13.1+2`): в JBR из Android Studio нет `jpackage.exe`.

**Primary Dependencies**: Compose Desktop currentOs + material3 + materialIconsExtended; kotlinx-serialization-json 1.8.1; kotlinx-coroutines-swing 1.8.0; JNA + jna-platform 5.14.0 (реестр, wininet, shell32). Сеть — `java.net.HttpURLConnection` (подписка, обновления) и `java.net.http.HttpClient` (загрузка модели помощника, запросы к локальному llama-server); статистика ядра — CLI `xray.exe api statsquery`. Новых тяжёлых зависимостей нет: okhttp, ktor, Gson не берём.

**Storage**: `%APPDATA%\X-BAR` — `profile.json` (версия 1: провайдеры, узлы, выбранный узел, pending-подключение и все настройки; ключи настроек в snake_case, как в DataStore эталона), `run.json` (рабочий конфиг ядра), `hwid.txt`, `instance.json` (единственный экземпляр), `logs\app.log` (ротация 2 МБ), `logs\xray.log`. `settings.json` оставлен как файл WPF-версии: читается один раз для миграции, ключи порта пишутся только в `profile.json`. Ядро и бинарники — `core\` в каталоге приложения (`app\resources\core` в установленной копии).

**Testing**: `kotlin("test")` на JUnit 5 Platform (`gradlew test` — 94 теста). Покрыто: разбор подписки (3 формата, метаданные), синтез конфигурации ядра (stats, mux, fragment, sniffing, balancer, TUN, правила per-app по процессам), дельты трафика, настройки и умолчания, бэкап, разбор каталога приложений (tasklist CSV, DisplayIcon), каталог моделей помощника и сборка запроса к llama-server. Живая проверка ядра — `xray.exe run -test -c` на синтезированных конфигурациях. Интерфейс проверяется по приложению А (SC-001) и скриншотами окна.

**Target Platform**: Windows 10/11 x64; JVM 21 внутри дистрибутива (jpackage), внешняя Java не нужна.

**Project Type**: desktop-app, один Gradle-модуль (конституция, «Технические ограничения»).

**Performance Goals**: анимация звёздного фона и прокрутка списка — 60 кадров/с на встроенной графике; простой — не более 5 % CPU и 600 МБ памяти; окно — до 3 с; подключение без UAC — до 1,5 с до «Подключено»; пинг группы укладывается в бюджет эталона (`PING_SERIAL_BUDGET` 9000 мс).

**Constraints**: прокси — без прав администратора; TUN — только с явного согласия и перезапуска через UAC; один экземпляр (второй завершается); MSI (packageName X-BAR) и портативный архив со встроенной JVM; версия продукта 1.0.0 (пользователь m01861); UUID, ссылки и HWID не логируются; интерфейсные тексты — из приложения А дословно; тёмная/светлая палитры задаются через `settingsTheme`, все роли цвета (включая `onSurfaceVariant`) должны быть согласованы по теме.

**Scale/Scope**: 14 экранов (главный, настройки, добавление подписки, подключение, журналы, помощник, dev + 7 вложенных экранов туннеля), 64 функциональных требования, ~61 ключ настроек, 24 темы, 5 протоколов, ~14 000 строк Kotlin.

## Constitution Check

*GATE: пройдено до Phase 0; повторная проверка после Phase 1 и после реализации — ниже фактическое состояние.*

| Принцип | Проверка | Итог |
|---------|----------|------|
| I. Одна подписка — один провайдер | Подписка только по ссылке или импортированному тексту пользователя; встроенных адресов нет; тесты на синтетических данных | PASS |
| II. Состояние туннеля — единственный источник правды | Состояние, трафик и пинг идут из процесса xray и его stats API; моки прежнего `Model` удалены | PASS |
| III. Нативный стек Kotlin/Compose Desktop + xray.exe | Android SDK, AndroidX, WPF и C# не добавлены; Win32 только через JNA; визуальный язык — Android-эталон | PASS |
| IV. Повышение прав только с явного согласия | Диалог согласия → UAC-перезапуск `ShellExecuteW("runas")` с `--autoconnect <узел>`; отказ возвращает прокси; процесс и адаптер не остаются | PASS |
| V. Настройки — данные, а не константы | Всё в `profile.json`, переживает перезапуск; сброс и бэкап по спецификации | PASS |

Ворот, требующих обоснования, нет. Прокси для приложений и локальная модель помощника добавлены инкрементом 2 (m03304): новых зависимостей нет — маршрутизация по процессу уже есть в ядре Xray, а llama.cpp запускается как внешний процесс, скачанный по требованию (FR-018, FR-041, FR-063, FR-064). Осознанное отступление прежнего объёма — без QR-сканера (FR-001, m00962).

## Project Structure

### Documentation (this feature)

```text
specs/001-port-to-kotlin/
├── plan.md              # этот файл
├── research.md          # Phase 0: технические решения
├── data-model.md        # Phase 1: сущности и хранилище
├── contracts/
│   ├── file-formats.md  # profile.json, бэкап, журналы, instance.json
│   └── core-process.md  # запуск xray, конвейер конфигурации, stats через CLI
├── quickstart.md        # Phase 1: сборка, запуск, сценарии SC-001…SC-010
├── checklists/requirements.md
├── spec.md
└── appendix-a-ui-parity.md
```

### Source Code (repository root)

```text
src/main/kotlin/xbar/desktop/
├── Main.kt                     # application {}, окно 420×780, enum Screen, навигация, трей, --autoconnect
├── model/
│   ├── Server.kt               # Server + enum Protocol, TrafficStats
│   ├── Provider.kt             # Provider, Features
│   ├── Managed.kt              # ключи параметров подписки, Category, label()
│   ├── SessionState.kt         # enum SessionState, PingResult
│   └── AppModel.kt             # единственный владелец состояния: профиль, сессия, трафик, пинг, действия
├── data/
│   ├── Paths.kt                # %APPDATA%\X-BAR, coreDir (app/core, app/resources/core, app/app/resources/core)
│   ├── ProfileStore.kt         # Profile + Settings (~60 snake_case полей), атомарная запись, миграция с settings.json
│   ├── BackupManager.kt        # barcom-backup.json, версия 1
│   ├── AppLog.kt               # logs\app.log, ротация, маскирование
│   ├── HwidStore.kt            # hwid.txt, SHA-256 → 32 hex UPPER
│   └── InstanceLock.kt         # instance.json, tryLock
├── core/
│   ├── SubscriptionManager.kt  # 3 формата, метаданные, дедуп, toProvider
│   ├── XrayCore.kt             # buildConfig / buildGroupConfig (порт 1:1)
│   ├── XrayConfig.kt           # конвейер ensureStats → local → mux → socksAuth → TUN
│   ├── XrayRunner.kt           # xray.exe run -c run.json, лог, destroyForcibly
│   ├── StatsClient.kt          # xray.exe api statsquery → дельты
│   ├── PingService.kt          # 5 методов, double = минимум из двух
│   ├── UpdateService.kt        # GitHub releases, сравнение MAJOR.MINOR.PATCH
│   └── AssistantModel.kt       # каталог GGUF, загрузка llama.cpp+модели, llama-server, чат
├── win/
│   ├── Admin.kt                # IsUserAnAdmin, ShellExecuteW runas, selfCommand
│   ├── Autostart.kt            # HKCU …\Run, значение X-BAR
│   ├── InstalledApps.kt        # каталог процессов: tasklist /V + DisplayIcon из реестра
│   └── SystemProxy.kt          # wininet InternetSetOption 39/37
└── ui/
    ├── Strings.kt, AppVersion.kt, TrayIcon.kt
    ├── theme/                  # ThemePalette (24 темы), XbarTheme (settingsTheme, mainTextColor/menuTextColor)
    ├── components/             # Starfield, Common (GradientButton, CompactIconButton, SectionHeader, ToggleRow, ChoiceChip…)
    └── screens/                # ServerList, Connection, AddSubscription, Settings, TunnelScreens,
                                # Logs, Assistant, Dev

src/test/kotlin/xbar/desktop/   # тесты подписки, конфигурации, настроек, бэкапа
src/main/resources/             # icon.png, icon.ico
core/                           # xray.exe, wintun.dll, geoip.dat, geosite.dat → build/appResources/common/core → app\resources\core
scripts/shot.ps1                # DPI-aware снимок окна PrintWindow
```

**Structure Decision**: один Gradle-модуль с пакетами по слоям (model / data / core / win / ui). Ядро дистрибутива кладётся через `syncAppResources` → `appResourcesRootDir` (обязателен подкаталог `common`), а `Paths.coreDir` ищет его в трёх раскладках, поэтому dev-запуск, портативный архив и MSI работают без правки путей.

## Phase 0 и Phase 1

- `research.md`: 20 решений с обоснованием и отклонёнными альтернативами; R17 (применение списка приложений через process-правила ядра) и R18 (локальная модель помощника) переписаны инкрементом 2.
- `data-model.md`: сущности, поля, связи, переходы состояний, карта ключей настроек.
- `contracts/file-formats.md`: `profile.json`, бэкап, журналы, `instance.json`; `contracts/core-process.md`: запуск ядра, конвейер конфигурации, запрос статистики.
- `quickstart.md`: команды сборки и запуска, сценарии проверки SC-001…SC-012.

## Реализация и проверка (Phase 2, tasks.md T001–T098)

- Сборка: `$env:GRADLE_USER_HOME='C:\gradle-home'; .\gradlew.bat compileKotlin|test|createDistributable|release`; для MSI добавить WiX 3.14 в `PATH` (`~/tools/wix314`).
- Артефакты: `dist\X-BAR-1.0.0.msi` и `dist\X-BAR-1.0.0-win-x64-portable.zip`; образ – `build\compose\binaries\main\app\X-BAR` (копия для проверки — `run\X-BAR`, на неё смотрит ярлык рабочего стола).
- Проверено: `test` — 24 теста без падений; `xray run -test` на четырёх конфигурациях; административная установка MSI (`/a … TARGETDIR=`) — 199 файлов, дерево совпадает с образом; запуск установленной и портативной копий (окно, `app.log`, отсутствие процессов xray после выхода).
- Не проверено: интерактивная установка с UAC, TUN на живой сети (нужны права администратора), цифровая подпись.

## Complexity Tracking

| Отклонение | Почему нужно | Почему простое решение отклонено |
|-----------|--------------|----------------------------------|
| JNA-вызовы Win32 вместо готовых библиотек | Нужны реестр, wininet, shell32; JNA разрешён конституцией | Готовые обёртки тянут лишние зависимости и устарели |
| Применение списка приложений через правила ядра, а не драйвер | В Xray-core есть `process`-матчер и Windows-реализация поиска процесса (iphlpapi); работает только в TUN | WinDivert/WFP: служба, подписанный драйвер, перехват и NAT — несоразмерно задаче |
| Модель помощника скачивается во время работы | Модели 0,4–2 ГБ и бинарники llama.cpp нельзя класть в MSI; пользователь выбрал загрузку по требованию (m03304) | Встроенная модель увеличила бы установщик на гигабайты; облачный API нарушил бы «локально и без внешних сервисов» |
| Статистика через `xray.exe api statsquery` | Ядро отдаёт stats по gRPC/h2c; HTTP `GET /stats` молча возвращает пусто (так было и в WPF-версии) | gRPC-клиент тянет зависимости и генерацию; CLI уже в составе ядра |

## Инкремент 2 — Прокси для приложений и помощник с локальной моделью (2026-12-11)

**Запрос**: m03304 — «поставить Прокси для приложений и Помощник с локальной моделью, её в сборе не будет, её нужно скачивать». Оформлен через speckit-plan и speckit-tasks; реализация — Phase 10–12 в tasks.md (T099+).

### Решения

1. **Применение списка приложений** — без нового драйвера: Xray-core имеет поле правила `process` (`infra/conf/router.go`) и Windows-реализацию поиска процесса по локальному сокету (`common/net/find_process_windows.go`, iphlpapi GetExtendedTcpTable/GetExtendedUdpTable). В режиме TUN конфигурация получает правила:
   - `on`: `{inboundTag:[tun], process:[…], balancerTag|outboundTag:<узел>}` и следом `{inboundTag:[tun], outboundTag:direct}`;
   - `bypass`: `{inboundTag:[tun], process:[…], outboundTag:direct}`.
   Правила вставляются после `geoip:private → direct` и до общих правил подписки. В режиме прокси список сохраняется и не применяется (в TUN трафика нет), экран это сообщает.
2. **Каталог приложений** — ключ хранения: имя процесса Windows без `.exe` (как его вернёт `FindProcess`), регистр сохраняется; отображаемое имя — из реестра (DisplayName) или заголовка окна. Источники: `tasklist /V /FO CSV /NH` (процессы с окном) и `reg query … /v DisplayIcon` (установленные программы, у которых найден exe). Записи профиля, которых нет в каталоге, показываются как ненайденные и удаляются.
3. **Модель помощника** — `core/AssistantModel.kt`: каталог трёх GGUF Qwen2.5-Instruct q4_k_m (0.5B / 1.5B / 3B, Hugging Face), скачивание по команде с прогрессом/отменой и проверкой размера; бинарники llama.cpp CPU x64 — из первого релиза GitHub `ggml-org/llama.cpp` с ассетом `llama-*-bin-win-cpu-x64.zip`; хранение — `%APPDATA%\X-BAR\assistant\{bin,models}`; запуск `llama-server.exe` на 127.0.0.1:18080 и чат через `/v1/chat/completions`; остановка при выходе. Без модели — прежние ответы по правилам.
4. **Настройки** — новый ключ `assistant_model` (0.5b|1.5b|3b, умолчание 0.5b); в профиль, бэкап и sanitized-проверку.

### Файлы

| Зона | Файл |
|------|------|
| Правила per-app в конфиге | `core/XrayConfig.kt` (withTun) |
| Каталог приложений | `win/InstalledApps.kt`, `ui/screens/TunnelScreens.kt` |
| Модель: каталог, загрузка, сервер, чат | `core/AssistantModel.kt` (новый) |
| Экран помощника | `ui/screens/AssistantScreen.kt` |
| Настройки | `data/ProfileStore.kt`, `ui/screens/SettingsScreen.kt` |
| Остановка при выходе | `model/AppModel.kt` (shutdown), `Main.kt` |
| Тесты | `src/test/kotlin/xbar/desktop/core/PerAppRoutingTest.kt`, `.../AssistantModelTest.kt`, `.../win/InstalledAppsTest.kt` |

### Артефакты Phase 0/1 инкремента

- `research.md`: R17 и R18 переписаны (решения, обоснование, альтернативы).
- `data-model.md`: поля `per_app_mode`/`per_app_list` (имена процессов), `assistant_model`, сущности «Каталог приложений» и «Модель помощника», файлы `assistant\…`.
- `contracts/core-process.md`: раздел о per-app правилах в TUN; `contracts/assistant-model.md`: источники, каталог, файлы, протокол чата, ошибки.
- `quickstart.md`: SC-011 и SC-012.

### Проверка

- `gradlew.bat test` — новые тесты: правила per-app в TUN (on/bypass, пустой список, отсутствие в прокси), каталог моделей и разбор ответа llama-server, парсинг tasklist CSV и DisplayIcon.
- `gradlew.bat createDistributable`; проверить, что в образе нет `*.gguf` и `llama-server.exe`.
- Живой TUN и скачивание модели — отдельно, с правами администратора и сетью; без них в коде есть честные сообщения об ошибках.
## Инкремент 3 — ключи подписки (2026-12-11)

**Запрос**: m04101 «делай» после аудита m04031: параметры app-management показывались, но не применялись. Реализация повторяет `data/SettingsMerge.kt` Android-эталона.

### Решения

1. **Единая точка слияния** — `model/SettingsMerge.kt`: `sortType`, `pingMethod`, `pingResult`, `providerAutoUpdates`, `autoUpdateMinutes`, `perAppFromSubscription`. Приоритет: выбор пользователя > параметр подписки > умолчание. `subscriptions-sort-type=without` подпиской игнорируется (как на Android).
2. **Явность выбора** — новые поля `sort_type_explicit`, `ping_method_explicit`, `ping_result_explicit`, `per_app_chosen`; UI выставляет их при действии пользователя. Старые профили доопределяются при чтении: ключа нет и значение != умолчания → явный выбор (иначе смена `ping-type` подпиской не дошла бы до старых установок).
3. **Эффективные значения в UI** — список сортирует группы по алфавиту/минимальному пингу; пинг при открытии списка (`ping-onopen-enabled` или своя настройка, только если пингов ещё нет); автоподключение `subscription-autoconnect` один раз за запуск; интервал в шапке — `autoUpdateMinutes` пользователя, иначе `Profile-Update-Interval` при включённой функции `auto_update`.
4. **Фоновые действия** — `AppModel`: цикл проверки автообновления раз в минуту (`AUTO_UPDATE_TICK_MS`), пинг после обновления подписки/подключения, проверка `check-url-via-proxy` после подключения (SOCKS 127.0.0.1:<socksPort>, только журнал), метод пинга узла по `ping-type`.
5. **Конфиг ядра** — база: `custom-tunnel-config` (JSON) > `rawConfigs[группа]` > сгенерированная; per-app из подписки, пока `per_app_chosen=false`; `exclude-local-networks-enable` и `exclude-routes` дают direct-правило сразу после `geoip:private` (CIDR валидируются, IPv4/IPv6). `include-all-networks-enable=false` и `tun-enable` не реализуемы на десктопе — журнал.

### Файлы

| Зона | Файл |
|------|------|
| Слияние настроек | `model/SettingsMerge.kt` (новый) |
| Флаги и миграция | `data/ProfileStore.kt` |
| Список провайдеров | `ui/screens/ServerListScreen.kt` |
| Настройки и экраны | `ui/screens/SettingsScreen.kt`, `ui/screens/TunnelScreens.kt` |
| Фоновые действия | `model/AppModel.kt` |
| База конфига и исключения | `core/XrayConfig.kt` |
| Тесты | `model/SettingsMergeTest.kt`, `core/SubscriptionConfigTest.kt`, `data/ProfileStoreTest.kt` |

### Проверка

- `gradlew.bat test` — 94 теста, падений 0.
- `gradlew.bat createDistributable`; jar `X-BAR-desktop-1.0.0-825888dd1e09c3b7a243d1cc112e2.jar` разложен в `run\X-BAR\app`.
- Живой прогон на подписке BAR-COM (сортировка, пинг, автоподключение) — T117.
## Инкремент 4 — автообновление и Android 1.0.12 (2026-12-11)

**Запрос**: m05330 — «Настрой автообновление в приложении. Также проверь изменения в сравнении с android версией, там было много правок». Перенесены Hysteria2, фрагментация TLS, блокировки подписки и срок хранения журнала; добавлено обновление через GitHub Releases с установкой MSI.

### Решения

1. **Автообновление** — `core/UpdateService.kt`: проверка `GET <repo_url>` (GitHub latest, раз в 6 часов и по кнопке), сравнение semver, выбор первого `*.msi` из `assets`, загрузка в `%APPDATA%\X-BAR\updates` потоком с проверкой размера и SHA-256 (`.part` → атомарное переименование). Установленная копия ставит обновление через PowerShell-помощник: ждёт PID, `msiexec /i … /qb /norestart`, затем запускает установленный exe. Портативная — `msiexec.exe /i` и выход не нужен.
2. **Hysteria2** — `Protocol.Hysteria2` в парсере (`hysteria2://`, `hy2://`, VLESS `type=hysteria`, панельный JSON) и в конфиге ядра: outbound `hysteria` v2, TLS/REALITY-поля, `sni`, `insecure`, `alpn=h3`, `obfs=salamander` через `finalmask.udp`.
3. **Фрагментация** — ключи `fragmentation-*` подписки и локальные `fragment_packets/length/interval`; валидная подписка важнее локальных значений; в настройках диалог с regex-проверкой (`tlshello`/`all`/`1-3`/`100-200`).
4. **Блокировки** — `subscriptions-collapse=0` держит провайдера раскрытым даже при ручном выборе пользователя; `subscriptions-pin` запрещает закрепление/открепление.
5. **Журнал** — `log_retention_days` (1/3/7/14/30, по умолчанию 7): фильтр по timestamp с наследованием продолжений и чистка раз в сутки.

### Файлы

| Зона | Файл |
|------|------|
| Обновление | `core/UpdateService.kt`, `model/AppModel.kt`, `Main.kt`, `ui/screens/SettingsScreen.kt`, `data/Paths.kt`, `data/ProfileStore.kt` |
| Hysteria2 | `model/Server.kt`, `core/XrayCore.kt`, `core/SubscriptionManager.kt` |
| Фрагментация | `model/Managed.kt`, `core/XrayCore.kt`, `core/XrayConfig.kt`, `data/ProfileStore.kt`, `ui/screens/SettingsScreen.kt` |
| Блокировки | `ui/screens/ServerListScreen.kt` |
| Журнал | `data/AppLog.kt`, `data/ProfileStore.kt`, `ui/screens/LogsScreen.kt`, `Main.kt` |
| Тесты | `core/UpdateServiceTest.kt`, `core/Hysteria2Test.kt`, `data/AppLogRetentionTest.kt`, `ui/screens/ProviderCollapseTest.kt` |

### Проверка

- `gradlew.bat test` — 107 тестов, падений 0 (добавлены разбор релиза, проверка digest загрузки, Hysteria2, фрагментация, блокировки, срок журнала).
- `gradlew.bat packageMsi portableZip` — артефакты 1.0.1; портативный образ запускается.
- Живая проверка обновления выполняется на GitHub Release 1.0.1 (установленная 1.0.0 должна увидеть 1.0.1).

## Инкремент 5 — 1.0.2 (2026-12-12)

**Запрос**: m06183 — «Поправь баг с объявлением по центру… Измени в новой версии и проверь после автообновление на пк. Также возьми пример оформления git у android приложения и оформи также».

### Решения

1. **Объявление провайдера** — `ui/screens/ServerListScreen.kt`: у текста `announce` появился `textAlign = TextAlign.Center`; `Column` уже центрировал содержимое, но `Text` растягивался на всю ширину и рисовал строки слева.
2. **Настройки подписки** — `model/SettingsMerge.kt`: `applySubscriptionSettings(settings, provider)` пишет ключи подписки в сохранённые настройки при каждом обновлении (кнопка, таймер, смена URL, добавление); `AppModel.addProvider` и `refreshProvider` вызывают его после persist. `subscriptionSortValue` понимает `without`.
3. **Интервал автообновления** — `ui/screens/SettingsScreen.kt`: значение вне 15/60/240 показывается как «Из подписки», а не сбрасывается на 15 минут.
4. **Git как в Android** — `.github/workflows/ci.yml` (Windows, JDK 21, тесты и `createDistributable`), `.github/workflows/release.yml` (тег `vX.Y.Z` → проверка версии → MSI и zip → SHA-256 → GitHub Release), бейджи и разделы «CI и релизы»/«Релизы» в README; коммиты в стиле Conventional Commits с русским и английским описанием.

### Файлы

| Зона | Файл |
|------|------|
| Объявление | `ui/screens/ServerListScreen.kt` |
| Подписка | `model/SettingsMerge.kt`, `model/AppModel.kt`, `ui/screens/SettingsScreen.kt` |
| Тесты | `model/SettingsMergeTest.kt` |
| Git/GitHub | `.github/workflows/ci.yml`, `.github/workflows/release.yml`, `README.md`, `docs/releases/v1.0.2.md` |
| Версия | `build.gradle.kts`, `ui/AppVersion.kt` |

### Проверка

- `gradlew.bat test` — 110 тестов, падений 0.
- `gradlew.bat release` — MSI и портативный архив 1.0.2 в `dist/`.
- Живая проверка: 1.0.1 видит релиз 1.0.2 через GitHub API, скачивание MSI и SHA-256 совпадают.


## Инкремент 6 — 1.0.3: надёжная установка обновления (2026-12-12)

**Запрос**: m06593 — «Нажимаю установить, приложение закрывается, после открывается и всё также версия 1.0.1. Добавь защиту обновления как у android».

### Причина

Помощник установки писал PowerShell-скрипт в UTF-8 без BOM. Windows PowerShell 5.1 читает файл без BOM как ANSI, поэтому кириллица в пути пользователя портилась и `Start-Process` падал с `PositionalParameterNotFound`. Скрипт всё равно запускал старый `X-BAR.exe`, отсюда «обновилось» и снова 1.0.1.

### Решения

1. **BOM и аргументы** — `core/UpdateInstaller.kt`: `buildUpdateHelperScript` формирует `Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', ('"' + $msi + '"'), '/qb', '/norestart') -Verb RunAs -Wait -PassThru`; скрипт пишется с `\uFEFF`.
2. **Проверка результата** — помощник пишет `update-result.txt` с кодом возврата (успех 0/3010), проверяет `VersionInfo.FileVersion` установленного exe и только тогда запускает новую версию; иначе возвращает старую.
3. **Отчёт пользователю** — `AppModel.reportInstallResult()` при старте читает `update-result.txt` и показывает toast «обновлён до …» или «не установилось (код …)».
4. **Защита от устаревшего установщика** — как `isStaleArchive` в Android `UpdateManager.kt`: `isStaleInstaller` сравнивает версию из имени MSI с `AppVersion.VERSION`, удаляет файл и заново проверяет обновления.

### Файлы

| Зона | Файл |
|------|------|
| Помощник | `core/UpdateInstaller.kt` |
| Применение | `model/AppModel.kt` |
| Тесты | `core/UpdateInstallerTest.kt` |
| Версия и заметки | `build.gradle.kts`, `ui/AppVersion.kt`, `docs/releases/v1.0.3.md`, `README.md` |

### Проверка

- `gradlew.bat test` — 116 тестов, падений 0.
- `gradlew.bat release` — MSI и портативный архив 1.0.3 в `dist/`.
- Ограничение: 1.0.1 генерирует плохой помощник сама, поэтому 1.0.3 ставится вручную один раз; автообновление проверяется релизом 1.0.4.