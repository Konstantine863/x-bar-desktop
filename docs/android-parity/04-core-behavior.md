# 04. Ядро поведения Android-клиента X-BAR

Источник: `C:\X-BAR\app\src\main\` (только чтение). Каталог `C:\X-BAR\_backup` не читался.
Все ссылки — `файл:строка` относительно `C:\X-BAR\app\src\main\java\com\xrayclient\app\`, если не указано иное.
Цитаты в кавычках — дословные строки из кода/ресурсов.

> Расхождение с ТЗ: фактические размеры файлов больше указанных в задании — ProxyService.kt 1265 строк (не 1187),
> XrayCore.kt 721 (682), XrayEngine.kt 254 (232), RulesAssistant.kt 294 (261), OfflineAgent.kt 200 (180),
> LlamaRunner.kt 176 (156), SubscriptionManager.kt 1089 (1003), DataStoreManager.kt 949 (801),
> UpdateManager.kt 425 (391), NetUtils.kt 175 (167).

---

## 1. Сборка, версии, зависимости

### 1.1 Идентификаторы и SDK

`C:\X-BAR\app\build.gradle.kts`:

| Параметр | Значение | Строка |
|---|---|---|
| `namespace` | `com.xrayclient.app` | 9 |
| `compileSdk` | `35` | 10 |
| `applicationId` | `com.xrayclient.app` | 13 |
| `minSdk` | `24` | 14 |
| `targetSdk` | `35` | 15 |
| `versionCode` | `8` | 16 |
| `versionName` | `"1.0.7"` | 17 |
| `abiFilters` | `listOf("arm64-v8a", "x86_64")` | 22 |
| `isMinifyEnabled` | `false` (release) | 28 |
| Java source/target | `VERSION_17` | 35-36 |
| Kotlin jvmTarget | `JVM_17` | 60 |
| `useLegacyPackaging` (jniLibs) | `true` | 53 |
| `testOptions.unitTests.isReturnDefaultValues` | `true` | 47 |

Плагины — `C:\X-BAR\build.gradle.kts:3-6`: `com.android.application` `9.5.3`, `org.jetbrains.kotlin.android` `2.2.10`,
`org.jetbrains.kotlin.plugin.compose` `2.2.10`, `org.jetbrains.kotlin.plugin.serialization` `2.2.10`.
Gradle wrapper — `C:\X-BAR\gradle\wrapper\gradle-wrapper.properties:3`: `gradle-9.6.0-bin.zip`.
Файла `gradle/libs.versions.toml` **нет** (в `C:\X-BAR\gradle` только `wrapper/`).

### 1.2 Зависимости (`app/build.gradle.kts:64-110`)

- `androidx.core:core-ktx:1.12.0`
- `androidx.lifecycle:lifecycle-runtime-ktx:2.7.0`
- `androidx.activity:activity-compose:1.8.2`
- `platform("androidx.compose:compose-bom:2024.09.00")` → `ui`, `ui-tooling-preview`, `material3`, `material-icons-core`, `material-icons-extended`
- `androidx.navigation:navigation-compose:2.7.6`
- `androidx.datastore:datastore-preferences:1.0.0`
- `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3`
- `org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1`
- CameraX `camera-core/camera-camera2/camera-lifecycle/camera-view:1.3.1`, `com.google.mlkit:barcode-scanning:17.2.0`
- Локальные AAR: `files("libs/libv2ray.aar")` (xray-core gomobile), `files("libs/hevtunnel-1.0.1.aar")` (hev-socks5-tunnel)
- Тесты: `junit:junit:4.13.2`; androidTest: `androidx.test.ext:junit:1.2.1`, `androidx.test:runner:1.6.2`, `androidx.test:rules:1.6.1`, `androidx.test.uiautomator:uiautomator:2.3.0`, compose-bom + `ui-test-junit4`

Нативные библиотеки llama.cpp лежат в `app/src/main/jniLibs/arm64-v8a/`: `libggml-base.so`, `libggml-cpu-android_armv8.2_1.so`,
`libggml.so`, `libllama-common.so`, `libllama-completion-impl.so`, `libllama.so`, `libllama_completion.so`, `libmtmd.so`.

### 1.3 Манифест (`app/src/main/AndroidManifest.xml`)

Разрешения (5-13): `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`,
`POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `CAMERA`, `REQUEST_INSTALL_PACKAGES`.
`uses-feature android.hardware.camera required="false"` (15).
`<queries>` с `MAIN/LAUNCHER` — видимость приложений для per-app прокси на Android 11+ (18-23).

`<application>` (25-33): `android:name=".XrayApplication"`, `allowBackup="false"`, `usesCleartextTraffic="true"`,
`tools:targetApi="34"`, тема `@style/Theme.XrayClient`.

Компоненты:

| Компонент | Строки | Ключевое |
|---|---|---|
| `.MainActivity` | 35-61 | LAUNCHER; VIEW с `scheme` = `vless`, `vmess`, `trojan`, `ss`, `socks`; `QS_TILE_PREFERENCES` (долгий тап по плитке, Android 13+) |
| `.service.ProxyService` | 63-74 | `exported="false"`, `permission="android.permission.BIND_VPN_SERVICE"`, `foregroundServiceType="specialUse"`, фильтр `android.net.VpnService`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE="vpn"` |
| `.receiver.BootReceiver` | 76-82 | `exported="false"`, только `BOOT_COMPLETED` |
| `.service.TunnelTileService` | 85-94 | `exported="true"`, `BIND_QUICK_SETTINGS_TILE`, иконка `@drawable/ic_tile_logo` |
| `androidx.core.content.FileProvider` | 96-104 | authority `\${applicationId}.fileprovider`, `@xml/file_paths`, `grantUriPermissions="true"` |

**Android-специфика (обязательна к учёту в порте).** VPN-сервис обязан объявить
`BIND_VPN_SERVICE` и `foregroundServiceType="specialUse"` с подтипом `"vpn"` (Android 14+ требует явного типа FGS).
`specialUse` выбран потому, что системного типа «VPN» для FGS не существует.

---

## 2. Точки входа и каналы уведомлений

`XrayApplication.kt:14-21` — порядок инициализации в `onCreate()`:
`AppLog.init(this)` → `DataStoreManager(applicationContext)` → `FastPing.init(this)` → `createNotificationChannels()`.

Канал приложения (`XrayApplication.kt:23-37`): id `"proxy_channel"`, имя `"Прокси-соединение"`,
`IMPORTANCE_LOW`, `description = "Уведомление о состоянии прокси-соединения"`.
Канал сервиса (`ProxyService.kt:975-985`): id `"proxy_service"`, имя `"Прокси"`, `IMPORTANCE_LOW`, `setShowBadge(false)`.
Третий канал — обновлений (`UpdateManager.kt:339-347`): id `"updates_channel"`, имя `"Обновления приложения"`, `IMPORTANCE_HIGH`.
**Факт:** `proxy_channel` создаётся, но уведомления шлются в `proxy_service` — первый фактически не используется.

---

## 3. Жизненный цикл подключения

### 3.1 Запуск из UI — `service/XrayServiceManager.kt`

`object XrayServiceManager` (11) — тонкая обёртка над `ProxyService`.

- `groupKey(providerId, group)` = строка `"group:\$providerId|\$group"` (16).
- `startGroup(context, providerId, group)` (18-29): Intent с `ACTION_START`, extra `server_id` = groupKey, `provider_id`, `group`.
- `start(context, serverId)` (31-39): Intent с `ACTION_START` + `server_id`.
- `send()` (41-54): при `SDK_INT >= O` — `context.startForegroundService(intent)`, иначе `startService`.
- `stop(context)` (56-67): `startService` с `ACTION_STOP`.

### 3.2 Константы действий (`ProxyService.kt:1172-1183`)

```
ACTION_START     = "com.xrayclient.app.action.START"
ACTION_STOP      = "com.xrayclient.app.action.STOP"
ACTION_RECONNECT = "com.xrayclient.app.action.RECONNECT"
ACTION_PING      = "com.xrayclient.app.action.PING"
EXTRA_SERVER_ID = "server_id"; EXTRA_PROVIDER_ID = "provider_id"; EXTRA_GROUP = "group"
CHANNEL_ID = "proxy_service"; NOTIFICATION_ID = 1; TAG = "ProxyService"
```

`serverId` для группы имеет вид `group:<providerId>|<group>`; разбор — `groupKeyOf()` (1210-1217):
`null` для обычного узла, иначе `Pair(providerId, group)`; при пустом providerId/group → `null`.

### 3.3 `onStartCommand` (`ProxyService.kt:99-154`)

| action | Поведение | Возврат |
|---|---|---|
| `ACTION_START` | `watchdogRestarts = 0`, `watchdogExhausted = false`; если `server_id` пуст — `restartLastSession("[NOTIF] connect")`, иначе `startSession(serverId, providerId, group)` | `START_STICKY` |
| `ACTION_STOP` | `ensureForeground()` → `stopTunnel()` | `START_NOT_STICKY` |
| `ACTION_RECONNECT` | сброс watchdog-счётчиков → `restartLastSession("[NOTIF] reconnect")` | `START_STICKY` |
| `ACTION_PING` | `pingCurrentServer()` | `START_STICKY` |
| иное/пусто | `ensureForeground()` → `stopSelf()` | `START_NOT_STICKY` |

`restartLastSession()` (157-177): читает `lastServerId` из DataStore (или берёт `preferredServerId`), при пустом —
уведомление `"Нет сохранённого сервера"` (`R.string.notif_no_saved_server`) и выход; иначе `startSession`.

### 3.4 `startSession` (`ProxyService.kt:291-533`)

1. `gen = ++generation` (292); `RuntimeStatus.serverId = serverId`; `state = CONNECTING`; `error = null`; `upload/download = 0` (295-299).
2. Уведомление: `notification_connecting` + `" · "` + (`group` ?: `connectionLabel()`) (300-302), текст — `"Подключение…"` (`strings.xml:451`).
3. Отмена прежних job'ов (`statsJob`, `connectJob`, `pingJob`), `pingResultUntil = 0` (304-308); `ensureForeground()` (309).
4. Внутри `session.withLock` (мьютекс `session`, 56): `releaseTunnel()` (315) — сначала освободить предыдущее.
5. `loadSettings()` (318) — см. §9; `engine = XrayEngine(settings.socksPort)` (327) — ядро пересоздаётся под порт.
6. `servers = DataStoreManager.loadServers()` (329); `resolvedId = serverId ?: throw "Не передан server_id"` (334);
   `isGroup = !group.isNullOrBlank()` (335). Обычный узел ищется по `id == resolvedId`, иначе `throw "Сервер не найден: \$resolvedId"` (340).
7. `RuntimeStatus.host/port` = address/port целевого узла (353-354). `loadProviders()`; провайдер — по `providerId` группы
   или по `server.providerId` (356-361).
8. `logUnsupportedParams(provider)` (369) — см. §17.
9. Проверка `gen != generation` → `releaseTunnel()` и выход из `withLock` (371-375).
10. TUN (`ProxyService.kt:377-396`):
```kotlin
val builder = Builder()
    .setSession("X-BAR")
    .addAddress("10.1.10.1", 30)
    .addRoute("0.0.0.0", 0)
    .addDnsServer("1.1.1.1")
    .setMtu(8500)
