# Phase 1 — Модель данных

**Feature**: 001-port-to-kotlin | **Дата**: 2026-12-10
Источник значений — приложение А и отчёт 04; имена сущностей — как в эталоне (Provider, ServerGroup, Server, XraySettings), чтобы сверка паритета была построчной.

## Сущности

### Provider (провайдер = одна подписка)
| Поле | Тип | Правило |
|------|-----|---------|
| id | String | стабильный идентификатор (UUID), присваивается при добавлении |
| name | String | из profile-title или заголовка; иначе имя хоста в верхнем регистре без TLD, иначе «Подписка» |
| url | String | ссылка подписки; в журналы не пишется целиком |
| hideUrl | Boolean | hide-url / hide-subscription-url; при true ссылка не показывается и не редактируется |
| hideSettings | Boolean | hide-settings; скрывает разделы настроек |
| proxyEnabled | Boolean | proxy-enable из заголовков подписки |
| nodeList | String? | node-list из заголовков |
| updateButton | Boolean | update_button |
| announce | String? | объявление под списком провайдеров |
| supportUrl, webPageUrl, bannerUrl, announcementUrl, homeUrl | String? | из заголовков profile-* |
| updateIntervalMinutes | Int | profile-update-interval, 0 = из настроек |
| userinfo | Userinfo? | upload/download/total/expire из subscription-userinfo |
| managed | Map<String, ManagedParam> | параметры подписки по категориям (см. ManagedParam) |
| updatedAt | Instant | время последнего успешного обновления |
| groups | List<ServerGroup> | не сохраняются в profile.json, только на время сессии; при старте провайдер пуст до обновления |

Валидация: url — абсолютный http/https; провайдер без групп при обновлении получает ошибку «В подписке нет групп»; больше 100 групп и 5000 узлов на подписку не принимается (защита памяти).

### ServerGroup (группа = remarks из подписки)
| Поле | Тип | Правило |
|------|-----|---------|
| name | String | remarks; пустое — «Без названия» |
| providerId | String | ссылка на Provider |
| servers | List<Server> | дедуплицированы |

### Server (узел)
| Поле | Тип | Правило |
|------|-----|---------|
| id | String | «providerId:group:index» |
| name | String | tag outbound |
| protocol | Enum {VLESS, VMESS, TROJAN, SHADOWSOCKS, SOCKS} | freedom/blackhole/dns/hysteria2 отбрасываются |
| address | String | из vnext[0].address или servers[0].address |
| port | Int | 1..65535; заглушки 0.0.0.0, 127.0.0.1 и порт 1 отбрасываются |
| credential | String | id/пароль/метод — не логируется |
| streamJson | String? | streamSettings из подписки, иначе синтез по security/network |
| tweaks | JsonObject? | прочие поля outbound (mux, fragment — если были в подписке) |
| pingMs | Int? | null — не измерялся |
| isActive | Boolean | выбранный узел |

### XraySettings (настройки, ~60 ключей)
Группы и умолчания (полный перечень — приложение А, карта ключей — контракт файлов):

| Группа | Ключи и умолчания |
|--------|--------------------|
| Интерфейс | theme «Фиолетовый», dark_theme true, font_scale 1.0 (0.85…1.35), text_color_main null, text_color_menu null, background_mode default, background_dim 0.45, background_image null |
| Подписки | auto_update_minutes 0 (0/15/60/240), collapse_providers true, collapse_providers_explicit false (true — пользователь трогал переключатель, его выбор важнее ключа subscriptions-collapse), pin_provider false, sort_type without (without/alphabet/ping) |
| Пинг | ping_method proxy-head (proxy-head/proxy-get/tcp/icmp/tunnel), ping_viaproxy_mode double (single/double), ping_timeout 5 (5…15), ping_url https://www.gstatic.com/generate_204, ping_result time (time/icon), ping_on_open/startup/connect/update false |
| Туннель | use_tun false, system_proxy true, socks_port 10808, http_port 10809, http_inbound false, socks_auth false, socks_user/пароль пустые, mux true, mux_tcp 8, mux_xudp 8, mux_quic skip (skip/reject/accept), fragment false, sniffing true, dns_local false, dns_json true, dns_ip 8.8.8.8, dns_doh https://dns.google/dns-query, lan false, routing_ua chrome-android, per_app_mode off (off/on/bypass), per_app_invert false, per_app_list [] — имена процессов Windows без `.exe`, без пути, регистр значим |
| Уведомления | notif_connection/speed/traffic/duration/ip false |
| Помощник | assistant_model 0.5b (0.5b/1.5b/3b) — размер скачиваемой локальной модели; сами файлы в профиль не входят |
| Поведение | auto_start false, watchdog false, hide_connect_button false, verbose_logging true |
| Приложение | dev_mode false, dev_menu_enabled true, repo_url https://api.github.com/repos/Konstantine863/x-bar/releases/latest, pending_connect "" |

Валидация диапазонов выполняется при записи (port 1..65535, mux -1..1024, timeout 5..15, dim 0..0.8, font 0.85..1.35) и повторно при чтении — испорченное значение заменяется умолчанием с записью в журнал.

### ManagedParam (параметр подписки)
| Поле | Тип | Правило |
|------|-----|---------|
| key | String | per-app-proxy-mode, per-app-proxy-list, per-app-proxy-list-invert, tun-enable, include-all-networks-enable, exclude-local-networks-enable, exclude-routes, mux-*, dns-*, routing-ua, user-agent и др. |
| raw | String | исходное значение |
| enabled | Boolean | bool-семантика (true/1/on) |
| category | Enum {CONNECTION, MUX, DNS, ROUTING, PER_APP, OTHER} | для экранов настроек |
| source | Enum {HEADER, BODY} | тело подписки приоритетнее заголовка |

