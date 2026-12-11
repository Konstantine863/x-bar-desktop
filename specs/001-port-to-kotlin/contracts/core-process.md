# Контракт процесса ядра xray

**Feature**: 001-port-to-kotlin | Ядро: core\xray.exe (Xray-core), драйвер core\wintun.dll

## Запуск
~~~text
xray.exe run -c run.json
WorkingDirectory = <каталог приложения>\core
CreateNoWindow = true, stdout и stderr → %APPDATA%\X-BAR\xray.log (строка = "HH:mm:ss " + строка ядра)
~~~
- Аргументы не меняются между режимами: режим определяется содержимым run.json.
- Запуск возможен только после успешной записи run.json; таймаут готовности — 5 с, проверка готовности — первый успешный ответ stats API.
- Остановка: убить дерево процессов (Kill + WaitForExit 3000 мс); если процесс уже завершился — не ошибка.
- Падение ядра отслеживается: состояние → Error с текстом последней строки журнала (до 120 символов), попытки перезапуска — только сторожевой таймер (до 3).

## run.json: порядок инъекции
1. База: конфигурация группы из подписки либо синтезированная для узла.
2. ensureStats: stats {}, policy.system.statsOutbound.uplink/downlink (аналог statsUser* в терминах десктопа не нужен: inbound — локальный socks), log.loglevel = warning (info при verbose_logging).
3. applyLocalSettings: inbound tag socks-in, listen 127.0.0.1, port socks_port, protocol socks, settings {auth: noauth | password, udp: true}; при http_inbound — второй inbound tag http-in на http_port.
4. applyMux: outbound.mux {enabled, concurrency, xudpConcurrency, xudpProxyUDP443}; xudpProxyUDP443: accept→allow, reject→reject, иначе skip.
5. applySocksAuth: если socks_auth, settings.accounts [{user, pass}].
6. fragment: outbound tag fragment (freedom, settings.fragment {packets: tlshello, length: 100-200, interval: 10-20}) и dialerProxy на первом outbound узла.
7. sniffing: inbound sniffer {enabled: true, destOverride: [http, tls, quic], routeOnly: true}.
8. DNS hosts при !dns_json (dns_ip и dns_doh из настроек).
9. buildGroupConfig: для группы — outbounds node-0..node-N с request-тегами; balancer_stable (prefix stable-link) → balancer_white → balancer_cdn → balancer_other → block; strategy leastPing; burstObservatory {subjectSelector: [balancer_*], pingConfig {destination: https://cp.cloudflare.com/generate_204, interval: 180s, timeout: 5s}}; routing rule {type: field, inboundTag: [socks-in], balancerTag: balancer_stable}; правило private IP → direct.
10. TUN (режим TUN): inbound {tag: tun, protocol: tun, settings {name: X-BAR, mtu: 8500, gateway: [10.1.10.1/30], dns: [1.1.1.1, выбранный], autoSystemRouting: true}}; outbound direct и block при отсутствии; правило geoip:private → direct. При TUN системный прокси снимается.

## TUN: «Прокси для приложений» (per-app)

Список применяется только в режиме TUN: в прокси-режиме трафика через ядро нет, и на экране выводится «Применяется в режиме TUN». Правила вставляются в `routing.rules` сразу после `geoip:private → direct` и до правил подписки:

~~~json
// per_app_mode = "on": отмеченные — через узел, остальные напрямую
{"type":"field","inboundTag":["tun"],"process":["app1","app2"],"balancerTag":"balancer_stable"}
{"type":"field","inboundTag":["tun"],"outboundTag":"direct"}

// per_app_mode = "bypass": отмеченные — напрямую, остальные через узел
{"type":"field","inboundTag":["tun"],"process":["app1","app2"],"outboundTag":"direct"}
~~~

- `process` — имена процессов Windows без `.exe` (ключи `per_app_list`); для одиночного узла вместо `balancerTag` используется его `outboundTag` (node-0 и т. п.). Для группы — `balancerTag` из `routing.balancers[0].tag`.
- Пустой список в режиме `on` — правило «весь остальной трафик напрямую» (весь TUN direct); в режиме `bypass` пустой список — обычный TUN через узел.
- `per_app_invert` меняет местами две ветки: при `on`+invert отмеченные идут напрямую, остальные через узел.
- `per_app_mode = "off"` — правила не добавляются.
- Ограничение ядра: сопоставление процесса работает для установленных TCP-соединений (ESTAB) и локального src IP; UDP — по таблице UDP. Приложения, отправившие первый пакет до старта TUN, могут попасть в туннель не сразу.

## stats API
- Ядро слушает 127.0.0.1:10085 (inbound dokodemo-door + api-сервис), но отдаёт статистику по gRPC/h2c: HTTP `GET /stats` возвращает пустой ответ. Поэтому контракт — CLI: `xray.exe api statsquery --server=127.0.0.1:10085 -pattern "outbound>>>"` (таймаут 3 с, опрос раз в 1000 мс только в состоянии Connected).
- Ответ: JSON `{"stat":[{"name":"outbound>>>node-0>>>traffic>>>uplink","value":"<base64>"}]}`; value — 8 байт little-endian (int64). Имена с `>>>direct>>>`, `>>>block>>>`, `>>>api>>>` отбрасываются.
- Дельты суммируются по направлениям uplink/downlink; скорость — разница за окно 1000 мс.
- Выходной IP: GET /stats?pattern=ip... (если ядро не отдаёт — через HTTP-запрос к https://api.ipify.org через активный SOCKS), опрос раз в 300 000 мс, первый — через 4 с после подключения, повтор при сбое — через 8 с.
- Ошибки stats не меняют состояние: три подряд неудачи — запись в журнал, состояние остаётся Connected (ядро может не отдавать stats, но туннель живёт).

## Конкурентность
- Каждое подключение получает номер поколения; результаты старого поколения (запуск, остановка, статистика) отбрасываются — как в ProxyService эталона.
- Одновременно допустим один процесс ядра; повторное подключение сначала останавливает предыдущий.
- Минимальное состояние для подключения: выбранный узел, группы провайдера загружены, порт socks свободен (иначе ошибка «Порт 10808 занят»).

## Скрипты ядра
Файлы xray_no_window.cmd/ps1/vbs из runtime эталона не нужны: процесс запускается без окна средствами JVM. Geo-файлы geoip.dat и geosite.dat читаются ядром из своего каталога и пересоздаются только при поставке новой версии.