applyTunParams(builder, provider, settings)
val fd = builder.establish() ?: throw IllegalStateException("VPN не разрешён пользователем")
```
11. `geoDir = ensureGeoAssets()` → `GeoAssets.ensure(this)` (405, 938).
12. Выбор базового конфига (408-425):
   - `customConfig(provider) != null` → кастомный конфиг подписки (`custom-tunnel-config`);
   - `isGroup` → `provider.rawConfigs[group]` (конфиг группы из подписки, в нём уже есть `balancers`), иначе
     `XrayCore.buildGroupConfig(group, groupNodes, settings.socksPort)`, иначе `throw "В группе \"\$group\" нет узлов"`;
   - иначе `XrayCore.buildConfig(server!!, settings.socksPort)`.
13. Пайплайн преобразования конфига (426-438) — строго в этом порядке:
```kotlin
XrayCore.applySocksAuth(
    XrayCore.applyMux(
        XrayCore.applyLocalSettings(XrayCore.ensureStats(baseConfig), settings, provider),
        provider, settings.mux, settings.muxTcp, settings.muxXudp, settings.muxQuic),
    socksAuth.first, socksAuth.second)
```
14. `engine.start(config, geoDir)`; при `false` → `throw IllegalStateException(engine.lastError() ?: "xray-core не запустился")` (440-442).
15. Повторная проверка `generation` (448-452).
16. Предупреждение, если логин SOCKS задан, а пароль пуст (455-457): `"socks-логин задан, но пароль пуст: tun2socks пойдёт с пустым паролем"`.
17. `HevTunnel.start(this, fd.fd, socksAuth.first, socksAuth.second, settings.socksPort)`, `tunnelStarted = true` (458-465).
18. Проверка `generation` (473-477) → `RuntimeStatus.state = CONNECTED`, `connectedAtMs`, сброс скоростей, `lastTickMs` (479-484).
19. `updateNotification(notificationText())`; асинхронно `saveLastServerId(resolvedId)` (485-493).
20. `statsJob = scope.launch { statsLoop(gen) }` (494).
21. `check-url-via-proxy`: если провайдер передал параметр и он включён — `checkUrlViaProxy(url, gen, socksPort, routingUa)` (495-500).
22. `currentSocksPort = settings.socksPort`, `lastIpTickMs`; сброс `exitIp`; через `delay(4_000)` → `refreshExitIp`,
    если IP всё ещё `null` — ещё через `delay(8_000)` повтор (501-515).

Обработка ошибок (516-530): `CancellationException` → `releaseTunnel()` + rethrow; `Exception` → `releaseTunnel()`, и если
сессия актуальна: `state = ERROR`, `error = e.message ?: e.javaClass.simpleName`, `stopSelf()`; для устаревшей сессии — только лог.

### 3.5 Остановка

`stopTunnel()` (`ProxyService.kt:912-936`): `generation++`; отмена `connectJob/statsJob/pingJob`; `watchdogRestarts = 0`,
`watchdogExhausted = false`; `RuntimeStatus.reset()`; `lastNotificationText = null`; затем в `releaseScope` —
`session.withLock { releaseTunnel() }` → `stopForeground(STOP_FOREGROUND_REMOVE)` → `stopSelf()`.
Порядок принципиален (комментарий 928-929): «Сначала реально снимаем туннель (TUN + ядро), только потом теряем foreground и останавливаем сервис».

`releaseTunnel()` (940-965): `HevTunnel.stop()` (если `tunnelStarted`) → `engine.stop()` → `tun?.close()` → `tun = null`.
Закрытие TUN выполняется даже при исключении остановки ядра (комментарий 952).

`onDestroy()` (271-289): `generation++`, `scope.cancel()`, затем синхронно
`runBlocking { withTimeoutOrNull(3_000) { session.withLock { releaseTunnel() } } }` (279-283) — таймаут **3000 мс**;
затем `releaseScope.cancel()`, `stopForeground(STOP_FOREGROUND_REMOVE)`.
Причина (комментарий 275-276): «если уйти в фон, процесс могут убить раньше, чем закроется TUN, и VPN-интерфейс останется поднятым».

`onRevoke()` (265-269): лог `"[SERVICE] onRevoke: VPN-разрешение отозвано пользователем/системой"` → `stopTunnel()` → `super.onRevoke()`.

### 3.6 Параметры TUN: per-app, LAN, excludeRoute (`ProxyService.kt:594-757`)

`applyTunParams` (594-673):
1. Если `packageName` есть в `settings.perAppList` — убирается из списка (596-601), лог `"[PERAPP] пакет приложения \$packageName убран из списка (петля/дубль)"`.
2. `providerPerApp = provider?.isParamEnabled(Managed.PER_APP_MODE) == true` (602).
   `settingsAllowList = !providerPerApp && perAppMode == "on" && perAppList.isNotEmpty()` (603-605).
3. Если это **не** allowlist — `builder.addDisallowedApplication(packageName)` (608-614): «себя из VPN исключаем всегда
   (иначе петля: xray -> tun -> xray), кроме allowlist-режима». В allowlist своё приложение не исключается (оно вне списка и ходит напрямую).
4. per-app: приоритет у параметра подписки `applyPerApp`, иначе `applySettingsPerApp` (618-622).
5. `if (settings.lan) applyLan(builder)` (623).
6. `provider == null` → лог «маршрутизация по умолчанию: 0.0.0.0/0, локальные сети в туннеле» и выход (624-627).
7. `include-all-networks-enable`: `true` — лог, что маршрут по умолчанию 0.0.0.0/0; `false` — предупреждение
   `"include-all-networks-enable=false не реализуемо: Android-туннель всегда ловит 0.0.0.0/0"` (628-634).
8. `exclude-local-networks-enable=true` → в набор CIDR добавляются `LOCAL_CIDRS` (636-642).
9. `exclude-routes` (строка через запятую) добавляется к тому же набору (643-648).
10. `excludeRoute` доступен только с **API 33**: при `SDK_INT < TIRAMISU` — предупреждение
    `"excludeRoute недоступен на API ... (< 33): N подсетей не исключены"` и выход (650-657).
11. Каждый CIDR парсится `parseCidr` → `IpPrefix(InetAddress.getByName(address), length)`; проверка длины `0..32`
    в `parseCidrParts` (1226-1231); некорректный — лог `"exclude-routes: некорректный CIDR '...', пропуск"`, `excludeRoute` в try/catch.

`LOCAL_CIDRS` (1253-1259): `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `127.0.0.0/8`.

`applyPerApp` (678-712): режим `per-app-proxy-mode`: `"on"` → allowlist, `"bypass"/"off"` → denylist, иное — предупреждение
`"per-app-proxy-mode неизвестен: '...', обычный режим"`. Инверсия — `per-app-proxy-list-invert` (`PER_APP_BYPASS`): `allow = if (invert) !allowFromMode else allowFromMode`.
Список — `per-app-proxy-list` через запятую; неустановленные пакеты отбрасываются (`isPackageInstalled`, 759-764) с логом
`"per-app: N пакетов не установлены и пропущены"`. Затем `addAllowedApplication`/`addDisallowedApplication` в try/catch.

`applySettingsPerApp` (718-742): режимы только `"on"` (allow) и `"bypass"` (deny); пустой список — предупреждение
`"mode=\$mode, но список приложений пуст — правило не применяю"`.

`applyLan` (745-757): `builder.allowFamily(OsConstants.AF_INET)` + `builder.allowBypass()`; лог
`"[LAN] allowFamily(AF_INET) + allowBypass(): локальная сеть не блокируется"`.

**Android-специфика.** `allowBypass()` разрешает приложениям обходить VPN (локальная сеть/принтеры);
`excludeRoute(IpPrefix)` существует только с API 33 — на 24-32 исключение подсетей не реализуемо;
allowlist per-app несовместим с исключением своего пакета.

### 3.7 Watchdog (`ProxyService.kt:823-880`, константы 1189-1190)

- Включается настройкой `watchdog_enabled` (default `false`), читается один раз при старте `statsLoop`.
- `WATCHDOG_IDLE_SECONDS = 30L`, `MAX_WATCHDOG_RESTARTS = 3`.
- Работает только при `state == CONNECTED`. Сравнивается суммарный объём `total = totalUp + totalDown` на каждом тике (1 с):
  изменение → `watchdogLastChangeAt = now`, `watchdogExhausted = false`, счётчик перезапусков сбрасывается.
- Нет изменения `>= 30` с и `watchdogRestarts < 3` → `watchdogRestarts++`, `watchdogLastChangeAt = now`,
  `restartLastSession("[WATCHDOG]", RuntimeStatus.serverId)`.
- При `watchdogRestarts >= 3` → `watchdogExhausted = true`, лог `"[WATCHDOG] попытки исчерпаны"`; блокировка держится до
  смены состояния (снимается в `ACTION_START`/`ACTION_RECONNECT` и при возобновлении трафика).
- Порог 30 с совпадает с порогом анализатора `TRAFFIC_IDLE_MS = 30_000L` (`RulesAssistant.kt:32`).

### 3.8 Цикл статистики и уведомлений (`ProxyService.kt:817-910`)

Интервал — `delay(1_000)` (908). Каждый тик:
1. Проверка `gen != generation` → выход.
2. Каждый 5-й тик перечитывает `notificationLines` из DataStore (841-843).
3. `val (up, down) = engine.traffic()` — **дельты** с прошлого запроса, накапливаются в `totalUp/totalDown` → `RuntimeStatus.upload/download` (844-848).
4. Watchdog (см. §3.7).
5. Скорость: `speedUpBps = up * 1000.0 / dtMs` при `dtMs > 200L` (883-889), где `dtMs = nowTick - lastTickMs`.
6. Каждый 10-й тик — лог `"[TRAFFIC] итого upload=..., download=... (дельта .../...)"`.
7. Если не активно окно пинга (`pingResultUntil`) — `updateNotification(notificationText())` каждую секунду (894-898).
8. Внешний IP перепроверяется при `ipTickNow - lastIpTickMs >= IP_REFRESH_MS` (5 мин, 300000 мс) (899-906).

### 3.9 Внешний IP (`ProxyService.kt:1082-1137`)