Подписка применяется поверх настроек приложения; per-app-proxy-mode из подписки имеет приоритет над per_app_mode (как в эталоне ProxyService.applyTunParams).

### SessionState
| Значение | Показ | Условие перехода |
|----------|-------|------------------|
| Disconnected | «Отключено», серый | начальное, после остановки, после ошибки с сбросом |
| Connecting | «Подключение…», жёлтый | нажата кнопка подключения / двойной тап по группе |
| Connected | «Подключено», зелёный | ядро запущено и stats отвечает |
| Reconnecting | «Переподключение…», жёлтый | сторожевой таймер: до 3 повторов |
| Error | «Ошибка», красный + текст 120 символов | сбой запуска, отказ VPN, падение ядра |

Переходы только из действий пользователя или событий ядра; интерфейс читает состояние из модели, собственного состояния подключения у экранов нет (конституция, принцип II).

### TrafficStats
| Поле | Тип | Правило |
|------|-----|---------|
| upBytes, downBytes | Long | накопленные, из stats API (дельты суммируются) |
| upRate, downRate | Long | байт/с за последнюю секунду (окно 1000 мс) |
| connectedAt | Instant? | для таймера длительности |
| exitIp | String? | последний выходной IP, обновление раз в 300 с |

### PingResult
| Поле | Тип | Правило |
|------|-----|---------|
| serverId | String | — |
| ms | Int? | null = «н/д» |
| measuredAt | Instant | не старше 5 минут, иначе значение сбрасывается |
| method | Enum | фактически использованный метод |

### Theme
| Поле | Тип | Правило |
|------|-----|---------|
| name | String | одно из 24 названий («Фиолетовый», «Полночь», «Кибер», «Уголь», «Графит», «Полярное сияние» и остальные из Themes.kt) |
| primary, secondary, tertiary, surface, background, error | Long (ARGB) | из эталона, число тем 24 |

### AppCatalogEntry (каталог приложений)
| Поле | Тип | Правило |
|------|-----|---------|
| key | String | имя процесса Windows без `.exe` (как возвращает Xray net.FindProcess), регистр сохраняется; ключ хранения в per_app_list |
| label | String | отображаемое имя: DisplayName из реестра, иначе заголовок окна; пусто — не показывать |
| source | Enum {RUNNING, INSTALLED} | RUNNING — `tasklist /V` с непустым окном; INSTALLED — DisplayIcon из реестра Uninstall дал .exe |
| missing | Boolean | запись из per_app_list, которой нет в каталоге (показывается как ненайденная, удаляется вручную) |

Ключи `key` дедуплицируются без учёта регистра; `X-BAR.exe`, `java.exe`, `javaw.exe` отбрасываются. Пустой список процессов при режиме «Вкл» означает «весь трафик напрямую».

### AssistantModel (модель помощника)
| Поле | Тип | Правило |
|------|-----|---------|
| id | Enum {0.5b, 1.5b, 3b} | ключ настройки assistant_model |
| file | String | qwen2.5-<size>-instruct-q4_k_m.gguf; путь `%APPDATA%\X-BAR\assistant\models\<file>` |
| url | String | https://huggingface.co/Qwen/Qwen2.5-<size>-Instruct-GGUF/resolve/main/<file> |
| expectedBytes | Long | 0.5b ≈ 0,4 ГБ; 1.5b ≈ 1,1 ГБ; 3b ≈ 2,0 ГБ (проверка завершённости — по Content-Length, не по этой оценке) |
| phase | Enum {NotInstalled, Downloading, Ready, Running, Failed} | Downloading — прогресс в байтах; Failed — текст ошибки; готовой модель считается только после совпадения размера |
| serverExe | String | найденный в `assistant\bin` `llama-server.exe` (ищется рекурсивно) |
| serverPort | Int | 18080, только 127.0.0.1 |

### LogEntry
| Поле | Тип | Правило |
|------|-----|---------|
| time | Instant | до миллисекунд |
| level | Enum {D, I, W, E} | — |
| tag | String | модуль |
| message | String | секреты маскируются |

## Карта файлов и связей

~~~text
Provider 1 ── * ServerGroup 1 ── * Server
Provider 1 ── 1 Userinfo
Provider 1 ── * ManagedParam
XraySettings 1 ── 1 Provider?  (выбранный провайдер, PendingConnect)
SessionState 1 ── 1 TrafficStats 1 ── * PingResult
Theme 1 ── 1 XraySettings
AppCatalogEntry * ── * per_app_list (ключи)
AssistantModel 1 ── 1 assistant_model
~~~

Файлы помощника: `assistant\bin` (распакованный llama.cpp), `assistant\models\*.gguf`, `assistant\llama-server.log`, временные `*.part` рядом с целью. В бэкап и экспорт они не входят, только ключ `assistant_model`.

## Правила жизненного цикла данных
- Провайдеры, ручные серверы, выбранный и последний узел переживают перезапуск; группы и узлы восстанавливаются обновлением подписки (провайдеры хранят ссылку и метаданные, не список узлов).
- Экспорт (FR-046): {version: 1, exportedAt, providers, servers, settings} — 43 ключа настроек без служебных полей, без per_app_list, HWID и dev-флагов.
- Сброс сохраняет провайдеров, ручные серверы, выбранный и последний узел; настройки возвращаются к умолчаниям, repo_url остаётся встроенным.
- Удаление провайдера удаляет его группы, узлы и пинг этого провайдера из памяти; ссылка забывается.
