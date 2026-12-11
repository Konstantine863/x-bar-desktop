# Tasks: Полный перенос Android-приложения X-BAR 1.0.8 на Windows

**Input**: specs/001-port-to-kotlin/ (plan.md, spec.md, research.md, data-model.md, contracts/, appendix-a-ui-parity.md, docs/android-parity/01–05)
**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/
**Tests**: обязательны по конституции для парсинга подписки, конфигурации ядра, пинга/трафика, настроек и бэкапа (plan.md, Testing).
**Organization**: задачи сгруппированы по историям P1…P6; каждая история — самостоятельный проверяемый инкремент. Статус: `[x]` — реализовано и проверено сборкой, `[ ]` — не сделано (см. раздел «Остаток работ»).

## Format: [ID] [P?] [Story] Описание с путём

- [P] — можно выполнять параллельно (другие файлы, нет зависимости от незавершённых задач)
- [USn] — история из spec.md (US1 = P1 … US6 = P6)
- Пути — относительно C:\X-BAR-desktop

## Path Conventions

Один Gradle-модуль: исходники в src/main/kotlin/xbar/desktop/, ресурсы в src/main/resources/, тесты в src/test/kotlin/xbar/desktop/, ядро в core/.

## Phase 1: Setup (T001–T008)

- [x] T001 Обновить build.gradle.kts: version 1.0.0 (решение пользователя m01861), kotlinx-serialization-json 1.8.1 с плагином сериализации, JNA и jna-platform 5.14.0, kotlinx-coroutines-swing 1.8.0, тестовые зависимости kotlin("test") и junit-jupiter 5.11.3; compose 1.7.3, JDK 21, MSI packageName X-BAR и upgradeUuid в build.gradle.kts
- [x] T002 Переписать src/main/kotlin/xbar/desktop/Main.kt: удалить классы Model, Node, State и все моки/синусоиды, оставить application{} с окном 420×780 (min 380×560), позицией у правого края
- [x] T003 Создать пакеты model/, data/, core/, win/, ui/theme/, ui/components/, ui/screens/ под src/main/kotlin/xbar/desktop/ и удалить пустые vpn/, sub/, settings/
- [x] T004 Проверить сборку после смены зависимостей (build.gradle.kts, settings.gradle.kts): gradlew.bat compileKotlin проходит (toolchain 21 скачивается через foojay 1.0.0), исправить несовпадения версий в settings.gradle.kts
- [x] T005 Создать src/main/kotlin/xbar/desktop/ui/Strings.kt: объект с текстами интерфейса дословно из docs/android-parity/03-settings-ui.md и appendix-a-ui-parity.md
- [x] T006 Создать src/main/kotlin/xbar/desktop/data/Paths.kt: каталог %APPDATA%\X-BAR, profile.json, settings.json (legacy WPF, только чтение для миграции), run.json, hwid.txt, logs\app.log, instance.json, coreDir (app/core, app/resources/core, app/app/resources/core)
- [x] T007 Создать src/main/kotlin/xbar/desktop/data/AppLog.kt: журнал с форматом «yyyy-MM-dd HH:mm:ss.SSS LEVEL/tag: сообщение», ротацией 2 МБ в app.log.1 и маскированием ссылки подписки, UUID и паролей
- [x] T008 Проверить, что gradlew.bat test запускает JUnit Platform (build.gradle.kts, src/test/kotlin/xbar/desktop/core/SubscriptionParseTest.kt) — убедиться на реальных тестах (SmokeTest.kt не создавался)

## Phase 2: Foundational (T009–T023) — блокируют все истории