Только через SOCKS (комментарий 1091-1092: «TUN не перехватывает трафик самого VPN-приложения, поэтому „обычный“ запрос
вернул бы адрес провайдера, а не узла»). Источники (`IP_CHECK_URLS`, 1195-1201), по порядку до первого успеха:
`https://ifconfig.me/ip`, `https://api.ipify.org`, `https://icanhazip.com`, `http://ip-api.com/line?fields=query`.
Таймауты connect/read — **6000 мс**; заголовки `User-Agent: Xray/3.5.0`, `Accept: text/plain, */*`.
Валидация: строка длиной `7..15` и ровно 3 точки, иначе regex `\b(?:\d{1,3}\.){3}\d{1,3}\b`.
Флаг `exitIpRefreshing` защищает от параллельных запросов; результат живёт `IP_REFRESH_MS`.

### 3.10 Проверка check-url-via-proxy (`ProxyService.kt:777-815`)

Только `http://`/`https://`; `Proxy(Type.SOCKS, 127.0.0.1:socksPort)`; `GET`, `connectTimeout = 10_000`, `readTimeout = 10_000`,
`instanceFollowRedirects = true`, `User-Agent` = `routingUa`, при пустом — `"Xray/3.5.0"`. В лог пишется код ответа и размер тела.

---

## 4. Конфиг xray-core (JSON)

### 4.1 `buildConfig(server, socksPort)` — `core/XrayCore.kt:438-475`

Собирается ровно такой объект:
```json
{
  "log": { "loglevel": "warning" },
  "stats": {},
  "policy": { "system": { "statsOutboundUplink": true, "statsOutboundDownlink": true } },
  "inbounds": [ {
      "tag": "socks-in", "listen": "127.0.0.1", "port": <socksPort>, "protocol": "socks",
      "settings": { "auth": "noauth", "udp": true, "ip": "127.0.0.1" }
  } ],
  "outbounds": [ <buildOutbound(server)> ]
}
```
Константы: `DEFAULT_SOCKS_PORT = 10808`, `DEFAULT_HTTP_PORT = 10809` (19-20).

### 4.2 `buildOutbound(server, tag = "proxy")` — `XrayCore.kt:579-650`

Общие ключи: `tag`, `protocol` (`VLESS→"vless"`, `VMess→"vmess"`, `Trojan→"trojan"`, `Shadowsocks→"shadowsocks"`, `Socks→"socks"`), `settings`, `streamSettings`.

- **VLESS/VMess** → `settings.vnext[0]`: `address`, `port`, `users[0]`: `id` = `server.uuid`;
  VMess дополнительно `alterId` и `security: "auto"`; VLESS — `encryption: "none"` и `flow` (если не пуст).
- **Trojan** → `settings.servers[0]`: `address`, `port`, `password`.
- **Shadowsocks** → `settings.servers[0]`: `address`, `port`, `method`, `password`.
- **SOCKS** → `settings.servers[0]`: `address`, `port`; `users[0] = {user, pass}` только если задан username или password.

`streamSettings` берётся из `server.streamJson` как есть (`rawStream`, 652-657) — «поток из подписки (xray JSON) переносим как есть:
там padding/host/extra, которые нельзя восстановить из URI»; при пустом — `buildStreamSettings` (659-713):

- `network`: `"h2" → "http"`; `"tcp"|"ws"|"grpc"|"http"|"xhttp"` как есть; иное → `"tcp"`.
- `security`: `"tls"|"reality"` как есть, иное → `"none"`.
- `tls`: `tlsSettings { serverName?, fingerprint?, allowInsecure?: true, alpn? }` (пустые поля не пишутся).
- `reality`: `realitySettings { serverName?, fingerprint?, publicKey?, shortId? }`.
- `ws` → `wsSettings { path (default "/"), headers.Host? }`; `grpc` → `grpcSettings { serviceName? }`;
  `xhttp` → `xhttpSettings { path, host? }`; `http` → `httpSettings { path, host: [host]? }`.
- `alpn` разбивается по запятой в массив (`putAlpn`, 715-720).

### 4.3 `ensureStats(json)` — `XrayCore.kt:98-115`

Если `stats` не объект — добавляется `{}`; в `policy.system` досоздаются `statsOutboundUplink = true`,
`statsOutboundDownlink = true`, если их не было. Идемпотентна. Причина (94-96): «Конфиги панели часто приходят без секции stats —
без неё счётчики трафика пустые».

### 4.4 `applyMux(...)` — `XrayCore.kt:121-185`

- Приоритет: `mux-enable` подписки (`isParamEnabled`), иначе настройка `mux_enable`, иначе переданный `muxEnabled`.
- `concurrency` = `mux-tcp-connections` подписки (`> 0`), иначе `muxTcp`; `xudpConcurrency` = `mux-xudp`, иначе `muxXudp`.
- `xudpProxyUDP443` из `mux-quic`: `reject|allow|skip` как есть, `"accept" → "allow"`, иное → `"skip"`.
- Блок добавляется каждому outbound с protocol в `MUX_PROTOCOLS = {"vless","vmess","trojan","shadowsocks","socks"}` (31):
```json
"mux": { "enabled": true, "concurrency": 8, "xudpConcurrency": 8, "xudpProxyUDP443": "skip" }
```
- Нет подходящих outbound'ов → лог `"[MUX] в конфиге нет прокси-аутбаундов, пропуск"`, конфиг без изменений.

### 4.5 SOCKS-авторизация — `XrayCore.kt:191-262`

`resolveSocksAuth(provider, settings)`:
- `socks-auth-mode` подписки (если параметр включён): `"manual"` → `(socks-auth-user, socks-auth-password)` при непустом user,
  иначе предупреждение `"socks-auth-mode=manual, но socks-auth-user пуст — оставляю noauth"`; `"disable"` игнорируется
  («локальный SOCKS нужен туннелю, оставляю noauth»); иное → noauth. В обоих случаях возврат `"" to ""`.
- Иначе настройки: `settings.socksAuth && settings.socksUser.isNotEmpty()` → пара из настроек; иначе `"" to ""`.

`applySocksAuth(json, user, pass)` (219-262): каждому inbound с `protocol == "socks"` переписывается `settings`:
при `manual` — `auth: "password"`, `accounts: [{user, pass}]`, иначе `auth: "noauth"`; всегда `udp: true`, `ip: "127.0.0.1"`.

### 4.6 `applyLocalSettings(json, settings, provider)` — `XrayCore.kt:268-297`

Приоритет подписки для двух параметров (269-279): `sniffing-enable` → `sniff`, `dns-from-json-enable` → `dnsJson`.
Порядок преобразований:
1. `rewriteSocksInbound(root, settings.socksPort)` (300-327): порт socks-inbound = порту из настроек (иначе hev.yaml не совпадёт);
   если socks-inbound не найден — **добавляется** inbound `tag="socks-in"`, `listen="127.0.0.1"`, `protocol="socks"`,
   `settings { auth: "noauth", udp: true, ip: "127.0.0.1" }`.