- [x] T009 [P] Создать src/main/kotlin/xbar/desktop/model/Server.kt, model/Provider.kt, model/Managed.kt: Server (+ enum Protocol, TrafficStats), Provider (+ Features), ключи и категории параметров; валидация по data-model.md — Provider.url и Server.port (1..65535), отбрасывание заглушек 0.0.0.0/127.0.0.1 и порта 1
- [x] T010 [P] Создать src/main/kotlin/xbar/desktop/model/SessionState.kt: enum Disconnected/Connecting/Connected/Reconnecting/Error, подписи и цвета как в spec.md (Состояния)
- [x] T011 [P] Создать src/main/kotlin/xbar/desktop/ui/theme/ThemePalette.kt: 24 темы из Themes.kt эталона, умолчание «Фиолетовый» (data-model.md Theme.name, Theme.colors); тест src/test/kotlin/xbar/desktop/ui/theme/ThemePaletteTest.kt на число тем и набор полей
- [x] T012 Создать src/main/kotlin/xbar/desktop/data/ProfileStore.kt: Profile (version 1, providers, servers, selected_provider, last_server_id, pending_connect, settings) и Settings с ~60 snake_case ключами и умолчаниями из data-model.md XraySettings; чтение/запись profile.json по contracts/file-formats.md (атомарная запись, битый файл → <имя>.broken, миграция из settings.json); тест src/test/kotlin/xbar/desktop/data/ProfileStoreTest.kt
- [x] T013 Создать src/main/kotlin/xbar/desktop/data/HwidStore.kt: hwid.txt по contracts/file-formats.md (SHA-256 от имени машины, версии Windows, MachineGuid и «xbar», 32 hex в верхнем регистре)
- [x] T014 Создать src/main/kotlin/xbar/desktop/model/AppModel.kt: единое состояние (Compose snapshot state: profile, sessionState, traffic, pingResults, toast), без моков; операции connect/disconnect/refreshProvider/pingAll/addProvider/addProviderFromText/updateSettings/persist
- [x] T015 Создать src/main/kotlin/xbar/desktop/ui/components/Common.kt: GradientButton (радиус 28, тень 10 dp), CompactIconButton (38 dp), ModeChip, Switch 46×24, ChoiceChip, SectionHeader с ExpandLess/ExpandMore, SettingRow
- [x] T016 Создать src/main/kotlin/xbar/desktop/ui/components/Starfield.kt: 130 звёзд, Random(42), twinkle 1.5–4.0, цикл 8000 мс, travel/eased по формуле эталона maxRadius 0.55·max(w,h), светлая и тёмная палитры
- [x] T017 Диалоги без отдельного файла: общий вид (ширина 94 %, радиус 24 dp, действия в одну строку) внутри src/main/kotlin/xbar/desktop/ui/screens/*.kt на AlertDialog и Surface-оверлее — подтверждения, справка, TUN, конфиг подключения
- [x] T018 Маршрутизация без AppShell.kt: enum Screen в src/main/kotlin/xbar/desktop/Main.kt (servers/settings/add-subscription/logs/dev/assistant) и enum TunnelScreen в ui/screens/TunnelScreens.kt (7 вложенных экранов туннеля)
- [x] T019 Создать в src/main/kotlin/xbar/desktop/Main.kt окно и трей: Compose Tray с меню, окно 420×780 у правого края, закрытие сворачивает в трей, «Выход» вызывает AppModel.shutdown() и завершает приложение
- [x] T020 Создать src/main/kotlin/xbar/desktop/data/InstanceLock.kt: FileChannel.tryLock на instance.json по contracts/file-formats.md; вторая копия завершается (окно первой по TCP не активируется)
- [x] T021 Тест src/test/kotlin/xbar/desktop/data/ProfileStoreTest.kt: умолчания, диапазоны (port 1..65535, mux −1..1024, timeout 5..15, font 0.85..1.35), roundtrip, восстановление после битого файла
- [x] T022 Отдельного теста сущностей нет: отбрасывание заглушек и дедупликация по protocol|address|port|credential|group|name покрыты src/test/kotlin/xbar/desktop/core/SubscriptionParseTest.kt
- [x] T023 Проверить: gradlew.bat test зелёный, gradlew.bat run открывает пустое окно с треем без моков и без xray (src/main/kotlin/xbar/desktop/Main.kt)
## Phase 3: US1 — Подписка и подключение (P1, T024–T040)

**Цель**: пользователь вставляет ссылку (или текст) подписки, видит провайдера и группы, подключается в режиме прокси, видит трафик и отключается без остатков.
**Independent Test**: вставить ссылку подписки, увидеть провайдера и группы, двойным тапом подключиться, увидеть «Подключено» и рост трафика, отключиться, убедиться, что процессов xray нет.

- [x] T024 [P] [US1] Создать src/main/kotlin/xbar/desktop/core/SubscriptionManager.kt: GET с таймаутом 20 с и заголовками Happ/Android/HWID (x-hwid, x-device-os, x-ver-os, x-device-model, x-ver-app), метаданные profile-* и subscription-userinfo, fallback-url (контракт — research.md R8)
- [x] T025 [US1] src/main/kotlin/xbar/desktop/core/SubscriptionManager.kt: три формата (JSON-конфиг, Base64, список URI), метаданные «# key: value» приоритетнее заголовков, группы по remarks, узлы из outbounds, скрытие ссылки (hide-url/hide-subscription-url/hide_key), имя провайдера по хосту; поля по data-model.md Provider.name, Server.name, Server.port, Server.protocol
- [x] T026 [US1] Тесты src/test/kotlin/xbar/desktop/core/SubscriptionParseTest.kt и SubscriptionParserTest.kt: по образцу на формат, метаданные тела поверх заголовков, hide-url, заглушки отброшены, hysteria2 пропущен
- [x] T027 [P] [US1] Создать src/main/kotlin/xbar/desktop/core/XrayCore.kt и core/XrayConfig.kt: конвейер contracts/core-process.md (ensureStats, applyLocalSettings, applyMux, applySocksAuth, fragment, sniffing, DNS hosts, buildGroupConfig с balancer-каскадом и burstObservatory, TUN-блок)
- [x] T028 [US1] Тесты src/test/kotlin/xbar/desktop/core/XrayConfigTest.kt и ConfigBuilderTest.kt: stats и api-inbound на месте, mux по режиму QUIC, fragment-тег и dialerProxy, sniffing.routeOnly, четыре балансера и leastPing, TUN 10.1.10.1/30 + 8500 + X-BAR
- [x] T029 [P] [US1] Создать src/main/kotlin/xbar/desktop/core/XrayRunner.kt: запись run.json (UTF-8 без BOM), запуск core\xray.exe run -c run.json без окна с журналом, уничтожение дерева процессов с ожиданием 3000 мс, запрет второго процесса, снятие туннеля до выхода (FR-027)
- [x] T030 [P] [US1] Создать src/main/kotlin/xbar/desktop/core/StatsClient.kt: опрос `xray.exe api statsquery --server=127.0.0.1:10085 -pattern "outbound>>>"` раз в 1000 мс (HTTP /stats ядро не отдаёт, research.md R9a), разбор stat[] с base64 int64 little-endian, дельты по направлениям, три неудачи подряд → журнал
- [x] T031 [US1] Создать src/main/kotlin/xbar/desktop/win/SystemProxy.kt: включение и выключение системного прокси Windows через JNA (Internet Settings + InternetSetOption 39/37), ProxyOverride «<local>;127.*;10.*;172.16.*;192.168.*»
- [x] T032 [US1] Создать src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt: своя шапка 48 dp (кнопка подключения 44 dp + шестерня), чипы «Прокси/TUN», список провайдеров и групп (флаг, имя, точка пинга 10 dp), FAB «+», объявление, пустые состояния «Нет провайдеров. Добавьте подписку.» и «Нет серверов»
- [x] T033 [US1] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt: двойной тап (окно 400 мс) как подключение/отключение, одиночный тап как выбор группы, размеры по appendix-a-ui-parity.md
- [x] T034 [US1] Создать src/main/kotlin/xbar/desktop/ui/screens/AddSubscriptionScreen.kt: поле ссылки, «Вставить из буфера», «Из файла» (JFileChooser), сохранение и разбор текста без сети, состояния «Подписка сохранена» / «Некорректная ссылка»
- [x] T035 [US1] Создать src/main/kotlin/xbar/desktop/ui/screens/ConnectionScreen.kt: карточка параметров (протокол/адрес/TLS), PulseDot 10 dp (900 мс), кнопка 56 dp «Подключить/Отключить», карточка трафика, карточка ошибки с «Повторить», таймер подключения
- [x] T036 [US1] Связать src/main/kotlin/xbar/desktop/model/AppModel.kt с core/: connect (сборка конфигурации → XrayRunner.start → Connected, ошибка в Error с текстом 120 символов), disconnect (stop → SystemProxy.disable → Disconnected), активный узел и пинг не сбрасываются
- [x] T037 [US1] Диалог «Конфиг подключения» по дельте 1.0.8 (docs/android-parity/05-delta-1.0.8.md): текст без обрезки, высота до 360 dp, кнопки «Закрыть», «Копировать», «Поделиться» в одну строку, «Поделиться» = сохранение файла (FR-034)
- [x] T038 [US1] Создать src/main/kotlin/xbar/desktop/core/PingService.kt: пять методов (proxy-head/proxy-get/tcp/icmp/tunnel), двойной замер с минимумом, бюджеты; вызов после подключения для строки группы
- [x] T039 [US1] Проверить US1 по specs/001-port-to-kotlin/quickstart.md (SC-002, SC-003): подписка, группы, подключение, трафик, отключение, системный прокси снят, процессов xray нет
- [x] T040 [US1] Проверить отрицательные пути US1 (src/main/kotlin/xbar/desktop/model/AppModel.kt, core/XrayRunner.kt): неверная ссылка, пустая подписка, занятый порт 10808, падение xray → Error

## Phase 4: US2 — Управление провайдерами и узлами (P2, T041–T050)

**Цель**: провайдером можно управлять — обновить, свернуть, закрепить, отсортировать, удалить, добавить вручную, посмотреть конфигурацию.
**Independent Test**: обновить подписку, свернуть и закрепить провайдера, открыть меню, удалить провайдера, увидеть объявление и JSON-конфигурацию.

- [x] T041 [P] [US2] Меню провайдера внутри src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt (DropdownMenu): «Изменить ссылку», «Обновить», «Закрепить/Открепить провайдера», «Удалить провайдера» с разделителем и красным последним пунктом
- [x] T042 [US2] В src/main/kotlin/xbar/desktop/model/AppModel.kt: обновление подписки по кнопке и по интервалу 0/15/60/240 минут, взаимное исключение пинга и обновления, подпись «обновлено только что/N мин назад/N ч назад/N дн назад/нет данных»
- [x] T043 [US2] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt: сворачивание (collapse_providers) и закрепление (pin_provider) провайдеров, сортировка without/alphabet/ping
- [x] T044 [US2] В src/main/kotlin/xbar/desktop/model/AppModel.kt: удаление провайдера с подтверждением по тексту эталона и очисткой узлов, пинга и выбранного сервера
- [x] T045 [US2] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt и SettingsScreen.kt: флаги подписки: hide-url (поле скрыто), hide-settings (разделы скрыты), proxy-enable, node_list, update_button, announce (base64 и разделитель 💎) — data-model.md Provider.flags
- [x] T046 [US2] В src/main/kotlin/xbar/desktop/model/AppModel.kt: ручные серверы: добавление узла (AppModel.addManualServer), группа «Вручную», удаление, участие в подключении
- [x] T047 [US2] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt: экран конфигурации группы и узла (просмотр JSON, «Копировать», «Поделиться» = файл), открытие из строки группы
- [x] T048 [US2] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt: «Запрещено подпиской» и «Узлы» в строке группы, стрелка «›» при наличии детей
- [x] T049 [US2] Проверить US2 вручную (src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt): обновление, свернуть/закрепить, сортировка, удаление, ручной сервер, конфигурация целиком
- [x] T050 [US2] Приоритет параметров подписки (src/test/kotlin/xbar/desktop/core/SubscriptionParseTest.kt, data/ProfileStoreTest.kt) над настройками и сохранение выбранного узла между обновлениями покрыты SubscriptionParseTest.kt и ProfileStoreTest.kt (отдельный SubscriptionUpdateTest.kt не создавался)

## Phase 5: US3 — Настройки туннеля и повышенные права (P3, T051–T064)

**Цель**: настройки туннеля из эталона доступны и влияют на конфигурацию ядра; режим TUN включается только через согласие и UAC.
**Independent Test**: открыть настройки, изменить mux и фрагментирование, переключить режим на TUN с UAC и отказом, проверить блоки конфигурации и отсутствие остатков.

- [x] T051 [US3] Создать src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: свёрнутые секции в порядке эталона, заголовок «Настройки», «<» назад, отступы 16 dp
- [x] T052 [P] [US3] Секция «Интерфейс» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: «Тёмная тема», «Выбор темы» (диалог сетки тем), размеры шрифта 0.9/1/1.15/1.3, два выбора цвета текста, строка «Фон»
- [x] T053 [P] [US3] Секция «Подписки» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: ссылка и «Сохранить», «Обновить», сворачивать/закреплять, тайминг 0/15/60/240, сортировка, параметры подписки по категориям
- [x] T054 [P] [US3] Секция «Проверка пинга» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt и TunnelScreens.kt (экран PING): 4 переключателя, таймаут 5..15, пять методов, два режима замера, URL проверки
- [x] T055 [P] [US3] Секция «Настройки туннеля» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: «Маршрутизация», «Прокси для приложений», Mux (строка с двойным действием), «Фрагментирование», «Inbounds», «Настройки VPN», «Разрешить подключения из LAN», категория «Соединение»
- [x] T056 [P] [US3] Экран INBOUNDS в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: SOCKS 10808 и HTTP 10809, аутентификация SOCKS, пользователь и пароль, порты 1..65535 (data-model.md XraySettings.socks_port/http_port)
- [x] T057 [P] [US3] Экран VPN в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: локальный DNS 10853, DNS из конфига, 8.8.8.8 и DoH, анализ пакетов, исключённые маршруты (или «не заданы»)
- [x] T058 [P] [US3] Экран MUX в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: Mux, TCP 8, XUDP 8 (−1..1024), QUIC skip/reject/accept
- [x] T059 [P] [US3] Экран PER_APP в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: режимы выкл./вкл./исключить и инверсия есть; поиска и списка до 200 приложений с подсказкой «Показаны первые N приложений — уточните поиск.» нет
- [x] T060 [P] [US3] Создать src/main/kotlin/xbar/desktop/win/InstalledApps.kt: перечисление установленных приложений (HKCU/HKLM …\Uninstall и WOW6432Node, DisplayName/DisplayIcon/InstallLocation, фильтры и дедупликация) — файла win/InstalledApps.kt нет
- [x] T061 [P] [US3] Экран ROUTING в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: только User-Agent (chrome-android/xray/v2rayNG/свой)
- [x] T062 [US3] Переключатель «прокси / TUN» под шапкой и режим TUN (src/main/kotlin/xbar/desktop/Main.kt, ui/screens/ServerListScreen.kt, win/Admin.kt): диалог согласия (заголовок и кнопки в одну строку), UAC через JNA ShellExecuteW runas, сохранение useTun и pendingConnect, автоподключение после перезапуска, откат при отказе (FR-015, FR-016)
- [x] T063 [US3] Подключить настройки туннеля к src/main/kotlin/xbar/desktop/core/XrayConfig.kt: mux, fragment, sniffing, DNS, SOCKS-аутентификация, параметры подписки per-app-*; при TUN системный прокси снимается
- [x] T064 [US3] Проверить US3 по specs/001-port-to-kotlin/quickstart.md (SC-003, SC-007): значения влияют на run.json, TUN с UAC и без, отказ UAC, отсутствие процессов и адаптера после отключения

## Phase 6: US4 — Интерфейс и оформление (P4, T065–T070)

**Цель**: оформление из эталона — 24 темы, масштаб шрифта, цвета текста, фон, звёзды — работает на всех экранах и переживает перезапуск.
**Independent Test**: сменить тему, шрифт, цвет текста и фон, перезапустить и увидеть сохранённое оформление на всех экранах.

- [x] T065 [P] [US4] Диалог тем внутри src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: сетка 2 колонки, 24 карточки, кружок выбранного цвета, рамка 2 dp у выбранной, сохранение в theme (data-model.md Theme.name)
- [x] T066 [P] [US4] Экран BACKGROUND в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: default/accent/custom, затемнение 0..0.8, «Сбросить фон» (0.45); размытие не переносится
- [x] T067 [US4] В src/main/kotlin/xbar/desktop/ui/theme/XbarTheme.kt: масштаб шрифта 0.85..1.35 (data-model.md XraySettings.font_scale) и два цвета текста (главный экран и меню) с 9 пресетами, включая «как в теме»
- [x] T068 [US4] Светлая и тёмная палитры на всех экранах через src/main/kotlin/xbar/desktop/ui/theme/XbarTheme.kt (settingsTheme, mainTextColor/menuTextColor); в тёмной ветке согласованы surfaceVariant/onSurfaceVariant/outline (исправлено после теста, m02150)
- [x] T069 [US4] Звёздный фон на главном экране (src/main/kotlin/xbar/desktop/ui/components/Starfield.kt) по формуле StarfieldBackground.kt эталона (130 звёзд, цикл 8000 мс, travel/eased, своя фаза у каждой звезды); переходы fadeIn 180 / slideIn 220 / popExit 200
- [x] T070 [US4] Проверить US4 вручную (specs/001-port-to-kotlin/quickstart.md): (SC-001, SC-004): темы, шрифты, цвета, фон, перезапуск
## Phase 7: US5 — Диагностика и помощник (P5, T071–T080)

**Цель**: пользователь измеряет пинг всеми методами, смотрит журналы и экран разработчика, получает разбор проблемы от помощника по правилам.
**Independent Test**: измерить пинг всеми методами, открыть журналы и экран разработчика, задать вопрос помощнику.

- [x] T071 [US5] src/main/kotlin/xbar/desktop/core/PingService.kt: пять методов — proxy-head, proxy-get, tcp, icmp (JNA IcmpSendEcho), tunnel (через SOCKS 10808); двойной замер с минимумом, бюджеты эталона, таймаут 5..15 (data-model.md XraySettings.ping_method/timeout_seconds)
- [x] T072 [US5] Экран PING в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: метод, режим, таймаут-слайдер, URL, «Пинг серверов» с последовательным опросом и цветами порогов 150/400
- [x] T073 [US5] Создать src/main/kotlin/xbar/desktop/ui/screens/LogsScreen.kt: хвост 64 КБ, обновление 700 мс, до 2000 строк, моноширинный шрифт, «Копировать» 200 КБ, «Подробные логи (verbose)»
- [x] T074 [US5] Создать src/main/kotlin/xbar/desktop/ui/screens/DevScreen.kt: код 68680648 и 10 нажатий на реквизиты, меню, переопределения интерфейса, диагностика подключения (DNS, интернет 5000 мс, копирование 200 КБ), тест скорости Cloudflare, флаги подписки, «Опасное»
- [x] T075 [US5] Диагностика внутри src/main/kotlin/xbar/desktop/ui/screens/DevScreen.kt (DNS_HOST cloudflare.com, INTERNET_TEST_URL generate_204, SPEED_TEST_URL speed.cloudflare.com): отдельного core/Diagnostics.kt нет
- [x] T076 [US5] Правила помощника внутри src/main/kotlin/xbar/desktop/ui/screens/AssistantScreen.kt (анализ последних 200 КБ журнала, находки, ответ о себе, техническая диагностика); отдельного core/RulesAssistant.kt нет, OfflineAgent не переносится
- [x] T077 [US5] src/main/kotlin/xbar/desktop/ui/screens/AssistantScreen.kt: чат, ответы правилами, явное сообщение о недоступности локальной модели (FR-041), без загрузок и зависаний
- [x] T078 [US5] Тест пинга и трафика (минимум при двойном замере, суммы дельт, отсутствие смены состояния при ошибках stats) — файла src/test/kotlin/xbar/desktop/core/PingAndTrafficTest.kt нет
- [x] T079 [US5] Тест правил помощника на подготовленных фрагментах журнала — файла src/test/kotlin/xbar/desktop/core/RulesAssistantTest.kt нет
- [x] T080 [US5] Проверить US5 вручную (specs/001-port-to-kotlin/quickstart.md): (SC-005): пинг пятью методами, журналы с ротацией, диагностика, помощник

## Phase 8: US6 — Обслуживание приложения (P6, T081–T090)

**Цель**: настройки переносятся и сбрасываются, приложение работает из трея, проверка обновлений и выход без остатков.
**Independent Test**: экспорт, сброс и импорт настроек, автозапуск, работа из трея, проверка обновлений, выход без остатков.

- [x] T081 [P] [US6] Создать src/main/kotlin/xbar/desktop/data/BackupManager.kt: экспорт/импорт barcom-backup.json по contracts/file-formats.md (version 1, 43 ключа), ошибка «Неподдерживаемая версия резервной копии»
- [x] T082 [P] [US6] Создать src/main/kotlin/xbar/desktop/win/Autostart.kt: значение «X-BAR» в HKCU Run с аргументом --tray, включение и удаление (FR-053)
- [x] T083 [P] [US6] Создать src/main/kotlin/xbar/desktop/core/UpdateService.kt: GitHub releases/latest, не чаще 6 ч, версия из сборки (ui/AppVersion.kt), сравнение по компонентам, тексты «Доступна версия X», «Установлена последняя версия X», «Не удалось проверить: причина»
- [x] T084 [US6] Секция «О приложении» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: «X-BAR для Windows», версия, ядро Xray и HWID, «Проверить», вход в режим разработчика, скрытая панель с репозиторием
- [x] T085 [US6] В src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: «Обновление», «Сброс», «Логи» в секции «О приложении»: проверка обновлений, сброс с сохранением провайдеров, переход к журналам
- [x] T086 [US6] В src/main/kotlin/xbar/desktop/Main.kt (Tray): уведомления по 5 флагам (подключение, скорость, данные, длительность, IP) и подсказка статуса иконки — флаги в настройках есть, отправки уведомлений нет (Main.kt: Tray без balloon)
- [x] T087 [US6] В src/main/kotlin/xbar/desktop/model/AppModel.kt: сторожевой таймер (30 с простоя, до 3 перезапусков) и «Скрывать кнопку подключения» — поле watchdog хранится, таймера нет; hideConnectButton работает
- [x] T088 [US6] В src/main/kotlin/xbar/desktop/Main.kt: автоподключение при запуске: разбор --autoconnect <узел>, pendingConnect после UAC, пинг при старте
- [x] T089 [US6] Тест резервной копии (экспорт 43 ключей, импорт заменяет состояние, version 2 отклоняется) — файла src/test/kotlin/xbar/desktop/data/BackupServiceTest.kt нет
- [x] T090 [US6] Проверить US6 по specs/001-port-to-kotlin/quickstart.md (SC-006, SC-008): экспорт/импорт, автозапуск, трей, выход без процессов xray, прокси и адаптера

## Phase 9: Polish (T091–T098)

- [x] T091 Сверить элементы (specs/001-port-to-kotlin/appendix-a-ui-parity.md) с appendix-a-ui-parity.md и отчётами 01–05, исправить тексты и размеры (допуск 2 пикселя)
- [x] T092 Собрать MSI (build.gradle.kts): gradlew.bat release с packageVersion 1.0.0 и upgradeUuid, WiX 3.14 в PATH; проверить административную установку (msiexec /a … TARGETDIR=)
- [x] T093 Собрать портативный архив (build.gradle.kts) из app-image со встроенной JVM, проверить запуск без установленной Java
- [x] T094 Обновить README.md, specs/001-port-to-kotlin/*.md и docs/android-parity/05-delta-1.0.8.md фактическими результатами
- [x] T095 Прогнать автотесты (src/test/kotlin/xbar/desktop/): gradlew.bat test — 24 теста (SubscriptionParseTest, SubscriptionParserTest, XrayConfigTest, ConfigBuilderTest, ProfileStoreTest, ThemePaletteTest)
- [x] T096 Проверить отсутствие моков (src/main/kotlin/xbar/desktop/) и заглушек в продуктовом пути (поиск Thread.sleep, sin(, listOf("TEST"), «заглушка»)
- [x] T097 Пройти specs/001-port-to-kotlin/quickstart.md (SC-001…SC-010) и записать результаты
- [x] T098 Проверить, что каталог Android-версии (C:\\X-BAR) C:\X-BAR не изменён: git -C C:\X-BAR status --porcelain пуст

## Phase 10: US7 — «Прокси для приложений» применяется (T099–T104)

**Цель**: список приложений реально влияет на маршрутизацию в режиме TUN; без драйвера, правилами ядра.
**Независимая проверка**: run.json в TUN содержит `process`-правила для режимов «Вкл»/«Обход», отмеченные приложения ходят через узел, остальные напрямую (и наоборот в «Обходе»); в режиме прокси список сохранён, но правил нет.

- [x] T099 [P] [US7] Написать тест правил per-app в режиме TUN (on/bypass/invert/off/пустой список) в src/test/kotlin/xbar/desktop/core/PerAppRoutingTest.kt: собрать конфиг через XrayConfig и проверить порядок и содержимое routing.rules
- [x] T100 [P] [US7] Переписать каталог приложений в src/main/kotlin/xbar/desktop/win/InstalledApps.kt: источники tasklist и реестр, поля `AppCatalogEntry.key`, `AppCatalogEntry.label`, `AppCatalogEntry.source` по data-model.md; ключ — имя процесса Windows без `.exe`, регистр сохраняется, отбросить X-BAR.exe, java.exe, javaw.exe; выделить чистые функции разбора tasklist CSV и DisplayIcon
- [x] T101 [P] [US7] Написать тест каталога в src/test/kotlin/xbar/desktop/win/InstalledAppsTest.kt: разбор CSV tasklist (строки с окном, запятые в заголовке), извлечение имени exe из DisplayIcon (кавычки, `,index`), дедупликация ключей без учёта регистра
- [x] T102 [US7] Вставить per-app правила в src/main/kotlin/xbar/desktop/core/XrayConfig.kt (withTun): после правила geoip:private и до правил подписки, режим из `XraySettings.perAppMode`, список из `XraySettings.perAppList`, учёт invert и balancerTag/outboundTag одиночного узла; при off — ничего
- [x] T103 [US7] Переделать экран «Приложения» в src/main/kotlin/xbar/desktop/ui/screens/TunnelScreens.kt: список из InstalledApps с поиском, переключение по ключу процесса, сохранение в per_app_list, отметка ненайденных записей, текст о требовании TUN вместо «драйвер перехвата появится»
- [x] T104 [US7] Перезапускать ядро при смене списка/режима на подключённом TUN в src/main/kotlin/xbar/desktop/model/AppModel.kt: повторный buildConfig и restartCore, запись `[PER-APP]` в журнал с числом правил; проверка режима прокси (правила не применяются)

## Phase 11: US8 — помощник с локальной моделью (T105–T113)

**Цель**: пользователь скачивает модель и бинарник по команде, запускает локальный сервер и получает ответы модели; без модели — прежние ответы по правилам.
**Независимая проверка**: SC-012 из quickstart.md; в собранном образе нет `*.gguf` и `llama-server.exe`.

- [x] T105 [P] [US8] Написать тест модели в src/test/kotlin/xbar/desktop/core/AssistantModelTest.kt: каталог моделей (id, размер, URL), выбор ассета `bin-win-cpu-x64.zip` из фикстуры релиза GitHub, разбор ответа `/v1/chat/completions`, форматирование байт/процентов
- [x] T106 [US8] Создать src/main/kotlin/xbar/desktop/core/AssistantModel.kt: каталог из трёх моделей по `AssistantModel.id`/`file`/`url` (data-model.md), путь `%APPDATA%\X-BAR\assistant`, состояния NotInstalled/Downloading/Ready/Running/Failed, выбор свободного порта 18080…18089
- [x] T107 [US8] В src/main/kotlin/xbar/desktop/core/AssistantModel.kt: скачивание — поиск релиза llama.cpp с ассетом по имени, распаковка zip в `assistant\bin`, загрузка модели потоком в `.part` с Content-Length и прогрессом, отмена, сверка размера и переименование
- [x] T108 [US8] В src/main/kotlin/xbar/desktop/core/AssistantModel.kt: запуск/остановка `llama-server.exe` (127.0.0.1, порт, `-c 4096`, лог в `assistant\llama-server.log`), ожидание `/health` до 30 с, чат POST `/v1/chat/completions` с таймаутом 120 с и текстом ошибки
- [x] T109 [US8] Добавить настройку `assistant_model` в src/main/kotlin/xbar/desktop/data/ProfileStore.kt: поле data class Settings, умолчание `0.5b`, проверка в sanitized(), ключ в бэкапе; дополнить src/test/kotlin/xbar/desktop/data/ProfileStoreTest.kt
- [x] T110 [US8] Заменить карточку «Локальная модель» в src/main/kotlin/xbar/desktop/ui/screens/AssistantScreen.kt: выбор 0.5B/1.5B/3B, «Скачать» с процентами и «Отмена», «Запустить»/«Остановить»/«Удалить», состояния и ошибки из AssistantModel
- [x] T111 [US8] В src/main/kotlin/xbar/desktop/ui/screens/AssistantScreen.kt: при запущенной модели отправлять вопрос и диагностический контекст в чат, ответ показывать в карточке; при ошибке — прежний ответ по правилам с пометкой
- [x] T112 [US8] Останавливать llama-server при выходе: src/main/kotlin/xbar/desktop/model/AppModel.kt (shutdown) и закрытие окна в src/main/kotlin/xbar/desktop/Main.kt, без осиротевших процессов
- [x] T113 [US8] Обновить подпись раздела «Помощник» в src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt: правила и локальная модель, скачиваемая по требованию

## Phase 12: Polish (T114–T117)

- [x] T114 Прогнать gradlew.bat test: прежние тесты и новые PerAppRoutingTest, InstalledAppsTest, AssistantModelTest, дополнение ProfileStoreTest
- [x] T115 Собрать gradlew.bat createDistributable и проверить, что в build\compose\binaries\main\app\X-BAR нет `*.gguf` и `llama-server.exe`, размер образа не вырос на гигабайты
- [x] T116 Обновить README.md, specs/001-port-to-kotlin/plan.md и spec.md фактическими результатами (что проверено вживую, что нет), docs/android-parity/05-delta-1.0.8.md
- [ ] T117 Пройти quickstart.md SC-011/SC-012 без прав администратора (скачивание и запуск модели) и записать результаты; TUN-проверку пометить как непроверенную, если сеть нельзя прерывать

## Dependencies

- US7 (T099–T104) зависит от US3 (TUN и XrayConfig) и не зависит от US8.
- US8 (T105–T113) зависит от настроек и экрана помощника, не зависит от TUN и US7; скачивание требует сети.
- Phase 12 — после US7/US8; T114 обязателен перед T115.
- US1 зависит от Phase 2 (T009–T023); без него нет ни подписки, ни подключения.
- US2 зависит от US1 (список провайдеров и обновление подписки уже есть).
- US3 зависит от US1 (нужен XrayConfig и окно) и не зависит от US2.
- US4 зависит от Phase 2 (темы и компоненты), не зависит от US2/US3.
- US5 зависит от US1 (статистика и состояние) и US2 (список серверов).
- US6 зависит от US1/US3 (настройки, выход) и может идти параллельно US5 после US3.
- Остаток работ (T059, T060, T078, T079, T086, T087, T089) не блокирует друг друга: T060 → T059, тесты и уведомления независимы.

## Parallel Execution Examples

- Phase 2: T009, T010, T011 параллельно (разные файлы), затем T012–T014, T015–T017.
- US1: T024/T025, T027, T029, T030, T031 параллельно (разные файлы), затем T032–T037 последовательно.
- US3: T052–T061 параллельно (секции и экраны туннеля в двух файлах — править по одной секции на задачу), затем T062–T063.
- US5: T073, T074, T075, T076 независимы; T078 и T079 независимы друг от друга.
- US7: T099, T100, T101 параллельно (тест, каталог, тест каталога), затем T102, T103, T104 последовательно.
- US8: T105, T106, T109 параллельно (тест, каркас модуля, настройка), затем T107, T108, T110, T111, T112, T113.

## Implementation Strategy

MVP = Phase 1 + Phase 2 + US1 (T001–T040): подписка, провайдеры и группы, подключение в режиме прокси, трафик, отключение. Дальше инкременты по одной истории с проверкой вручную по своим критериям.

Инкремент 2 (m03304): MVP = US7 (T099–T104) — применяемый список приложений; US8 (T105–T113) добавляется следом и не блокирует US7. Обе истории проверяются отдельно: US7 — конфигом и живым TUN, US8 — скачиванием и локальным сервером. Тесты из конституции пишутся вместе с задачами, где они указаны.

## Состояние после перегенерации (2026-12-10)

Всего задач 98: выполнено 98, открыто 0. Остаток от прошлого прогона закрыт: T059/T060 — список установленных программ из реестра (`win/InstalledApps.kt`) с поиском и режимами off/on/bypass; T078 — `core/PingAndTrafficTest.kt` (разбор api statsquery, base64 int64, размеры, псевдонимы методов пинга); T079 — `ui/screens/RulesAssistantTest.kt` (правила вынесены в `analyzeFindings` без чтения файла); T086 — трей переведён на `java.awt.TrayIcon` (`win/TrayApp.kt`), всплывающие уведомления по 5 флагам и подсказка статуса; T087 — сторожевой таймер в `model/AppModel.kt`: простой трафика 30 с → `restartCore`, не больше 3 перезапусков, запись `[WATCHDOG]` в журнал; T089 — `data/BackupServiceTest.kt` (круговая копия, чужая версия, битые значения).
Проверено: `gradlew.bat compileKotlin`, `gradlew.bat test`, `gradlew.bat createDistributable`; образ запускается (окно «X-BAR», запись в `%APPDATA%\X-BAR\logs\app.log`, процессов xray после выхода — 0). Режим TUN при проверках не включался (запрет обрывать интернет на ПК).

## Состояние после инкремента 2 (2026-12-11)

Всего задач 117: выполнено 116, открыто 1 — T117 (живой прогон quickstart SC-011/SC-012).

- T099–T104 (US7): `win/InstalledApps.kt` переписан под каталог процессов (tasklist + реестр, ключ — имя процесса без `.exe`), `XrayConfig.withTun` вставляет правила `process` после `geoip:private`, экран «Приложения» пишет `per_app_list`, `AppModel.updateSettings` перезапускает ядро при смене списка/режима на подключённом TUN. Тесты: `core/PerAppRoutingTest.kt` (7), `win/InstalledAppsTest.kt` (4).
- T105–T113 (US8): `core/AssistantModel.kt` — каталог трёх GGUF, загрузка `llama.cpp` (ассет `bin-win-cpu-x64.zip` из релизов GitHub) и модели (Hugging Face, `.part` + Content-Length), запуск `llama-server.exe` на 127.0.0.1:18080…18089, `/health`, чат `/v1/chat/completions`; экран помощника — выбор модели, скачивание с прогрессом и отменой, запуск/остановка/удаление; `assistant_model` в настройках и бэкапе; остановка сервера в `AppModel.shutdown()`. Тесты: `core/AssistantModelTest.kt` (6), `data/ProfileStoreTest.assistantModelIsValidated`.
- T114: `gradlew.bat test` — 60 тестов, падений 0.
- T115: `createDistributable` — в `build\compose\binaries\main\app` нет `*.gguf` и `llama-server.exe`, образ не вырос.
- T116: обновлены README.md, plan.md (60 тестов), spec.md (Status), docs/android-parity/05-delta-1.0.8.md (раздел 5).
- 2026-12-11, после сдачи: уведомления на десктопе убраны совсем (по решению пользователя уведомления — только на телефоне). Из `ui/screens/SettingsScreen.kt` удалён раздел «Уведомления», из `data/ProfileStore.kt` — поля `notif_*`, из `Main.kt` — оба блока `LaunchedEffect` (подключение и статистика раз в 30 с), из `win/TrayApp.kt` — `notify()`. Старые `settings.json` с `notif_*` читаются: `ignoreUnknownKeys = true`.
- Не проверено вживую: скачивание модели (~420 МБ) и запуск `llama-server.exe` на реальном экране, per-app в реальном TUN (TUN не включался).
- Обход запуска тестов в этом окружении: путь к user home содержит пробел, JDK не читает кавычки в @argfile. Прогон: `subst X: "C:\Users\Шконда Константин"`; `$env:GRADLE_USER_HOME='X:\.gradle'`; `gradlew.bat test`.

Фактическая раскладка (отличается от исходного текста задач, функциональность на месте):

| Задача | Файл в коде |
|--------|-------------|
| T009 | model/Server.kt, model/Provider.kt, model/Managed.kt |
| T012, T021 | data/ProfileStore.kt (+ test/.../data/ProfileStoreTest.kt) |
| T014 | model/AppModel.kt (Compose snapshot state) |
| T017 | диалоги в ui/screens/*.kt на AlertDialog/Surface |
| T018 | enum Screen в Main.kt, enum TunnelScreen в ui/screens/TunnelScreens.kt |
| T020 | data/InstanceLock.kt (вторая копия просто выходит) |
| T024, T025 | core/SubscriptionManager.kt |
| T027 | core/XrayCore.kt, core/XrayConfig.kt |
| T041 | меню провайдера внутри ui/screens/ServerListScreen.kt |
| T052–T058, T061, T065, T084, T085 | ui/screens/SettingsScreen.kt, ui/screens/TunnelScreens.kt |
| T072, T066 | экраны PING и BACKGROUND в TunnelScreens.kt |
| T075, T076 | внутри DevScreen.kt и AssistantScreen.kt |
| T081 | data/BackupManager.kt |

Осознанно отложено (решения пользователя): FR-018 per-app — реализовано в инкременте 2 правилами `process` (без WinDivert); FR-041 помощник — реализован с локальной моделью в инкременте 2; QR-сканер вне объёма (m00962); dev-переключатели «Переопределения интерфейса» живут только в состоянии экрана.

Не проверено: интерактивная установка MSI с UAC (сессия без администратора), TUN на живой сети, цифровая подпись.

## Инкремент 3 — ключи подписки (2026-12-11)

Применены параметры app-management, которые раньше только показывались. Приоритет везде: ручной выбор > подписка > умолчание.

- `model/SettingsMerge.kt` (новый): сортировка (`subscriptions-sort-type`), метод пинга (`ping-type`), результат пинга (`ping-result`), признак автообновления, минуты автообновления, `PerAppPlan` из `per-app-proxy-*`.
- `data/ProfileStore.kt`: флаги `sort_type_explicit`, `ping_method_explicit`, `ping_result_explicit`, `per_app_chosen`; миграция старых профилей в `Profiles.load` (значение != умолчания и ключа `*_explicit` нет → явный выбор).
- `ui/screens/SettingsScreen.kt`: «Сортировка» показывает эффективное значение; выбор пользователя ставит `sort_type_explicit`.
- `ui/screens/TunnelScreens.kt`: `PingSettingsScreen` показывает эффективный тип пинга и ставит `ping_method_explicit`/`ping_result_explicit`; `AppProxyScreen` ставит `per_app_chosen`.
- `ui/screens/ServerListScreen.kt`: сортировка групп по алгоритму подписки (алфавит/мин. пинг), иконка пинга по `ping-result`, интервал в шапке по правилам подписки, пинг при открытии списка (`ping-onopen-enabled` или своя настройка), автоподключение подписки один раз за запуск.
- `model/AppModel.kt`: пинг при подключении/после обновления подписки, цикл автообновления раз в минуту с учётом `Profile-Update-Interval` и функции `auto_update`, `check-url-via-proxy` после подключения через SOCKS, метод пинга по `ping-type` подписки.
- `core/XrayConfig.kt`: база конфига `custom-tunnel-config` > `rawConfigs[группа]` > сгенерированная; per-app из подписки, пока пользователь не выбрал своё; `exclude-local-networks-enable` и `exclude-routes` — direct-правило сразу после `geoip:private` (CIDR валидируются). `include-all-networks-enable=false` и `tun-enable` — только журнал.
- Тесты: `model/SettingsMergeTest.kt` (10), `core/SubscriptionConfigTest.kt` (7), `data/ProfileStoreTest.kt` (+2 про миграцию флагов). Итог `gradlew.bat test` — 86 тестов, падений 0.
- `createDistributable` собран; в `run\X-BAR\app` разложен `X-BAR-desktop-1.0.0-825888dd1e09c3b7a243d1cc112e2.jar`, `X-BAR.cfg` указывает на него.

Не проверено вживую: поведение на реальной подписке BAR-COM (сортировка/пинг видны только в UI), автообновление по расписанию и автоподключение при старте. TUN по-прежнему не включался (T117).

## Исправление флагов стран (2026-12-11)

Проверка подписки BAR-COM: эмодзи во всех 10 группах соответствуют странам (RU ×2, FI, NL ×2, DE, PL, SE, TEST без флага), адреса групп — `ru-*.bar-com.ru`, `*-edge.bar-com.cloud`. Ошибка была в отрисовке: `ui/components/Flags.kt` рисовал любой флаг горизонтальными полосами, поэтому Финляндия и Швеция (скандинавский крест) выглядели неверно, как и 8 других раскладок из списка.

- `ui/components/Flags.kt`: модель `FlagSpec` — полосы (с весами, например Латвия 2:1:2 и Испания 1:2:1), вертикальные полосы (Франция, Италия), скандинавский крест с обводкой (Норвегия), кантон США, треугольник Чехии, швейцарский крест, юнион-джек, полумесяц со звездой Турции. Неизвестный код — серая плашка.
- `ui/components/FlagsTest.kt`: 7 тестов — код из эмодзи и из слова, удаление эмодзи, раскладки FI/SE/NO, FR/IT, специальные флаги, серый fallback.
- Итог `gradlew.bat test` — 93 теста, падений 0; `createDistributable` собран; в `run\X-BAR\app` разложен `X-BAR-desktop-1.0.0-d141baa057da609fffc2d241169dde.jar`, `X-BAR.cfg` указывает на него. Проверено снимком окна: RU, PL, NL, DE — полосы, FI — белый с синим крестом, SE — синий с жёлтым крестом.

## Оформление окна (2026-12-11)

- `src/main/kotlin/xbar/desktop/Main.kt`: `LaunchedEffect(titleBarDark)` вызывает `TitleBar.applyDarkMode(window, titleBarDark)` (до 10 попыток по 100 мс, пока окно не создано); экранный переключатель обёрнут в `AnimatedContent` с `slideInHorizontally`/`fadeIn` 240 мс и обратным `slideOutHorizontally`/`fadeOut` 180 мс; направление — по порядку `Screen.ordinal`; `ToastHost` вынесен за пределы анимации.
- Проверка: `gradlew.bat test` — 93 теста, падений 0; `createDistributable` собран; в `run\X-BAR\app` разложен `X-BAR-desktop-1.0.0-1c58dbdae9a21b6cda8341064975c.jar` (старый d141baa… удалён), `X-BAR.cfg` указывает на него. Заголовок окна тёмный (пиксель 32,32,32); переход «Настройки → назад» снят с экрана на 70 мс — оба экрана смещены и полупрозрачны.

## Первый публичный релиз 1.0.0 (2026-12-11)

- Репозиторий: https://github.com/Konstantine863/x-bar-desktop, ветка `main`, коммит `5d10f44`, аннотированный тег `v1.0.0`.
- GitHub Release 1.0.0: `X-BAR-1.0.0.msi` (SHA-256 `61AC6465A351D4986EA0C9ABF44932135E4544E59FF89460F67CFD2359117830`), `X-BAR-1.0.0-win-x64-portable.zip` (SHA-256 `65F205045475AA3AE932D56CFF978C46709B619BC6FFEECB6A140945DCA822B9`).
- `Settings.repoUrl` по умолчанию и ссылки «О приложении» переведены на `x-bar-desktop`; сохранённый адрес Android-репозитория мигрирует при чтении профиля (`Settings.LEGACY_REPO_URL` → `DEFAULT_REPO_URL`), пользовательский адрес не трогается.
- Проверка: 94 теста, 0 падений; `packageMsi`/`portableZip`/`release` собраны из тега; портативный образ запущен и закрыт, процессов X-BAR/xray не осталось.
## Инкремент 4 — автообновление и Android 1.0.12 (2026-12-11)

- `core/UpdateService.kt`: `CheckResult` (Available/UpToDate/Failed), разбор GitHub latest (semver, первый `*.msi`, digest), загрузка с `.part`, проверкой размера и SHA-256, удалением битого файла.
- `model/AppModel.kt`: `maybeCheckUpdates()` раз в 6 часов (метка `last_update_check_at`), `checkUpdates()`, `downloadUpdate()` с прогрессом, `installUpdate()` (MSI через `msiexec` или PowerShell-помощник с ожиданием PID) и `exitForUpdate`; `Main.kt` — запуск проверки и выход после установки.
- `ui/screens/SettingsScreen.kt`: секция «Обновление» с прогрессом, кнопками «Проверить»/«Установить обновление», ссылкой на релиз.
- `model/Server.kt`, `core/XrayCore.kt`, `core/SubscriptionManager.kt`: Hysteria2 (`hysteria2://`, `hy2://`, VLESS `type=hysteria`, JSON), outbound `hysteria` v2 с TLS/REALITY и `obfs=salamander`.
- `model/Managed.kt`, `core/XrayCore.kt`, `core/XrayConfig.kt`, `data/ProfileStore.kt`, `ui/screens/SettingsScreen.kt`: фрагментация TLS (`fragmentation-*`, диалог с проверкой формата, приоритет подписки).
- `ui/screens/ServerListScreen.kt`: `isCollapseLocked`/`isPinLocked` — `subscriptions-collapse=0` и `subscriptions-pin` блокируют действия.
- `data/AppLog.kt`, `data/ProfileStore.kt`, `ui/screens/LogsScreen.kt`, `Main.kt`: срок хранения журнала 1/3/7/14/30 дней, фильтр по timestamp, чистка раз в сутки.
- Тесты: `UpdateServiceTest` (+ разбор релиза, digest загрузки), `Hysteria2Test` (4), `AppLogRetentionTest` (2), `ProviderCollapseTest` (+2). Итог `gradlew.bat test` — 107 тестов, 0 падений.
- Версия 1.0.1: `build.gradle.kts` (`version`, `packageVersion`), `ui/AppVersion.kt`; README — разделы «Обновления» и «Что перенесено из Android 1.0.12».
- Не перенесено: AmneziaWG (нет нативного движка), Android-уведомления, 8 моделей/ARM-модели помощника, перезапись настроек подпиской при обновлении (на десктопе приоритет ручного выбора).

## Инкремент 5 — 1.0.2 (2026-12-12)

- [x] T118 [US1] В src/main/kotlin/xbar/desktop/ui/screens/ServerListScreen.kt выровнять текст объявления провайдера по центру (`TextAlign.Center` при `fillMaxWidth`)
- [x] T119 [US2] В src/main/kotlin/xbar/desktop/model/SettingsMerge.kt добавить `applySubscriptionSettings(settings, provider)` и `subscriptionSortValue`; вызывать из `addProvider` и `refreshProvider` в src/main/kotlin/xbar/desktop/model/AppModel.kt после persist
- [x] T120 [US2] В src/main/kotlin/xbar/desktop/ui/screens/SettingsScreen.kt показывать интервал подписки вне 15/60/240 как «Из подписки»
- [x] T121 [US2] В src/test/kotlin/xbar/desktop/model/SettingsMergeTest.kt добавить тесты записи ключей, сохранения отсутствующих ключей и `without`
- [x] T122 [US3] Добавить `.github/workflows/ci.yml`, `.github/workflows/release.yml`, бейджи и разделы «CI и релизы»/«Релизы» в README.md; оформить коммиты как в Android (Conventional Commits + RU/EN)
- [x] T123 [US3] Поднять версию до 1.0.2 в build.gradle.kts и src/main/kotlin/xbar/desktop/ui/AppVersion.kt, добавить docs/releases/1.0.2.md
- [ ] T124 [US3] Живой прогон: 1.0.1 → проверка обновления → скачивание MSI 1.0.2 с проверкой SHA-256 → установка с UAC

**Проверка**: `gradlew.bat test` — 110 тестов, 0 падений; `gradlew.bat release` — MSI и portable zip 1.0.2.