2. `withHttpInbound(root, httpInbound, httpPort, sniff)` (329-349): HTTP-inbound отключается, если `httpPort == socksPort`
   (один порт на два inbound'а — xray не поднимется), лог `"[INBOUND] http-порт совпал с socks-портом ... HTTP-inbound пропущен"`.
   Inbound: `tag="http-in"`, `listen="127.0.0.1"`, `protocol="http"`, `settings { allowTransparent: false }`, плюс `sniffing` если включён.
   Прежний `http-in` всегда удаляется перед добавлением.
3. `withSniffing(root)` при `sniff` (351-367): каждому inbound без собственного `sniffing` дописывается
   `{ enabled: true, destOverride: ["http","tls","quic"], routeOnly: true }` (`sniffingObject`, 369-377). Существующий `sniffing` подписки не перетирается.
4. `withDns(root, settings)` — **только если `!dnsJson && dnsLocal`** (290): `dns { servers: [dnsIp, dnsDoh?] }`.
   Лог поясняет: `"dns-port=... (DNS-листенер не поднимается: tun2socks не перехватывает DNS)"` (385-389).
5. `withFragment(root)` при `settings.fragment` (400-432): outbound `tag="fragment"`, `protocol="freedom"`,
   `settings.fragment = { packets: "tlshello", length: "100-200", interval: "10-20" }`; каждому прокси-аутбаунду
   (protocol не из `NON_PROXY_PROTOCOLS = {"freedom","blackhole","dns"}`) в `streamSettings.sockopt.dialerProxy` пишется `"fragment"`.
   Причина (396-398): «Через routing не направляем: правило inbound → fragment пустило бы трафик напрямую, мимо прокси».

### 4.7 Групповой конфиг `buildGroupConfig(group, nodes, socksPort)` — `XrayCore.kt:500-577`

- Теги узлов: `node-0..node-N` (502).
- Каскад линий по префиксу имени (по lowercase) (505-516): `"stable-link"` → `balancer_stable`, `"white-link"` → `balancer_white`,
  `"cdn-link"` → `balancer_cdn`, остальные → `balancer_other`.
- Тело: `log.loglevel="warning"`, `stats {}`, `policy.system { statsOutboundUplink: true, statsOutboundDownlink: true }`,
  socks-inbound `127.0.0.1:<socksPort>`, outbounds по узлам.
- `burstObservatory`:
```json
{ "subjectSelector": ["node-0", "..."],
  "pingConfig": { "destination": "https://cp.cloudflare.com/generate_204",
                  "connectivity": "https://cp.cloudflare.com/generate_204",
                  "interval": "180s", "timeout": "5s" } }
```
- `routing.balancers[]`: `{ tag, selector: [...], strategy: { type: "leastPing" }, fallbackTag }`, где
  `fallbackTag` = следующий балансировщик, у последнего — `"block"`.
- `routing.rules[]`: одно правило `{ type: "field", inboundTag: ["socks-in"], balancerTag: <первый балансировщик> }`.

### 4.8 Кастомный конфиг и конфиг панели

`ProxyService.customConfig(provider)` (536-551): берётся только если `Managed.CUSTOM_CONFIG`
(`custom-tunnel-config`) включён у провайдера; значение должно парситься в `JsonObject`, иначе лог
`"[CONFIG] custom-tunnel-config не JSON-объект, откат на обычный конфиг"`. Используется **целиком** как базовый конфиг
(дальше к нему применяются `ensureStats/applyLocalSettings/applyMux/applySocksAuth`).

Конфиг группы из подписки (`provider.rawConfigs[group]`) имеет приоритет над локальной сборкой — лог
`"[CONFIG] беру конфиг группы из подписки (N симв.) — балансировщик панели"` и `XrayCore.describePanelBalancing(fromPanel)`
(480-494) описывает `outbounds` и `balancers` (формат `tag[selectors]->fallback`).

**Важно для порта:** собственный конфиг приложения не содержит `routing`, `dns`, `geoip:`/`geosite:` правил —
маршрутизация приходит только из конфига панели; локально добавляются лишь inbound'ы, sniffing, mux, fragment и (опционально) секция `dns`.
`FastPing` дополнительно вырезает `routing` и `dns` из конфига перед замером именно потому, что правила `geoip:`/`geosite:`
требуют `.dat` рядом с ядром (`FastPing.kt:27-39`).

### 4.9 tun2socks — `service/HevTunnel.kt`

Файл `filesDir/hev.yaml` (27). YAML (`buildConfig`, 59-71) — байт-в-байт:
```yaml
tunnel:
  mtu: 8500
  log-level: warn
socks5:
  port: <socksPort>
  address: 127.0.0.1
  udp: udp
```
Плюс, только если заданы и логин, и пароль (67-70): `username: "..."/password: "..."` (YAML-экранирование `\\`, `"`, `\r`, `\n` — 74-78).
Файл перезаписывается только при изменении содержимого (40-45).
Запуск: `TProxyService.TProxyStartService(file.absolutePath, fd)`; остановка: `TProxyService.TProxyStopService()` (80-89).
Порт в hev.yaml **обязан** совпадать с socks-inbound (`HevTunnel.kt:16-18`), MTU 8500 совпадает с `VpnService.Builder.setMtu(8500)`.

---

## 5. Движок xray — `core/XrayEngine.kt`

- `SOCKS_PORT = 10808`, `SOCKS_TIMEOUT_MS = 5000L` (14-15).
- Ядро живёт в отдельном потоке, потому что `core.startLoop` блокирующий (комментарий 19-21).
- `start(config, geoDir)` (60-101): `logBalancers(config)` → `stop()` → `Libv2ray.initCoreEnv(geoDir, "")` (если `geoDir != null`) →
  `Libv2ray.newCoreController(callback)` → поток `"xray-core"` с `core.startLoop(config, 0)` → `awaitSocks(5000)`.
- Callback (`CoreCallbackHandler`, 29-44): `onEmitStatus(code, message)` логирует и возвращает `0L`; `startup()/shutdown()` возвращают `0L`.
- `stop()` (122-154): `core.stopLoop()`, затем `thread.join(2000)`; если поток жив — предупреждение
  `"[XRAY] поток xray-core не завершился за 2000 мс"`.
- `traffic()` (156-193): `core.queryAllOutboundTrafficStats()`, формат ответа ядра — `"tag,direction,value;tag,direction,value;"`
  (173); `direction` = `uplink`/`downlink`; пустая строка — 0/0. Подробный лог — каждый 10-й запрос.
- `awaitSocks(timeout)` (215-253): цикл TCP-connect на `127.0.0.1:<socksPort>` с таймаутом попытки **300 мс** и паузой **100 мс**;
  досрочный выход, если `lastError != null` (ядро упало).
- `logBalancers` (104-120): пишет число `routing.balancers`, число `routing.rules`, наличие `burstObservatory`/`observatory`,
  стратегии (`strategy.type`).

`core/GeoAssets.kt`: копирует `geoip.dat` и `geosite.dat` из `assets` в `filesDir/xray-assets` один раз
(файлы с `length() > 0` уже есть — копирование не повторяется, 18), возвращает каталог. Ошибка только логируется.
Причина (7-10): «xray ищет geoip.dat/geosite.dat на диске, а они лежат в assets AAR».
## 6. Парсинг подписки — `data/SubscriptionManager.kt`

### 6.1 Константы и вход (`85-103`)

| Константа | Значение |
|---|---|
| `TAG` | `"Subscription"` |
| `TIMEOUT_MS` | `20_000` (connect и read) |
| `DEFAULT_TLS_PORT` | `443` |
| `DEFAULT_SOCKS_PORT` | `1080` |
| `USER_AGENT` | `"Happ"` |
| `APP_VERSION_FALLBACK` | `"4.10.1"` |
| `STUB_ADDRESSES` | `setOf("0.0.0.0", "127.0.0.1")` |

Причина выбора UA (94-99): «Панель BAR-COM отдаёт реальные узлы только „известным“ клиентам; с префиксом `xray` приходит
заглушка 127.0.0.1, с `Happ` — нормальный конфиг (проверено на панели провайдера)».

### 6.2 Диспетчеризация `parseSubscription(url)` (132-152)

1. `skippedCount = 0`; пустой вход → `Pair(emptyList(), SubscriptionMetadata())`.
2. `scheme = input.substringBefore("://", "")`; `singleLine = !contains('\n') && !contains('\r')`.
3. Ветвление:
   - `"vless"|"vmess"|"trojan"|"ss"|"socks"` → одна ссылка (если `singleLine`) либо `parseLines`;
   - `"https"|"http"` → `fetchSubscription(input)` (сеть);
   - иначе → `parseLines(input)` (текст/буфер).
4. Лог итога: `"parseSubscription: итог parsed=N, skipped=M, тип=..."`.

`parseSubscription(urls: List<String>)` (113-130) — перебор основного и резервных адресов: первый, давший непустой список,
побеждает; лог `"резервный адрес #N сработал: ..."` / `"адрес #N без узлов: ..."`; при полном провале возвращается последний результат.

### 6.3 Текстовый список `parseLines(raw)` (170-182)

- Снимается BOM `\uFEFF`, выполняется `trim()`.
- Если в тексте нет `"://"` — пробуется `base64Decode`; декодированное используется, если содержит `"://"` (подписка в Base64).
- Строки: `trim()`, отбрасываются пустые, начинающиеся с `"#"` и `"//"`; остальные — `parseLink`.

### 6.4 Ссылки `parseLink(raw)` (186-208)

Распознавание по префиксу: `vless://`, `vmess://`, `trojan://`, `ss://`, `socks://`.
**Пропускаются намеренно:** `hysteria2://` и `hy2://` — `"hysteria2/hy2 не поддерживается xray-core"` (195-197);
неизвестная схема — `"неизвестная схема '...'"`; строка без `://` — `"строка не похожа на ссылку"`.
Адрес-заглушка панели отбрасывается: `server.address in STUB_ADDRESSES || server.port == 1` → `"заглушка панели (addr:port) — нужен HWID"` (201-203).
Каждый пропуск увеличивает `skippedCount` (`skip()`, 210-214).

Разбор параметров ссылки:
- **VLESS** (216-244): `uuid` из userInfo (percent-decode без «+»→пробел), `host:port` (default 443), query-ключи:
  `type` (default `"tcp"`), `path`, `host`, `servicename`, `security`→`mapTls`, `sni`, `alpn`, `fp`, `pbk`, `sid`, `allowinsecure`, `flow`.
- **VMess** (246-277): тело после `vmess://` до `#` → Base64 → JSON: `add` (обязателен), `port` (default 443), `net` (default `"tcp"`),
  `ps` (имя, default `"VMess addr:port"`), `id`, `aid` (default 0), `scy` → `method`, `path`, `host`, `tls`, `sni`, `alpn`.
- **Trojan** (279-307): пароль из userInfo; `type`/`path`/`host`/`servicename`/`sni`/`alpn`/`fp`/`allowinsecure`/`flow`.
  **TLS по умолчанию включён**: `tls = if (security == null) "tls" else mapTls(security)` (299-300).
- **Shadowsocks** (309-346): два формата — `ss://base64(method:password)@host:port` и `ss://base64(method:password@host:port)`;
  имя — из fragment (percent-decode), иначе `"Shadowsocks host:port"`.
- **SOCKS** (348-374): userInfo как `base64(user:pass)` либо plain `user:pass`; default-порт `1080`.

`mapTls` (1044-1048): `"tls"|"xtls" → "tls"`, `"reality" → "reality"`, иное → `"none"`.
`splitLink` (983-1003): `scheme://userInfo@hostPort?query#fragment` (userInfo — по **последнему** `@`).
`parseHostPort` (1005-1024): поддержка IPv6 в `[..]`, порт по последнему `:`, при отсутствии/нечисле — default.
`parseQuery` (1026-1037): ключи в нижнем регистре, значения percent-decode.
`base64Decode` (1075-1087): терпимый — удаляет пробелы, `-→+`, `_→/`, добавляет padding, `Base64.NO_WRAP`.

### 6.5 HTTP-загрузка `fetchSubscription(url)` (378-460)

Заголовки запроса (392-404):
```
User-Agent: "Happ/Android/<HWID>"     (без HWID: "Happ/Android")
Accept: "*/*"
x-hwid: <HWID>
x-device-os: "android"
x-ver-os: Build.VERSION.RELEASE
x-device-model: Build.MODEL
x-ver-app: <versionName приложения>
```
`requestMethod = "GET"`, `connectTimeout = readTimeout = 20_000`, `instanceFollowRedirects = true`.
Тело читается как UTF-8 даже для не-2xx (`errorStream`), но не-2xx только логируется — разбор продолжается.

Определение формата (423-430):
- тело начинается с `[` или `{` → **«JSON (xray-конфиг)»**;
- содержит `"://"` → **«URI-список»**;
- иначе → Base64, при успешном декодировании и наличии `://` — **«URI-список в Base64»**.

Ветка JSON: `parseJsonConfigs(text)` → `(servers, configs)`, метаданные дополняются `rawConfigs = configs` (432-436).
Ветка URI: метаданные из тела (комментарии `#`) накладываются поверх заголовков — `fromBody.over(fromHeaders)` (443-447),
затем `parseLines`.

### 6.6 HWID (`DataStoreManager.kt:609-644`)

- Формат: **32 hex-символа в верхнем регистре** (комментарий 609).
- `getOrCreateHwid()`: если значение есть — возвращает; иначе генерирует и пишет **только если ключ всё ещё пуст** (614-616, защита от гонки).
- `generateDeviceHwid()` (626-639): материал `"$androidId|${Build.FINGERPRINT}|${packageName}|$salt"`,
  `MessageDigest.getInstance("SHA-256")`, `"%02X".format(byte)` по всем байтам, `.take(32)`.
- `androidId` — `Settings.Secure.ANDROID_ID`; соль — SharedPreferences **`"hwid_prefs"`**, ключ **`"hwid_salt"`**,
  генерируется `UUID.randomUUID().toString()` один раз. Соль живёт только до сброса данных приложения.

### 6.7 JSON-конфиги панели `parseJsonConfigs(content)` (475-630)

- Корень: `JsonArray` объектов или один `JsonObject`; иначе пусто.
- Для каждого конфига: `configDescription = meta.serverDescription` (505), `fallbackName = remarks ?: description` (506).
  Если имя непустое и есть `outbounds` — **готовый конфиг группы** сохраняется в `configsByGroup[fallbackName]` (509-511).
- Для каждого outbound: `protocolOf` (678-685) знает только `vless|vmess|trojan|shadowsocks/ss|socks`, прочее считается пропуском по протоколу.
- Извлечение (529-559): VLESS/VMess — `settings.vnext[0].{address,port}` + `users[0].{id,flow,alterId}`;
  Trojan — `servers[0].{address,port,password}`; Shadowsocks — `+ method`; SOCKS — `servers[0].users[0].{user,pass}`.
- Фильтры: пустой/заглушечный адрес или `port == 1` → `skippedAddress` (562-567); `port == null || <=0 || >65535` → `skippedPort` (568-572).
- Дедупликация по ключу `"${protocol}|${address}|${port}|${credential}|${fallbackName}|${rawName}"` (581-585), где credential —
  uuid / `"user:pass"` / password.
- Имя узла: `outbound.tag`, при пустом — `remarks`, при пустом — `"${protocol} addr:port"`; дубли имён нумеруются счётчиком `nameCounts` (588-590).
  **Группа узла = `remarks` конфига** (комментарий 579: «группа = название конфига (remarks), имя = тег outbound'а»).
- `parseStream(outbound)` (646-676) заполняет `StreamFields`: `network` (default `"tcp"`, lowercase), `path` (ws→xhttp),
  `host` (ws.headers.Host → xhttp.headers.Host → xhttp.host), `serviceName` (grpc), `tls` (`mapTls(security)`),
  `sni` (tls.serverName → reality.serverName), `alpn` (массив или строка через запятую), `fingerprint` (tls → reality),
  `publicKey`/`shortId` (reality), `allowInsecure`.
- Оригинальный `streamSettings` сохраняется в `Server.streamJson` (617) и позже переносится в конфиг как есть.
- Итоговый лог (623-628): число конфигов, добавленных, пропущенных по протоколу/адресу/порту/дубликатам, переименованных, групп.

### 6.8 Метаданные: заголовки (`809-831`)

| Заголовок | Поле |
|---|---|
| `profile-title` | `title` (префикс `base64:` → Base64-декод, 934-938) |
| `content-disposition` → `filename=` | fallback для `title` (941-950) |
| `profile-description` | `description` |
| `support-url` | `supportUrl` |
| `profile-web-page-url` | `webPageUrl` |
| `profile-update-interval` | `updateInterval` (часы, `toIntOrNull`) |
| `subscription-userinfo` | `upload/download/total/expire` (формат `k=v;`, 960-971) |
| `profile-banner-url` | `bannerUrl` |
| `profile-hide-app-update-button` | `hideUpdateButton` |
| `profile-announcement-url` | `announcementUrl` |
| `profile-home-url` | `homeUrl` |
| `profile-show-node-list` | `showNodeList` |
| `profile-show-provider-list` | `showProviderList` |
| `profile-show-rule-list` | `showRuleList` |
| все ключи `Managed.ALL` | `params` (`collectParams`, 847-856, только непустые) |
| `fallback-url`, `fallback-url_2..9` (+ варианты `-N` и `N`) | `backupUrls` (`collectFallbackUrls`, 835-844) |

Булевы значения трактуются как `"1"|"true"|"yes"` → true, `"0"|"false"|"no"` → false, иное → `null` (1055-1059).

### 6.9 Метаданные из тела (`858-931`)

Читаются только строки-комментарии, начинающиеся с `#`: `"#key: value"`. Поддерживаются те же ключи, что и в заголовках
(`profile-title`, `profile-description`, `support-url`, `profile-web-page-url`, `profile-update-interval`, `subscription-userinfo`,
`profile-banner-url`, `profile-hide-app-update-button`, `profile-announcement-url`, `profile-home-url`, `profile-show-node-list`,
`profile-show-provider-list`, `profile-show-rule-list`, все `Managed.ALL`), а также `fallback-url*`.
Приоритет: тело поверх заголовков (`over`, 758-777; `params = base.params + params`, `backupUrls + base.backupUrls` с `distinct()`).

### 6.10 Метаданные → `Provider` (`toProvider`, 59-83)

- `id` сохраняется от предыдущего провайдера, иначе новый `UUID`.
- `updateIntervalMinutes = (updateInterval ?: 0) * 60` (68); `expireAt = expire * 1000L` (73); `updatedAt = now`.
- `pinned`: `subscription-pin` = `"1"|"true"`, иначе прежнее значение, иначе `false` (74-75).
- `features = transmittedFeatures` (только реально переданные флаги; 796-803): `node_list`, `provider_list`, `rule_list`,
  `update_button = !hideUpdateButton`, `banner = bannerUrl.isNotEmpty()`, `auto_update = updateInterval > 0`.
- `disabledFeatures = previous.disabledFeatures - transmitted.keys` и `disabledParams = previous.disabledParams - params.keys`
  — «обновление подписки снова их включает» (77-79).

---

## 7. Пинг и статистика

### 7.1 Трафик

Источник — `XrayEngine.traffic()` (см. §5): `queryAllOutboundTrafficStats()`, формат `"tag,direction,value;"`,
суммирование по `uplink`/`downlink`. Ядру добавляется `stats {}` + `policy.system.statsOutbound*` через `ensureStats`.
Накопление и скорость — в `statsLoop` (§3.8). Текстовое форматирование (`ProxyService.formatTraffic`, 1164-1170):
`>= 1<<40 → "%.1f ТБ"`, `>= 1<<30 → "%.1f ГБ"`, `>= 1<<20 → "%.1f МБ"`, `>= 1<<10 → "%.0f КБ"`, иначе `"$bytes Б"`.
Длительность (1144-1150): `h > 0 → "%d:%02d:%02d"`, иначе `"%02d:%02d"`.

### 7.2 Пять методов пинга (`ui/screens/PingScreen.kt:43-47`, `ServerListScreen.kt:122-129`)

| Значение | Смысл | Реализация |
|---|---|---|
| `proxy-head` (default) | HEAD через локальный SOCKS туннельного ядра | `FastPing.measure(config)` |
| `proxy-get` | GET через прокси (тот же путь, что `proxy-head` в замере) | `FastPing.measure(config)` |
| `tcp` | TCP-connect до узла напрямую | `NetPing.tcpLatency` |
| `icmp` | системный `ping -c 1 -W <sec> <host>` | `icmpLatency` (`ServerListScreen.kt:132-142`), разбор `Regex("time=([0-9.]+)\\s*ms")` |
| `tunnel` | TCP/HEAD через активный туннель | `NetPing.tcpLatency(viaTunnel = tunnelUp)` |

Алиасы `ping-type` подписки (122-129): `"tcp"|"direct" → "tcp"`, `"icmp" → "icmp"`, `"tunnel" → "tunnel"`,
`"proxy-get"|"get" → "proxy-get"`, `"proxy"|"proxy-head"|"head" → "proxy-head"`, иное → `null` (настройка пользователя).

Режим `ping_viaproxy_mode` (`PingScreen.kt:51-52`): `"double"` — два замера, берётся минимум (`bestOf`, 145-152);
`"keepalive"` — один замер. `attempts = if (viaProxy == "double") 2 else 1` (`ServerListScreen.kt:723`).

### 7.3 Таймауты и бюджеты

| Место | Значение | Файл:строка |
|---|---|---|
| `PING_BUDGET_MS` | `2_800L` — **объявлена, но не используется** | `ServerListScreen.kt:111` |
| `PING_RETRY_MS` | `1_500L` (TCP-добор пропущенных групп) | `ServerListScreen.kt:113` |
| `PING_SERIAL_BUDGET_MS` | `9_000L` (весь последовательный проход) | `ServerListScreen.kt:114` |
| `PING_MEASURE_GUARD_MS` | `6_000L` (страховка вокруг `FastPing.measure`) | `ServerListScreen.kt:114`* (стр. 114 в файле — `PING_MEASURE_GUARD_MS`) |
| Таймаут пинга пользователя | `coerceIn(5, 15)` секунд, default `"5"` | `ServerListScreen.kt:719`, `DataStoreManager.kt:113` |
| `FastPing.measure` | `3_500L` (два прохода: sanitized → полный) | `FastPing.kt:46` |
| `FastPing` пул | 3 потока | `FastPing.kt:25` |
| `GroupPinger.measure` | `timeoutMs = 2500`, `attempts = 1` | `GroupPinger.kt:32-36` |
| `GroupPinger` порты | `BASE_PORT = 10809`, `SLOTS = 4`, `portFor(slot) = BASE_PORT + slot % 4` | `GroupPinger.kt:20-24` |
| `NetPing.DEFAULT_TIMEOUT_MS` | `1500` | `NetUtils.kt:15` |
| Пинг из уведомления | `PING_TIMEOUT_MS = 1500`, окно `PING_RESULT_RESET_MS = 10_000L` | `ProxyService.kt:1185-1186` |
| `XrayEngine.awaitSocks` | 5000 мс, попытка 300 мс, пауза 100 мс | `XrayEngine.kt:15, 223, 240` |

Тестовый URL по умолчанию: `"https://www.gstatic.com/generate_204"` (`DataStoreManager.kt:114`, `FastPing.kt:20`).

### 7.4 `FastPing` (`core/FastPing.kt`)

- Использует `Libv2ray.measureOutboundDelay(config, url)` — «поднимает конфиг один раз и меряет задержку до URL через его outbound,
  без SOCKS/tun» (14-16).
- `sanitized(config)` (32-39) вырезает `routing` и `dns`, потому что правила `geoip:`/`geosite:` «требуют .dat рядом с ядром и валят загрузку конфига».
- `measure` (46-51): сначала sanitized-конфиг, при `null` и отличии — полный конфиг.
- `await` (53-59): нативный вызов в пуле потоков + `withTimeoutOrNull(timeoutMs)` — «нативный вызов может зависнуть и не прерывается отменой корутины».
- `initCoreEnv(GeoAssets.ensure(ctx), "")` выполняется один раз (`AtomicBoolean`, 63-69).

### 7.5 `GroupPinger` (`core/GroupPinger.kt`)

Поднимает **отдельный** экземпляр `XrayEngine(socksPort)` с `XrayCore.withSocksPort(config, socksPort)` и меряет
`NetPing.tcpLatency(viaTunnel = true, socksPort, ua, testUrl)`; 4 слота портов 10809..10812 позволяют параллельные замеры.
«Double» здесь — тоже минимум из `attempts`. В текущем UI-пути (`ServerListScreen`) используется `FastPing`, а `GroupPinger` остаётся
альтернативным замером «как в жизни» (комментарий 9-16).

### 7.6 `NetPing.tcpLatency` (`util/NetUtils.kt:30-84`)

Порядок: если `viaTunnel && testUrl != null` → HEAD на `testUrl` через SOCKS (UA = настройка или `"xray"`);
иначе если `viaTunnel && userAgent != null` → HEAD на `scheme://host:port/` через SOCKS (схема `https` для портов `443|8443`, 147);
иначе — TCP `Socket(proxy).connect(InetSocketAddress(host, port), timeoutMs)`. Каждый HEAD при неудаче откатывается на TCP.
HEAD: `connectTimeout = readTimeout = timeoutMs`, `instanceFollowRedirects = false`.

### 7.7 Пинг из уведомления (`ProxyService.kt:180-263`)

1. `pingJob?.cancel()`, `pingResultUntil = now + 10_000`.
2. Конфиг берётся как у активной группы (`provider.rawConfigs[group]`) либо собирается `XrayCore.buildConfig(server)`;
   fallback-хост/порт — первый узел группы или сам узел.
3. `FastPing.measure(config)`; при `null` — `NetPing.tcpLatency(host, port, 1500)`.
4. Текст: `notif_ping_result` = `"Пинг: %1\$s"` → `"Пинг: N мс"`, иначе `notif_ping_failed` = `"Пинг: нет ответа"`.
5. Через 10 с окно пинга закрывается и, если состояние `CONNECTED`, восстанавливается обычный текст уведомления.

### 7.8 Цветовой порог в UI

`ServerListScreen.kt:119`: `ConnectedColor = Color(0xFF2E7D32)`. Значения `pings` хранятся как `Long?`,
`null`/`0` означает «н/д» (комментарий 819-823).

---

## 8. Обновления приложения — `update/UpdateManager.kt`

| Параметр | Значение | Строка |
|---|---|---|
| `OWNER` / `REPO` | `"Konstantine863"` / `"x-bar"` | 44-45 |
| `APP_VERSION` / `APP_VERSION_CODE` | `BuildConfig.VERSION_NAME` / `VERSION_CODE` | 48-49 |
| `CHECK_INTERVAL_MS` | `6 * 60 * 60 * 1000L` (6 ч) | 50 |
| `PREFS` | `"update_prefs"` (SharedPreferences) | 51 |
| ключи prefs | `last_check`, `auto_check`, `prefetch` | 52-54 |
| `CHANNEL_ID` | `"updates_channel"` | 55 |
| `NOTIFICATION_ID` | `4101` | 56 |
| Каталог | `cacheDir/updates` | 57 |
| Имя файла | `"x-bar-latest.apk"` (временный `".part"`) | 58, 301 |
| `EXTRA_INSTALL_PATH` | `"extra_install_path"` | 60 |

- `Phase` = `IDLE, CHECKING, DOWNLOADING, READY, UP_TO_DATE, ERROR` (63); `State` — `StateFlow` (79-80).
- `isAutoCheckEnabled` default **`true`** (93); `isPrefetchEnabled` default **`true`** (100).
- `checkOnStart` (107-126): сначала `cleanup` (оставляет только `x-bar-latest.apk`, если он существует), затем проверка
  `auto_check` и интервала 6 ч по `last_check`; при прохождении `last_check = now` и `check()`.
- `fetchLatest` (260-264): `GET https://api.github.com/repos/Konstantine863/x-bar/releases/latest`,
  заголовки `Accept: application/vnd.github+json`, `User-Agent: X-BAR/<version>`; таймауты **15000/20000 мс** (404-410).
- `parseRelease` (270-288): `tag_name` (без префикса `v`), первый asset с именем `*.apk` (регистронезависимо) →
  `browser_download_url`; иначе `null`.
- Сравнение версий: `versionCodeOf(tag) = major*10_000 + minor*100 + patch` (378-384);
  `isNewer(tag)` = `compareVersionNames(tag, APP_VERSION) > 0` (387-400), сравнение по числовым частям.
- Скачивание (294-336): `connectTimeout = 20_000`, `readTimeout = 60_000`, `User-Agent: X-BAR/<version>`,
  буфер **64 КБ**, прогресс `read/total`, затем `.part → rename`; при ошибке `.part` удаляется.
- Установка (207-235): если `SDK >= O` и нет `canRequestPackageInstalls()` — открывается
  `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` с `package:<packageName>`; иначе `FileProvider.getUriForFile(..., ".fileprovider", file)` +
  `ACTION_VIEW` с MIME `"application/vnd.android.package-archive"` и `FLAG_GRANT_READ_URI_PERMISSION`.
- Очистка (238-252): удаляются только `*.apk`/`*.part`, файл `keep` не трогается.
- Уведомление (337-376): канал `updates_channel` (`IMPORTANCE_HIGH`), иконка `ic_launcher_foreground`,
  заголовок `"Доступно обновление"`, текст `"Версия %1\$s готова к установке"`, действия `"Позже"` (requestCode 2) и
  `"Установить"` (requestCode 1, с `EXTRA_INSTALL_PATH`).

---

## 9. Хранилище настроек

### 9.1 DataStore

Файл Preferences DataStore: имя **`"xray_settings"`** (`DataStoreManager.kt:21`).
JSON-сериализация списков — `Json { ignoreUnknownKeys = true; encodeDefaults = true }` (118-121).

Ключи и значения по умолчанию (`DataStoreManager.kt:28-116, геттеры — по всему файлу):

| Ключ | Тип | Default | Строка |
|---|---|---|---|
| `saved_servers` | String (JSON `List<Server>`) | пусто → `emptyList()` | 28, 652-666 |
| `providers` | String (JSON `List<Provider>`) | пусто → `emptyList()` | 29, 708-719 |
| `dark_mode` | Bool | `false` | 30, 130 |
| `auto_start` | Bool | `false` | 31, 143 |
| `watchdog_enabled` | Bool | `false` | 32, 154 |
| `notif_speed` | Bool | `false` | 35, 184 |
| `notif_traffic` | Bool | `false` | 36, 185 |
| `notif_connection` | Bool | `false` | 37, 186 |
| `notif_duration` | Bool | `false` | 38, 187 |
| `notif_ip` | Bool | `false` | 39, 188 |
| `vpn_mode` | Bool | `true` | 40, 203 |
| `theme` | String | `DEFAULT_THEME = "Фиолетовый"` | 41, 104, 224 |
| `verbose_logging` | Bool | `true` | 42, 219 |
| `background_mode` | String | `"default"` | 43, 105, 236 |
| `background_uri` | String | `""` | 44, 106, 248 |
| `background_dim` | String(Float) | `0.45f`, `coerceIn(0f, 0.8f)` | 45, 107, 254-262 |
| `font_scale` | String(Float) | `1f`, `coerceIn(0.85f, 1.35f)` | 46, 267-275 |
| `text_color` | String(Int ARGB) | `-1` («как в теме») | 47, 280, 298 |
| `menu_text_color` | String(Int ARGB) | `-1` | 48, 285-294 |
| `background_blur` | Bool | `false` | 49, 108, 311 |
| `ping_mode` | String | `"group"` | 50, 109, 322 |
| `ping_method` | String | `"proxy-head"` | 51, 111, 329 |
| `ping_viaproxy_mode` | String | `"double"` | 52, 112, 333 |
| `ping_timeout` | String | `"5"` | 53, 113, 337 |
| `ping_url` | String | `"https://www.gstatic.com/generate_204"` | 54, 114, 341 |
| `ping_result` | String | `"time"` | 55, 115, 345 |
| `sort_type` | String | `"without"` | 56, 110, 354 |
| `auto_update_minutes` | Int | `0` («брать из подписки») | 57, 370 |
| `collapse` | Bool | `true` | 58, 437 |
| `ping_on_open` | Bool | `false` | 59, 449 |
| `ping_on_startup` | Bool | `false` | 60, 460 |
| `ping_on_connect` | Bool | `false` | 61, 468 |
| `ping_on_subscription_update` | Bool | `false` | 62, 476 |
| `mux_enable` | Bool | `true` | 63, 485 |
| `hide_connect_button` | Bool | `false` | 64, 513 |
| `picked_target` | String | `""` | 65, 532 |
| `last_server_id` | String | `null` | 66, 603-607 |
| `hwid` | String | `null` (генерируется) | 67, 641-644 |
| `tunnel_socks_port` | String | `"10808"` | 70, 492 |
| `tunnel_http_inbound` | Bool | `false` | 71, 495 |
| `tunnel_http_port` | String | `"10809"` | 72, 498 |
| `tunnel_socks_auth` | Bool | `false` | 73, 501 |
| `tunnel_socks_user` | String | `""` | 74, 504 |
| `tunnel_socks_pass` | String | `""` | 75, 507 |
| `tunnel_mux` | Bool | `true` | 76, 510 |
| `tunnel_mux_tcp` | String | `"8"` | 77, 535 |
| `tunnel_mux_xudp` | String | `"8"` | 78, 538 |
| `tunnel_mux_quic` | String | `"skip"` | 79, 541 |
| `tunnel_fragment` | Bool | `false` | 80, 544 |
| `tunnel_sniffing` | Bool | `true` | 81, 547 |
| `tunnel_dns_local` | Bool | `false` | 82, 550 |
| `tunnel_dns_port` | String | `"10853"` | 83, 553 |
| `tunnel_dns_json` | Bool | `true` | 84, 556 |
| `tunnel_dns_ip` | String | `"8.8.8.8"` | 85, 559 |
| `tunnel_dns_doh` | String | `"https://dns.google/dns-query"` | 86, 562 |
| `tunnel_lan` | Bool | `false` | 87, 565 |
| `tunnel_per_app_mode` | String | `"off"` | 88, 568 |
| `tunnel_per_app_list` | StringSet | `emptySet()` | 89, 571 |
| `tunnel_routing_ua` | String | `"chrome-android"` | 90, 579 |
| `show_subscription_rules` | Bool | `false` | 91, 373 |
| `dev_mode` | Bool | `false` | 94, 388 |
| `dev_menu_enabled` | Bool | `true` | 95, 393 |
| `dev_show_all_features` | Bool | `false` | 96, 398 |
| `dev_show_raw_params` | Bool | `false` | 97, 403 |
| `dev_show_disabled_providers` | Bool | `false` | 98, 408 |
| `dev_force_node_list` | Bool | `false` | 99, 414 |
| `dev_force_provider_list` | Bool | `false` | 100, 419 |
| `dev_force_rule_list` | Bool | `false` | 101, 424 |
| `dev_force_banner` | Bool | `false` | 102, 428 |
| `dev_force_update_button` | Bool | `false` | 103, 433 |

Примечание: `notif_*` в коде по умолчанию **`false`** (комментарий 159 говорит «По умолчанию — все» — расхождение комментария и кода).

### 9.2 `loadSettings()` (`ProxyService.kt:554-579`)

Читает 21 настройку и нормализует: `socksPort`, `httpPort`, `dnsPort` — `toIntOrNull()?.coerceIn(1, 65535)` с дефолтами
`10808/10809/10853`; `muxTcp/muxXudp` — `toIntOrNull() ?: 8`; `muxQuic` — `normalizeMuxQuic`
(`"accept" → "allow"`, неизвестное → `"skip"`; множество `{"reject","allow","skip"}`, 1207, 1220-1223).

### 9.3 Прочие хранилища и файлы

| Носитель | Ключ/путь | Назначение |
|---|---|---|
| SharedPreferences `"hwid_prefs"` | `hwid_salt` | соль HWID (`DataStoreManager.kt:630-634`) |
| SharedPreferences `"update_prefs"` | `last_check`, `auto_check`, `prefetch` | обновления (`UpdateManager.kt:51-54`) |
| Файл `filesDir/hev.yaml` | — | конфиг tun2socks (`HevTunnel.kt:27`) |
| Файл `filesDir/logs/app.log` + `app.log.1` | — | журнал, ротация (`AppLog.kt:41-43, 100-105`) |
| Каталог `filesDir/xray-assets/` | `geoip.dat`, `geosite.dat` | geo-ассеты (`GeoAssets.kt:13-14`) |
| Каталог `filesDir/assistant/` | `<modelId>.gguf`, `selected.txt`, `model.gguf` (legacy) | локальная LLM (`OfflineAgent.kt:76-101`) |
| Каталог `cacheDir/updates/` | `x-bar-latest.apk`, `*.part` | обновления (`UpdateManager.kt:57-58`) |

### 9.4 Сброс настроек `factoryReset(keepSubscriptions)` (`DataStoreManager.kt:517-530`)

При `keepSubscriptions = true` сохраняются ключи `PRESERVED_ON_SETTINGS_RESET = {"providers","saved_servers","picked_target","last_server_id"}`;
иначе сохраняется **только `hwid`**. Остальное — `it.clear()` + обратная запись сохранённых.

---

## 10. Журналы — `util/AppLog.kt`

- Файл: `filesDir/logs/app.log`, ротация при `MAX_BYTES = 2L * 1024 * 1024` (2 МБ) → переименование в `app.log.1` (предыдущий `.1` удаляется).
- Формат строки: `"yyyy-MM-dd HH:mm:ss.SSS LEVEL/tag: message"` (`SimpleDateFormat(..., Locale.US)`, 21, 89).
- Уровни: `d/i/w/e`; в logcat пишутся всегда, в файл — по фильтру подробности:
  «при `verbose = false` уровни D/I не пишутся в файл (logcat пишется всегда), W/E пишутся в файл всегда» (29-34);
  `verbose` по умолчанию `true` и переключается `setVerbose()` (настройка `verbose_logging`).
- `maskUrl(raw)` (58-64): в лог попадают только `scheme://host:port/…`; токен подписки и uuid не логируются.
- `installCrashHandler()` (107-...): перехват `Thread.setDefaultUncaughtExceptionHandler` с записью `"НЕОБРАБОТАННОЕ ИСКЛЮЧЕНИЕ в потоке ..."`.
- `AppLog.init` пишет стартовые строки: `"=== AppLog инициализирован, каталог логов: ..."`, `"Приложение ..., SDK ..., устройство ..."` (48-49).

---

## 11. Резервное копирование — `util/BackupManager.kt`

- Формат: JSON `Backup { version = 1, exportedAt, providers, servers, settings: Map<String,String> }` (15-22), `prettyPrint = true`, `encodeDefaults = true` (30-33).
- Экспорт (35-52): `loadProviders()` + `loadServers()` + `exportSettings()`.
- `exportSettings()` (`DataStoreManager.kt:820-868`) — 43 ключа (`DARK_MODE_KEY.name` … `AUTO_UPDATE_MINUTES_KEY.name`):
  `dark_mode`, `theme`, `auto_start`, `watchdog_enabled`, `ping_mode`, `ping_method`, `ping_viaproxy_mode`, `ping_timeout`, `ping_url`,
  `ping_result`, `mux_enable`, `tunnel_socks_port`, `tunnel_http_inbound`, `tunnel_http_port`, `tunnel_socks_auth`, `tunnel_socks_user`,
  `tunnel_socks_pass`, `tunnel_mux`, `tunnel_mux_tcp`, `tunnel_mux_xudp`, `tunnel_mux_quic`, `tunnel_fragment`, `tunnel_sniffing`,
  `tunnel_dns_local`, `tunnel_dns_port`, `tunnel_dns_json`, `tunnel_dns_ip`, `tunnel_dns_doh`, `tunnel_lan`, `tunnel_per_app_mode`,
  `tunnel_routing_ua`, `background_mode`, `background_uri`, `background_dim`, `background_blur`, `font_scale`, `text_color`,
  `menu_text_color`, `ping_on_open`, `ping_on_startup`, `ping_on_connect`, `ping_on_subscription_update`, `auto_update_minutes`.
  **Не** экспортируются: `tunnel_per_app_list` (StringSet), `hwid`, `last_server_id`, `picked_target`, `dev_*`, `notif_*`, `vpn_mode`.
- Импорт (58-75): битый JSON → `IllegalArgumentException("Не удалось прочитать файл резервной копии: ...")`;
  `require(backup.version == VERSION)` → `"Неподдерживаемая версия резервной копии: N (ожидается 1)"`.
- `restoreBackup` (`DataStoreManager.kt:874-893`): провайдеры и узлы записываются целиком, затем каждая настройка применяется
  отдельно через `applySetting(key, raw)`; неизвестный ключ или неразобранное значение → `false`, остальные применяются.

---

## 12. Уведомления

### 12.1 Прокси-уведомление (`ProxyService.kt:987-1079`)

- `CHANNEL_ID = "proxy_service"`, `NOTIFICATION_ID = 1`, `IMPORTANCE_LOW`, `setShowBadge(false)`.
- Заголовок по состоянию: `CONNECTED → notif_title_connected ("Подключено")`, `DISCONNECTED → notif_title_disconnected ("Отключено")`,
  иначе `notif_title_connecting ("Подключение…")`.
- `setSmallIcon(R.drawable.ic_tile_logo)`, `setOngoing(true)`, `setOnlyAlertOnce(true)`, `setShowWhen(false)`;
  contentIntent — `MainActivity` с `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP`, requestCode 0.
- Развёрнутый вид: `BigTextStyle`, строки через `\n`.
- Действия: `CONNECTED` → `"Отключить"` (requestCode 1, `ACTION_STOP`), `"Переподключить"` (2, `ACTION_RECONNECT`),
  `"Пинг"` (3, `ACTION_PING`); `DISCONNECTED` → `"Подключить"` (4, `ACTION_START`); иначе → `"Отключить"` (1).
  Все — `PendingIntent.getService(..., FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE)`; «requestCode у каждого действия свой,
  иначе PendingIntent'ы перезаписывают друг друга» (1018).
- Строки текста (`notificationText()`, 1051-1065), каждая включается флагом `notif_*`:
  `"Подключение: ${connectionLabel()}"`, `notif_ip_value` = `"IP: %1\$s"`, `"Скорость: ..."`,
  `"Передано: ..."`, `"Время: ..."`.
- Свёрнутый вид (1068-1079): `"$group · ↑<up>/с ↓<down>/с"` при `notif_speed`, иначе `"Подключение: $group"`,
  либо `"Подключение: $group · <трафик>"`.
- `connectionLabel()` (1152-1156): из `serverId` берётся часть после `'|'`; иначе `id.removePrefix("group:").take(12)`;
  при отсутствии id — `"нет узла"` (`notification_none`).
- `updateNotification(text)` (1041-1048) обновляет только при изменении текста («экономия батареи»).

### 12.2 Обновления

См. §8: `updates_channel`, `NOTIFICATION_ID 4101`, `"Доступно обновление"`, `"Версия %1\$s готова к установке"`,
кнопки `"Установить"`/`"Позже"`, `setAutoCancel(true)`, `PRIORITY_HIGH`.

---

## 13. Автозапуск и плитка быстрых настроек

### 13.1 `receiver/BootReceiver.kt` (17-64)

1. Реагирует только на `Intent.ACTION_BOOT_COMPLETED`, иначе выход (19-22).
2. `goAsync()` + `CoroutineScope(SupervisorJob() + Dispatchers.IO)`; `pending.finish()` в `finally`.
3. `loadAutoStart()` — при `false` выход (28-33).
4. `loadLastServerId()` — при `null` лог `"нет последнего сервера, автозапуск невозможен"` и выход (34-39).
5. `VpnService.prepare(context)`: `null` — разрешение уже есть; иначе лог `"нет VPN-разрешения, автозапуск пропущен"` и выход (41-50).
6. `startForegroundService` с `ACTION_START` + `server_id` (52-56).
Комментарий 40: «Согласие на VPN выдаётся один раз и сохраняется между перезагрузками».

### 13.2 `service/TunnelTileService.kt`

- `onStartListening` подписывается на `RuntimeStatus.state` и обновляет плитку (34-43); `onStopListening` отменяет подписку.
- `onClick` (51-65): на Android < 13 повторный тап в течение `DOUBLE_TAP_MS = 450L` открывает приложение; иначе `toggleTunnel()`.
- `toggleTunnel()` (74-117): если состояние `CONNECTED|CONNECTING` — `ACTION_STOP`; иначе:
  `VpnService.prepare` != `null` → открыть приложение («Разрешение VPN спрашивается только из Activity»);
  нет `lastServerId` → только обновление плитки; иначе Intent `ACTION_START` с разбором `group:provider|group` на
  `EXTRA_PROVIDER_ID`/`EXTRA_GROUP` и `ContextCompat.startForegroundService`.
- `updateTile()` (125-144): `CONNECTED → STATE_ACTIVE`, `CONNECTING → STATE_UNAVAILABLE`, иначе `STATE_INACTIVE`;
  `label = app_name`, `subtitle = tile_connected/tile_connecting/tile_disconnected` («Подключено»/«Подключение…»/«Отключено»),
  иконка `ic_tile_logo`.

---

## 14. Локальный ИИ-помощник

### 14.1 `core/RulesAssistant.kt` — анализ без модели

- Константы: `LOG_TAIL_BYTES = 200 * 1024` (200 КБ), `MAX_FINDINGS = 8`, `TRAFFIC_IDLE_MS = 30_000L`, `SAMPLE_LIMIT = 200` (30-33).
- Вход: последние 200 КБ `app.log` (`RandomAccessFile` + `seek`, первая обрезанная строка отбрасывается), строки с `"Повторное нажатие"` исключаются (59-61).
- Правила (69-127): `ERROR` — «Сеть или узел блокируют TLS» (`TLS handshake timeout|i/o timeout|connection reset`),
  «Не хватает geo-ассетов» (`geoip.dat|geosite|initCoreEnv` + error/ошибк/failed/not found/не найден/отсутств),
  «Невалидный конфиг из подписки» (`config error`), «Локальный SOCKS не поднялся» (`Failed to connect|socks.*(занят|error|ошибк|failed|refused)`),
  «Проблемы DNS или маршрута» (`no route to host|unable to resolve|getaddrinfo|DNS.*(ошибк|недоступ|error|failed)`);
  `WARNING` — «Нестабильный канал» (`[WATCHDOG] трафика нет|[WATCHDOG] попытки исчерпаны`).
- Дополнительно: лимит устройств (`x-hwid-max-devices-reached`, regex `HWID_PATTERN`, 40-46, 141-160) — если у провайдера включён
  `x-hwid-max-devices-reached` **или** есть совпадения в логе; простой трафика > 30 с при `CONNECTED` (162-171);
  состояние `ERROR` в `RuntimeStatus` (173-183). Если находок нет — одна `Ok` («Проблем не найдено»).
- Сортировка: `sortedByDescending { severity.ordinal }`, `distinctBy { title }`, `take(8)` (194-197).

### 14.2 `core/OfflineAgent.kt` — модели GGUF

Три модели (40-72): `qwen2.5-0.5b` (470 МБ, 2 ГБ RAM), `qwen2.5-1.5b` (1120 МБ, 4 ГБ, `recommended = true`), `qwen2.5-3b` (2000 МБ, 6 ГБ).
Все — с HuggingFace `Qwen/…-Instruct-GGUF/resolve/main/…q4_k_m.gguf?download=true`. `MIN_MODEL_BYTES = 50L * 1024 * 1024`,
`BUFFER_BYTES = 64 * 1024`, `TIMEOUT_MS = 30_000` (35-37). Выбор модели — `selected.txt`, по умолчанию рекомендованная (82-85).
Скачивание — в `.part` с проверкой `downloaded == total`, отмена через `Job.invokeOnCompletion { conn.disconnect() }` (141-144).

### 14.3 `core/LlamaRunner.kt` — запуск бинаря

- Бинарь — `nativeLibraryDir/libllama_completion.so` (21, 48-49); комментарий 15-16: «только оттуда Android разрешает exec.
  Требуется `android:extractNativeLibs="true"` — иначе файлов на диске нет» (в gradle это обеспечено `useLegacyPackaging = true`).
- Команда (77-87): `<binary> -m <model> -p <prompt> -n <maxTokens> -t <threads> -c 4096 -no-cnv --no-warmup --no-display-prompt`,
  defaults `maxTokens = 192`, `threads = 4`; `ProcessBuilder` с `LD_LIBRARY_PATH = nativeLibraryDir`, рабочий каталог `filesDir`.
- Prompt — ChatML Qwen: `<|im_start|>system … <|im_end|>`, `<|im_start|>user … <|im_end|>`, `<|im_start|>assistant` (145-149).
  Диагностика ограничена `MAX_DIAGNOSTICS_CHARS = 1200` (26, 134-143) при контексте `-c 4096`.
- Системный промпт (27-31): «Ты — локальный ИИ-помощник приложения BAR-COM (VPN-клиент для Android)…».
- `clean()` (152-174) удаляет служебные строки llama.cpp (`SERVICE_LINE`, `NOISE_LINE`), эхо промпта и маркеры.

---

## 15. Сводка таймаутов и порогов

| Что | Значение |
|---|---|
| Загрузка подписки (connect/read) | 20 000 мс |
| Дефолтный таймаут пинга | 5 с (допустимо 5–15) |
| `FastPing.measure` | 3 500 мс |
| `GroupPinger.measure` | 2 500 мс |
| `NetPing.tcpLatency` default | 1 500 мс |
| Пинг из уведомления | 1 500 мс, результат висит 10 000 мс |
| Последовательный бюджет пинга списка | 9 000 мс; страховка на группу 6 000 мс; TCP-добор 1 500 мс |
| Ожидание SOCKS-порта ядра | 5 000 мс; попытка 300 мс; пауза 100 мс |
| Остановка ядра | `thread.join(2000)` |
| Аварийная очистка в `onDestroy` | 3 000 мс |
| Watchdog: простой / попытки | 30 с / 3 |
| Тик статистики | 1 000 мс (лог трафика — каждый 10-й тик) |
| Обновление внешнего IP | 300 000 мс (5 мин) |
| Первый запрос IP после `CONNECTED` | 4 000 мс, повтор 8 000 мс |
| `check-url-via-proxy` | 10 000 / 10 000 мс |
| Запрос внешнего IP | 6 000 / 6 000 мс |
| GitHub API | 15 000 / 20 000 мс |
| Скачивание APK | 20 000 / 60 000 мс, буфер 64 КБ |
| Скачивание модели | 30 000 мс, буфер 64 КБ |
| Проверка обновлений | не чаще 1 раза в 6 ч |
| Ротация лога | 2 МБ |
| MTU TUN и tun2socks | 8500 |
| TUN-адрес / DNS | 10.1.10.1/30, 1.1.1.1 |
| SOCKS по умолчанию | 127.0.0.1:10808 |
| HTTP-inbound | 127.0.0.1:10809 (по умолчанию выключен) |
| DNS-порт по умолчанию | 10853 (листенер не поднимается) |
| Порты `GroupPinger` | 10809..10812 (4 слота) |

---

## 16. Матрица параметров подписки (`model/Managed.kt`)

Ключи (15-63) и их реальное применение в коде:

| Ключ | Применение |
|---|---|
| `profile-title` | заголовок/тело → `Provider.title` |
| `profile-update-interval` | `updateIntervalMinutes = N * 60` |
| `profile-web-page-url`, `support-url` | `Provider.webPageUrl/supportUrl` |
| `subscription-userinfo` | `upload/download/total/expire` |
| `announce` | показывается как объявление (UI) |
| `hide-settings` | известен, в логике ядра не применяется |
| `subscription-pin` | `Provider.pinned` |
| `subscriptions-collapse`, `subscriptions-sort-type` | UI-настройки списка |
| `subscription-autoconnect` (+ `-type`) | автоподключение на главном экране (`ServerListScreen.kt:864-872`) |
| `subscription-ping-onopen-enabled` | пинг при открытии (`ServerListScreen.kt:844-851`) |
| `subscription-auto-update-enable` | флаг функции `auto_update` |
| `proxy-enable` | провайдер отключается целиком (`ServerListScreen.kt:315, 1308-1309, 1480-1481`) |
| `app-auto-start` | **объявлен и показан в настройках, но нигде не применяется** (grep по `APP_AUTO_START` — только `Managed.kt`) |
| `ping-type` | выбор метода пинга (см. §7.2) |
| `ping-result` | формат отображения пинга (иконка/время) в UI |
| `mux-enable`, `mux-tcp-connections`, `mux-xudp`, `mux-quic` | блок `mux` в конфиге (§4.4) |
| `custom-tunnel-config` | полный кастомный конфиг (§4.8) |
| `socks-auth-mode/user/password` | авторизация локального SOCKS (§4.5) |
| `tun-enable` | не применяется, только лог `"на Android всегда поднимается VPN-туннель"` (588-590) |
| `check-url-via-proxy` | GET через SOCKS после подключения (§3.10) |
| `include-all-networks-enable` | `false` не реализуемо (628-634) |
| `exclude-local-networks-enable` | добавляет `LOCAL_CIDRS` (636-642) |
| `exclude-routes` | `excludeRoute` (API 33+) |
| `per-app-proxy-mode`, `per-app-proxy-list`, `per-app-proxy-list-invert` | per-app правила (§3.6) |
| `hide-url`, `routing`, `subscription-refill-date`, `content-disposition`, `providerid` | известны, в логике ядра не применяются |
| `x-hwid-active`, `x-hwid-not-supported`, `x-hwid-max-devices-reached` | `x-hwid-max-devices-reached` используется `RulesAssistant` (§14.1) |

Нереализуемые на Android параметры — список в `ProxyService.kt:1234-1250`:
`UNSUPPORTED_PARAMS = {"tun-mode","tun-type","xray-tun-enable","change-user-agent","block-bind-to-tunnel-enable","hide-vpn-icon","manual-block-user-agent"}`,
`UNSUPPORTED_PREFIXES = ["fragmentation-","noises-","http-auth-","autoswitch-","server-address-resolve-"]`.
При старте сессии по каждому — лог `"[PARAM] не поддерживается на Android: <key>"` (582-591).

---

## 17. Android-специфика и заметки для десктопного порта

Факты, которые нельзя перенести один-в-один, и их смысл:

1. **VPN-модель вместо прокси-режима.** Всё приложение строится на `VpnService` + TUN + tun2socks; ядро xray слушает только
   локальный SOCKS `127.0.0.1:10808`, HTTP-inbound выключен по умолчанию. Маршрутизация трафика — системная (§3.4, §3.6).
2. **Особенности жизненного цикла.** `generation`-счётчик отменяет устаревшие сессии (проверки до/после `establish`, ядра, tun2socks);
   `onDestroy` синхронно доводит очистку с таймаутом 3 с; `START_STICKY` для старта/переподключения и `START_NOT_STICKY` для стопа.
3. **Foreground-сервис specialUse** обязателен на Android 14+; уведомление — единственный канал управления без открытия UI.
4. **per-app, LAN, excludeRoute** — API `VpnService.Builder`, аналогов в десктопном туннеле нет; `excludeRoute` только API 33+.
5. **Уведомления как UI.** Строки (`notif_*`), действия (4 requestCode), окно пинга 10 с, обновление каждую секунду.
6. **Watchdog 30 с / 3 попытки** — переподключение к последнему серверу из DataStore; сбрасывается при трафике и ручном старте.
7. **Пинг** — пять методов; основной путь `FastPing.measureOutboundDelay` (нативный вызов ядра, 3.5 с, пул 3 потока),
   `proxy-head`/`proxy-get` фактически идут одним путём; `icmp` — системная утилита `ping`; `tunnel` — TCP/HEAD через активный SOCKS.
8. **Подписка** — UA `"Happ/Android/<HWID>"` критичен (иначе панель отдаёт заглушки `0.0.0.0`/`127.0.0.1`/порт 1);
   поддержаны заголовки Remnawave/INCY, JSON-конфиги панели, Base64-список, резервные адреса `fallback-url_2..9`.
9. **HWID** = `SHA-256(ANDROID_ID|FINGERPRINT|package|salt)`, 32 hex uppercase; соль — в SharedPreferences, теряется при сбросе данных.
10. **Настройки** — 60+ ключей DataStore в одном хранилище `"xray_settings"`; значения по умолчанию — в §9.1;
    приоритет «подписка > настройки > дефолт» реализован отдельно для `sniffing`, `dns-json`, `mux`, `socks-auth`, `per-app`.
11. **Файлы** `hev.yaml`, `app.log` (2 МБ, `.1`), `xray-assets/{geoip,geosite}.dat`, `assistant/*.gguf`, `cacheDir/updates`.
12. **Локальный ИИ** — опционален: правила `RulesAssistant` работают без модели; модель запускается отдельным процессом
    `libllama_completion.so` (только Android `nativeLibraryDir` + `extractNativeLibs`).
13. **Известные расхождения/мёртвый код:** `proxy_channel` не используется; `PING_BUDGET_MS` не используется;
    `app-auto-start` не применяется; комментарий о `notif_*` «по умолчанию все» не соответствует `false` в коде.
