# X-BAR Android → Windows: экран списка серверов, подписки, QR, пинг, модели

Источник (read-only): C:\X-BAR\app\src\main\ . Папка C:\X-BAR\_backup не использовалась.

Файлы и фактический объём (строк):

| Файл | Строк |
|---|---|
| java/com/xrayclient/app/ui/screens/ServerListScreen.kt | 2279 |
| java/com/xrayclient/app/ui/screens/AddSubscriptionScreen.kt | 335 |
| java/com/xrayclient/app/ui/screens/QRScannerScreen.kt | 279 |
| java/com/xrayclient/app/ui/screens/PingScreen.kt | 228 |
| java/com/xrayclient/app/model/Server.kt | 64 |
| java/com/xrayclient/app/model/Provider.kt | 72 |
| java/com/xrayclient/app/model/Managed.kt | 212 |
| res/values/strings.xml | 570 |
| ui/components/StarfieldBackground.kt (общие элементы) | 345 |
| ui/screens/TunnelScreens.kt (общие элементы, фрагмент 648–790) | — |

Примечание: в задании указано 2191 строка для ServerListScreen.kt; фактически в файле 2279 строк (последняя строка 2279). Это не мешает: все ссылки ниже проверены по текущему файлу.

---

# 1. Навигация (контекст экранов)

Маршруты заданы в MainActivity.kt:

- "servers" → ServerListScreen(navController, mainTextColor) — MainActivity.kt:276–281
- "settings" → SettingsScreen — MainActivity.kt:282–309 (вход из иконки шестерёнки на списке, ServerListScreen.kt:930)
- "connection/{serverId}" (NavType.StringType, serverId обязательный) — MainActivity.kt:310–319
- "add-subscription?url={url}" (arg url, default "") → AddSubscriptionScreen(initialUrl) — MainActivity.kt:320–333
- "qr-scanner" → QRScannerScreen(navController) — MainActivity.kt:334–338
- "dev", "logs", "assistant" — MainActivity.kt:339–349

Переходы анимацией NavHost (MainActivity.kt:265–274): enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 22 }; exit = fadeOut(tween(130)); popEnter = fadeIn(tween(180)); popExit = fadeOut(tween(130)) + slideOutVertically(tween(200)) { it / 22 }. Для "settings" отдельные: enter slideInHorizontally(260) + fadeIn(220), exit fadeOut(140) + slideOutHorizontally(240){-it/5}, popEnter fadeIn(180)+slideInHorizontally(240){-it/5}, popExit slideOutHorizontally(260)+fadeOut(200) — MainActivity.kt:285–292.

Экран PingScreen НЕ имеет маршрута: он открывается внутри SettingsScreen как вложенный экран (SettingsScreen.kt:160: TunnelScreen.PING -> PingScreen(onBack = back)).

---

# 2. Экран списка серверов (ServerListScreen.kt)

## 2.1 Константы и пороги (ServerListScreen.kt:105–119)

| Константа | Значение | Строка |
|---|---|---|
| TAG | "ServerList" | 105 |
| startupPingDone (внешняя var, на процесс) | false | 108 |
| PING_BUDGET_MS | 2_800L | 111 |
| PING_RETRY_MS | 1_500L | 112 |
| PING_SERIAL_BUDGET_MS | 9_000L | 113 |
| PING_MEASURE_GUARD_MS | 6_000L | 114 |
| TAP_WINDOW_MS | 400L | 115 |
| LOCAL_PROVIDER_ID | "local" | 116 |
| MANUAL_GROUP_TITLE | "Узлы" | 117 |
| ConnectedColor | Color(0xFF2E7D32) | 119 |

Цвета пинга-иконки (ServerListScreen.kt:1980–1985):

- нет значения → MaterialTheme.colorScheme.error
- < 150 мс → ConnectedColor = Color(0xFF2E7D32)
- < 400 мс → Color(0xFFF9C622)
- иначе → Color(0xFFE06666)

## 2.2 Состояние экрана (ServerListScreen.kt:168–222)

servers, providers, lastServerId, isLoaded (168–171); collapsedProviders: Set<String>, pings: Map<String, Long?>, pingingProviders, refreshingProviders, pingJob, refreshJobs (173–179); showAddProvider / addProviderError / isAddingProvider (181–183); changeUrlTarget / changeUrlError / isChangingUrl (185–187); deleteProviderTarget, pendingConnect (189–190); настройки пинга userPingMethod/…ViaProxy/…Timeout/…Url/…Result (193–197); userSortType (по умолчанию "without"), userCollapse (по умолчанию true), userPingOnOpen/PingOnStartup/PingOnConnect/PingOnUpdate (199–205); pingAfterUpdate, pingOnConnectDone, hideConnectButton, pickedTargetKey, lastTapKey, lastTapAt, userAutoUpdateMinutes (206–214); dev-переопределения devShowAll…devForceUpdateButton (216–222).

Настройки читаются через DataStoreManager (loadPrefs, 224–246) при старте и на ON_RESUME (DisposableEffect 283–294).

## 2.3 Состав списка (провайдеры → группы)

providerCards (299–306): провайдеры из хранилища в порядке хранения + псевдопровайдер с id = "local" и заголовком stringResource(R.string.group_manual) = "Вручную", если есть узлы с пустым providerId. Псевдопровайдер в хранилище НЕ пишется.

nodesByProvider (307–309): servers.groupBy { it.providerId.ifBlank { "local" } }.

ВАЖНО для паритета: список показывает не отдельные узлы, а ГРУППЫ внутри карточки провайдера (nodes.groupBy { it.group }), ServerListScreen.kt:1552. Строка узла = строка группы; в группе может быть много узлов (балансировщик подписки).

## 2.4 Верхняя панель (ServerListScreen.kt:901–938)

Scaffold(containerColor = Color.Transparent) поверх XrayBackground.

TopAppBar:
- containerColor = Color.Transparent, titleContentColor / actionIconContentColor = screenTextColor (904–909).
- title — Row на всю ширину; если providerCards не пуст и !hideConnectButton — кнопка ConnectButton с weight(1f), height = 44.dp (915–926). Текстового заголовка экрана НЕТ.
- actions — одна IconButton с Icons.Default.Settings, contentDescription = "Настройки" (settings_title), переход на "settings" (930–935).

screenTextColor (889–892): mainTextColor из темы → иначе LocalDefaultTextColor → иначе MaterialTheme.colorScheme.onBackground; в MaterialTheme копируется onBackground = onSurface = screenTextColor, onSurfaceVariant = screenTextColor.copy(alpha = 0.78f) (893–899).

### ConnectButton (1186–1237)

Если isBusy (CONNECTED или CONNECTING, 347):
- Button, enabled = !isConnecting, fillMaxWidth, height = height (44.dp с места вызова), shape = RoundedCornerShape(16.dp), containerColor = colorScheme.error, contentColor = onError.
- при CONNECTING: CircularProgressIndicator size 20.dp, strokeWidth 2.dp + Spacer(12.dp).
- текст: "Подключиться" (connect_now) при CONNECTING, иначе "Отключиться" (disconnect_now).

Иначе GradientButton (1222–1235), enabled = canConnect && !isUpdating:
- текст: "Обновление подписки…" (updating_subscription), если isUpdating; "Подключиться" (connect_now), если canConnect; иначе "Выберите сервер" (connect_no_selection).

Клик по кнопке в busy-состоянии = disconnect() → startService(ProxyService.ACTION_STOP) (419–424).

## 2.5 FAB (ServerListScreen.kt:939–948)

GradientFab(icon = Icons.Default.Add, contentDescription = "Добавить провайдера" (add_provider)); клик: addProviderError = null; showAddProvider = true.
GradientFab (StarfieldBackground.kt:296–320): Box 56.dp, CircleShape, градиент primary→tertiary, shadow 8.dp (ambient/spot = primary), иконка tint onPrimary.

## 2.6 Загрузка и пустое состояние списка (950–976)

- !isLoaded → Box fillMaxSize по центру с CircularProgressIndicator (950–960).
- providerCards.isEmpty() → Box по центру с EmptyProviders (963–976):
  - Text "Нет провайдеров. Добавьте подписку." (no_providers), typography bodyLarge, color onSurfaceVariant, padding vertical 48.dp;
  - Spacer 16.dp;
  - GradientButton "Добавить провайдера" с иконкой Add, width = 260.dp (1239–1260).

## 2.7 Контейнер списка (980–991)

Column(fillMaxSize, padding(scaffold padding)) → LazyColumn(fillMaxWidth, weight(1f)):
- verticalArrangement = Arrangement.spacedBy(12.dp)
- contentPadding = PaddingValues(start 16.dp, end 16.dp, top 8.dp, bottom 88.dp)

Внутри — providerCards.forEach { item(key = "provider:<id>") { ProviderCard(...) } } (992–1105).

## 2.8 Карточка провайдера ProviderCard (1272–1622)

Видимость частей управляется флагами подписки: disabledBySub (PROXY_ENABLE + !paramBool, 1308–1309), hideSettings (HIDE_SETTINGS + !devShowAllFeatures, 1310–1311).

Фон карточки (1319–1347): Card + два background: scheme.surface, затем Brush.linearGradient([scheme.surface.copy(alpha = 0.88f), scheme.primary.copy(alpha = 0.10f)]); shape = MaterialTheme.shapes.medium; elevation 0.dp; containerColor Transparent.

### Шапка карточки

Row(clickable = onToggle; padding start 12.dp, top 6.dp, bottom 6.dp, end 4.dp) (1362–1368):
1. CompactIconButton со стрелкой ExpandLess/ExpandMore, contentDescription "Свернуть провайдера"/"Развернуть провайдера" (1369–1375).
2. Column(weight 1f):
   - заголовок: provider.title, если пусто → хост из URL (substringAfter "://", substringBefore '/'), иначе "Вручную"; typography titleSmall, maxLines 1, ellipsis (1326–1328, 1377–1382).
   - если НЕ local: строка fontSize = 9.sp, typography labelSmall, onSurfaceVariant: "<updatedText> · <updateText>" (1384–1391).
     updatedText = "обновлено %1$s" (provider_updated) c formatTime(updatedAt) → "HH:mm", либо "не обновлялась" (provider_never_updated) при updatedAt = 0 (1352–1356).
     updateText = provider_update_line (строка "%1$s") от formatInterval(interval) либо "вручную" (provider_update_manual) (1357–1361).
     interval = autoUpdateMinutes, если > 0, иначе provider.updateIntervalMinutes (1351).
     formatInterval (2267–2272): < 60 → "N мин"; иначе "H ч" или "H ч M мин".
   - если provider.description не пуст: ещё одна строка bodySmall, onSurfaceVariant, maxLines 1 (1393–1401).
3. Если НЕ local — ProviderHeaderActions (1403–1415), иначе кнопка удаления ручных узлов (1425–1451).

### Кнопки в шапке ProviderHeaderActions (1658–1701)

Все — CompactIconButton: Box 38.dp, clip(CircleShape), background primary.copy(alpha 0.12f), padding horizontal 1.dp, иконка 21.dp (1624–1656); при loading — CircularProgressIndicator 18.dp stroke 2.dp.

Порядок:
1. Speed → "Пинг серверов" (ping_servers), loading = isPinging.
2. Refresh → "Обновить подписку" (provider_menu_refresh) — только если provider.url не пуст и showRefresh = devForceUpdateButton || !featureTransmitted(UPDATE_BUTTON) || isFeatureEnabled(UPDATE_BUTTON) (1406–1408, 1676).
3. PushPin → "Закрепить сверху"/"Открепить" (provider_menu_pin/unpin); tint = primary при pinned, иначе onSurfaceVariant.
4. MoreVert → "Действия" (more_actions).

### Меню провайдера ProviderMenu (1703–1799, DropdownMenu)

1. "Изменить ссылку" (provider_menu_change_url), иконка Edit — скрыт при hide-url = 1 и !devShowAllFeatures (1715–1726).
2. "Обновить подписку" (provider_menu_refresh), Refresh, enabled = provider.url.isNotBlank().
3. "Закрепить сверху"/"Открепить" (provider_menu_pin/unpin), PushPin.
4. "Переместить вверх" (provider_menu_move_up), ArrowUpward, enabled = canMoveUp (realIndex > 0).
5. "Переместить вниз" (provider_menu_move_down), ArrowDownward, enabled = canMoveDown.
6. HorizontalDivider.
7. "Удалить провайдера" (provider_menu_delete) красным (colorScheme.error) с иконкой Delete.

### Трафик, контакты, объявление

ProviderTrafficBar (1455, 1801–1868) — Row(padding start 12.dp, end 8.dp, bottom 8.dp):
- кнопка Send → "Telegram" (open_telegram), если webPageUrl не пуст (открывает URL системно);
- кнопка SupportAgent → "Поддержка" (open_support), если supportUrl не пуст;
- Column(weight 1f): Box height 20.dp, clip RoundedCornerShape(10.dp), фон scheme.surfaceVariant.copy(alpha 0.5f); при total > 0 заливка fillMaxWidth(fraction) градиентом Brush.horizontalGradient([primary, tertiary]) и текст: "%1$s из %2$s" (traffic_used) + " · N%", цвет onPrimary; при total = 0 — "∞" (traffic_unlimited), цвет onSurfaceVariant. fraction = used/total, coerce 0f..1f; percent = (used*100/total), coerce 0..100 (1806–1807).
- если expireAt > 0 — строка "тариф до %1$s" (traffic_expires) с formatDate "dd.MM.yyyy".

Строка сброса трафика (1456–1465): если param subscription-refill-date > 0 → "Сброс трафика: %1$s" (traffic_refill), labelSmall, onSurfaceVariant, padding start 8.dp, top 2.dp.

Announce и статус (1469–1544), показываются только если карточка раскрыта, НЕ local, и есть announce (param announce), либо статус, либо disabledByProxyParam:
- Текст объявления декодируется из base64 при префиксе "base64:" (2218–2227), режется на строки функцией announceLines (2233–2252): разделители по "💎 Статус подписки" и по нумерованным пунктам "N. ", пустые отбрасываются; "💎" приклеивается к следующей строке.
- Цвет: если luminance фона > 0.5f → onBackground, иначе Color.White; на тёмном фоне добавляется Shadow(Color.Black.copy(alpha 0.55f), offset (0,1), blurRadius 3f) (1498–1513).
- Статус (1470–1475): X_HWID_LIMIT → "Достигнут лимит устройств" (sub_devices_limit); X_HWID_NOT_SUPPORTED → "HWID не передан — включите отправку HWID" (sub_hwid_missing); X_HWID_ACTIVE → "Подписка активна" (sub_active); цвет primary для sub_active, иначе error.
- Статус не дублируется, если announce содержит "статус" или "status" (1477–1479, 1522).
- disabledByProxyParam → строка "Запрещено подпиской" (provider_disabled_by_sub), labelSmall, error (1535–1543).
- Отступы блока: padding start/end 16.dp, top 6.dp, bottom 2.dp; Spacer 3.dp между строками.

### Список групп внутри карточки (1547–1620)

Показ: expanded && !(disabledBySub && !devShowDisabledProviders).

Фильтр node_list: если подписка ПЕРЕДАЛА feature node_list и выключила её, и !devForceNodeList → groupsRaw = emptyList() (1548–1552).

Сортировка (1555–1565): из подписки param subscriptions-sort-type, допустимые "alphabet"|"ping"|"without", иначе userSortType. alphabet — по name.lowercase(); ping — по pings[groupKey] (null → Long.MAX_VALUE); without — как есть.

Пусто → Text "Нет серверов" (no_servers), bodySmall, onSurfaceVariant, padding horizontal 16.dp, vertical 6.dp (1570–1576).

Иначе для каждой группы — ProviderGroupRow (1580–1615) и Spacer(4.dp) после всех.
Заголовок строки: для local — "Узлы" (MANUAL_GROUP_TITLE), иначе group, а при пустой группе — provider.title, иначе "Вручную" (1581–1585).
description — groupDescription первого узла группы с непустым описанием (1586–1587).
hide-settings=1 → onShowJson = null (1605–1606).

## 2.9 Строка группы ProviderGroupRow (1871–2023)

Row: padding horizontal 2.dp, vertical 1.dp; clip RoundedCornerShape(10.dp); фон: isActive → primary.copy(alpha 0.16f), isSelected → primary.copy(alpha 0.08f), иначе Transparent; inner padding horizontal 10.dp, vertical 9.dp; combinedClickable(onClick) (1901–1916).

Содержимое слева направо:
1. Column(weight 1f):
   - название: bodyMedium, цвет primary если активна иначе onSurface, fontWeight SemiBold если активна, maxLines 1, ellipsis (1920–1927).
   - описание (если есть): labelSmall, primary.copy(alpha 0.8f) если активна, иначе onSurfaceVariant (1928–1936).
2. Spacer 8.dp.
3. Кнопка "Пинг" (ping_action) — ТОЛЬКО для активной строки (canPingRow = isActive && pingHost не пуст && pingPort > 0): Box clip RoundedCornerShape(999.dp), фон primary.copy(alpha 0.14f), padding horizontal 8.dp, vertical 3.dp; при замере — CircularProgressIndicator 12.dp stroke 2.dp; замер: NetPing.tcpLatency(host, port, timeoutMs = 5000, viaTunnel = true, testUrl) (1940–1969). Spacer 6.dp после.
4. Индикатор пинга:
   - isPinging → CircularProgressIndicator 14.dp, strokeWidth 2.dp (1972–1976);
   - иначе если hasPing или localPing != null:
     - режим icon (pingAsIcon): Box 10.dp CircleShape с цветом из порогов (см. 2.1) (1978–1991);
     - режим time: Text "<N> мс" либо "н/д" (ping_not_available), labelMedium, primary если активна, иначе onSurfaceVariant (1993–1997).
5. Кнопка раскрытия JSON: Box 22.dp, CircleShape, фон primary.copy(alpha = if isActive 0.22f else 0.12f), символ "›" bodyMedium Bold, primary (2000–2017).
6. Если строка активна — PulseDot(ConnectedColor, pulsing = true, size 8.dp) (2018–2021).

pingAsIcon (1566–1569): param ping-result из подписки (если isParamEnabled(PING_RESULT)) иначе userPingResult; режим "icon".

Состояния активности (1593–1595): isPinging = isConnecting && activeServerId == groupKey; isActive = !isConnecting && activeServerId == groupKey. activeServerId передаётся как null, когда не busy (1001).

Важно: текст "н/д" показывается только если ключ пинга вообще есть в map (hasPing). В pingProvider нули явно записываются, чтобы строка показала "н/д", а не пустоту (819–823).

## 2.10 Тапы и подключение

Одиночный тап по строке (1598–1601): selectedGroup = rawGroup (подсветка), и onGroupSelect(firstNode) — запоминает выбор.
onGroupSelect (1061–1093): вычисляет targetKey (для local/пустой группы — server.id, иначе groupKey "group:<providerId>|<group>"); двойной тап детектируется вручную: targetKey == lastTapKey && now - lastTapAt <= TAP_WINDOW_MS (400 мс) → подключение; иначе запоминает lastTapKey/lastTapAt и сохраняет pickedTargetKey (DataStoreManager.savePickedTarget).

Двойной тап / onGroupClick (1038–1058): если уже CONNECTED на этом же ключе — disconnect(); иначе pickedTargetKey = key, savePickedTarget, connectTo(target).

connectTarget (312–345) — что подключит кнопка: pickedTargetKey (group сначала, потом node) → activeServerId → lastServerId → первый доступный узел. Провайдеры с proxy-enable = 0 исключаются (кроме devShowDisabledProviders) (313–317).

connectTo (390–408): если идёт обновление подписки (refreshingProviders не пуст, isAddingProvider, isChangingUrl) — Toast "Дождитесь обновления подписки" (wait_subscription_update) и выход; далее VpnService.prepare(context); если требуется разрешение — запускает launcher и запоминает pendingConnect; иначе startProxy.

vpnPermissionLauncher (376–387): RESULT_OK → startProxy(target), иначе Toast "Разрешение VPN не выдано" (error_vpn_permission); pendingConnect сбрасывается.

startProxy (352–374): Node → XrayServiceManager.start(context, serverId); Group → XrayServiceManager.startGroup(context, providerId, group) (берёт конфиг панели provider.rawConfigs[group], логирует число узлов/конфигов).

connect() (410–417): нет цели → Toast "Выберите сервер" (connect_no_selection).

Ключ группы: XrayServiceManager.groupKey(providerId, group) = "group:<providerId>|<group>" (XrayServiceManager.kt:16).

## 2.11 Пинг (705–841)

pingProvider(provider, nodes):
- не запускается, если nodes пуст или провайдер уже пингуется (706).
- старые значения групп этого провайдера сбрасываются (708).
- пинг и обновление подписки взаимоисключающие: незавершённые refreshJobs отменяются (710–715).
- представители: первый узел каждой группы (716).
- метод: param ping-type из подписки, нормализация normalizePingMethod (122–129): tcp/direct→tcp, icmp→icmp, tunnel→tunnel, proxy-get/get→proxy-get, proxy/proxy-head/head→proxy-head; иначе userPingMethod (718).
- тайм-аут: userPingTimeout.toIntOrNull() coerceIn(5, 15) сек, по умолчанию 5 (719–720).
- URL теста: userPingUrl.ifBlank { null } (721); по умолчанию в DataStoreManager DEFAULT_PING_URL = "https://www.gstatic.com/generate_204". Если пуст — в proxy-режиме берётся "https://www.gstatic.com/generate_204" (771).
- замеров attempts = 2 при userPingViaProxy == "double", иначе 1; берётся минимум (723, 144–152).
- tunnelUp = состояние CONNECTED (724).

Ветки measure (736–784):
- icmp → системный ping: Runtime.exec(["ping", "-c", "1", "-W", timeoutSec, host]), парсинг Regex("time=([0-9.]+)\\s*ms") (132–142).
- tunnel → NetPing.tcpLatency(..., viaTunnel = true, testUrl).
- tcp → NetPing.tcpLatency(address, port, timeoutMs).
- иначе (proxy-head/proxy-get): конфиг группы из rawConfigs или XrayCore.buildGroupConfig; ядровой FastPing.measure(config, url) под withTimeoutOrNull(PING_MEASURE_GUARD_MS = 6_000). Узлы с "xhttp" в streamJson сразу меряются TCP (774–776). Нет конфига → TCP-фолбэк.
- Замеры последовательные: withTimeoutOrNull(PING_SERIAL_BUDGET_MS = 9_000) по всем группам, порт socks = GroupPinger.portFor(index) (788–797).
- Остаток (значение <= 0) добирается TCP параллельно, withTimeoutOrNull(PING_RETRY_MS = 1_500) (798–818).
- В конце нули пишутся явно (820–823). finally снимает pingingProviders — иначе спиннер навсегда (830–833).

PING_BUDGET_MS (2_800) объявлен, но в этом файле не используется — мёртвая константа.

## 2.12 Автозапуски пинга и подписки

LaunchedEffect(isLoaded, providers) (844–873):
- ping-on-open: param subscription-ping-onopen-enabled ИЛИ userPingOnOpen, и pings пуст → пинг всех провайдеров.
- ping-on-startup: userPingOnStartup, !startupPingDone, pings пуст → один раз за процесс.
- pingAfterUpdate (после успешного обновления подписки) → пинг.
- subscription-autoconnect + состояние DISCONNECTED + есть цель → connectTo.

LaunchedEffect(runtimeState, providers, isLoaded) (876–887): при CONNECTED и userPingOnConnect — пинг один раз (pingOnConnectDone); при DISCONNECTED флаг сбрасывается.

Автообновление (632–661): интервал = userAutoUpdateMinutes, если > 0, иначе минимальный updateIntervalMinutes среди провайдеров с feature auto_update (> 0). Только пока экран RESUMED (repeatOnLifecycle), каждые interval минут обновляет провайдеров с непустым url и auto_update, затем reload() + autoSwitchIfNeeded(). Если userAutoUpdateMinutes > 0, но ни у одного провайдера нет auto_update — автообновление не запускается (638–640).

autoSwitchIfNeeded (430–459): после обновления, если активный ключ исчез — переключается на первую группу/первый узел, иначе disconnect().

## 2.13 Добавление/изменение/удаление провайдера

applySubscription(url, previous, backupUrls) (461–494): пробует основной URL + provider.backupUrls; parseSubscription; если узлов 0 → null; иначе meta.toProvider(url, previous) + backupUrls, upsertProvider, replaceProviderServers.

addProvider (534–550): пустой url или уже идёт добавление → выход; ошибка → addProviderError = "Не удалось обновить подписку" (provider_refresh_failed); успех → закрыть диалог, reload, Toast "Подписка обновлена" (provider_refreshed) — обратите внимание: count передаётся, но в строке нет плейсхолдера, поэтому текст всегда без числа.

refreshProvider (496–532): пустой url → Toast provider_refresh_failed; останавливает пинг; если обновление уже идёт — выход; иначе refreshingProviders += id, applySubscription, reload + autoSwitchIfNeeded, при userPingOnUpdate ставит pingAfterUpdate; ошибка → Toast provider_refresh_failed.

changeProviderUrl (663–679): аналогично, changeUrlTarget = null после успеха.

togglePin (681–687): provider.copy(pinned = !pinned) + reload.

moveProvider(provider, delta) (689–702): перестановка id в списке, reorderProviders, локально переставляет список без перезагрузки.

deleteProviderTarget → AlertDialog (1150–1183): заголовок "Удалить провайдера", текст "Провайдер «%1$s» и все его узлы будут удалены." (delete_provider_question; подставляется title.ifBlank { url }); подтверждение "Удалить" (action_delete) красным, отмена "Отмена"; удаление deleteProvider + reload.

Ручные узлы (local): кнопка Delete в шапке, contentDescription "Удалить все узлы" (delete_all_nodes), tint error; AlertDialog: заголовок "Удалить все узлы", текст "Все узлы, добавленные вручную, будут удалены.", подтверждение "Удалить" (delete), отмена "Отмена"; действие — replaceProviderServers("", emptyList()) (1427–1451, 1018–1024).

Импорт текста/файла/QR на этом экране (см. 2.14): если текст начинается с http:// или https:// — это подписка (addProvider), иначе список узлов (parseText), создаётся Provider с UUID и title из источника, replaceProviderServers, Toast provider_refreshed.

## 2.14 Диалоги списка

### ProviderUrlDialog (2025–2111) — используется для "Добавить провайдера" и "Ссылка подписки"

- AlertDialog; title — переданный ("Добавить провайдера" / "Ссылка подписки").
- OutlinedTextField: label "URL-адрес подписки" (url_hint), placeholder "vless://… или https://… (можно несколько строк)" (url_placeholder), minLines 2, maxLines 4, keyboardType Uri, enabled = !loading, fillMaxWidth (2044–2054).
- Spacer 8.dp, затем (если заданы оба колбэка) Spacer 12.dp и Row(spacedBy 8.dp) с двумя OutlinedButton weight(1f): "QR-код" (qr_short) → navigate("qr-scanner"); "Файл" (file_short) → filePicker.launch(["text/*", "application/json", "application/octet-stream"]) (2056–2077, 1127–1129).
- error (если не null): Spacer 8.dp + Text bodySmall colorScheme.error (2078–2085).
- loading → Spacer 12.dp + LinearProgressIndicator fillMaxWidth (2086–2089).
- confirmButton: Button "Сохранить" (save), enabled = !loading && url.isNotBlank(); onConfirm(url.trim(), initialBackup без пустых и без дубля текущего url) (2092–2103).
- dismissButton: TextButton "Отмена" (cancel), enabled = !loading.
- Диалог нельзя закрыть тапом мимо, пока loading: onDismiss игнорируется в вызывающем коде (1119–1124, 1140–1145).

### Диалог JSON-конфига (2130–2215)

Свой Dialog (usePlatformDefaultWidth = false), Surface fillMaxWidth(0.94f), shape RoundedCornerShape(24.dp), tonalElevation 6.dp, внутренний padding 20.dp:
- заголовок "Конфиг подключения" (json_config_title), headlineSmall;
- подзаголовок "%1$s · %2$d узлов · %3$d символов" (json_config_subtitle, title = группа или название провайдера, число узлов, длина текста);
- Spacer 12.dp; Surface(surfaceVariant.copy(alpha 0.5f), RoundedCornerShape(10.dp)) → Box heightIn(max 360.dp), вертикальный и горизонтальный скролл, padding 10.dp, моноширинный bodySmall, softWrap = false;
- Spacer 8.dp; Row(End) с тремя TextButton: "Закрыть" (close), "Копировать" (json_copy → ClipboardManager + Toast "JSON скопирован"), "Поделиться" (json_share → Intent.ACTION_SEND text/plain + createChooser).

Текст конфига (groupConfigText, 2113–2128): rawConfigs[group] (конфиг панели с балансировщиком), иначе XrayCore.buildGroupConfig; pretty-print через kotlinx.serialization Json { prettyPrint = true }; при ошибке — исходная строка.

## 2.15 Чего на экране НЕТ (важно для паритета)

- Поиска по серверам/провайдерам нет вообще (в файле единственный TextField — URL в диалоге, 2044).
- Фильтров/чипов фильтрации нет.
- Отдельных строк узлов нет — только строки групп.
- Переименования провайдера или узла в UI нет (grep "переимен"/"rename" по UI не находит).
- Долгого нажатия (onLongClick) на строках нет: контекстные меню — только меню провайдера (MoreVert), контекстного меню узла нет.
- Удаления отдельного узла/группы из списка нет; есть только удаление всех ручных узлов.
- Строк confirm_delete / delete_server / delete_server_question (strings.xml:156–158) этот экран не использует.
- Сортировка провайдеров по pinned не выполняется в коде экрана: pinned влияет только на иконку и меню (порядок приходит из хранилища / reorderProviders).

---

# 3. Экран добавления подписки (AddSubscriptionScreen.kt)

Сигнатура: AddSubscriptionScreen(navController, initialUrl = "") — 46–49. Маршрут "add-subscription?url={url}".

Состояние (58–62): url (инициализируется initialUrl), fileName, fileContent, isLoading, errorMessage.

QR-результат приходит через savedStateHandle текущего back stack entry, ключ "qr_result": url = scanned, ключ удаляется (64–74).

Чтение файла (76–104): OpenDocument; ContentResolver.openInputStream + readText; пусто → errorMessage = "Файл пуст" (error_file_empty); успех → fileContent, fileName = uri.lastPathSegment ?: "Выбранный файл" (file_selected), errorMessage = null; исключение → e.message ?: "Не удалось прочитать файл" (error_file_read).

Импорт (106–156):
- источник = fileContent (если не пуст) иначе url.trim(); пусто или isLoading → тихий выход.
- строки: trim, отбрасываются пустые и начинающиеся с "#".
- если есть файл ИЛИ строк > 1 → parseText(sourceText), иначе parseSubscription(sourceText).first (то есть одна строка трактуется как URL подписки, несколько — как список конфигов).
- пусто → errorMessage = "Не найдено ни одного сервера" (error_import_empty).
- иначе addServers, Toast с plurals servers_added: "Добавлен %d сервер" / "Добавлено %d сервера" / "Добавлено %d серверов" (strings.xml:139–144), LENGTH_LONG; навигация на "servers" с popUpTo("servers") { inclusive = true }.
- исключение → errorMessage = e.message ?: "Не удалось импортировать подписку" (error_import).

UI (164–333): XrayBackground → Scaffold(containerColor Transparent):

1. TopAppBar: title GradientTitle("Добавить подписку"), navigationIcon ArrowBack contentDescription "Назад" (back), enabled = !isLoading (168–182).
2. Column: fillMaxSize, padding(scaffold), verticalScroll, padding 16.dp, spacedBy 12.dp (185–192).
3. OutlinedTextField URL: label "URL-адрес подписки", placeholder "vless://… или https://… (можно несколько строк)", minLines 5, maxLines 10, enabled = !isLoading && fileContent == null; любой ввод сбрасывает errorMessage (193–205).
4. Карточка выбранного файла (207–254), если fileName != null: Card с тем же градиентным фоном, что и карточки провайдера ([surface 0.92f → primary 0.12f]); Row padding start 16, top 8, bottom 8, end 8: иконка FileOpen, Spacer 12.dp, Column(weight 1f): имя файла (bodyMedium, 1 строка, ellipsis) + "Строк: %1$d" (file_lines, число непустых строк); IconButton Close contentDescription "Очистить" (action_clear), enabled = !isLoading.
5. Row(spacedBy 8.dp): OutlinedButton "Из буфера" (paste_short) с иконкой ContentCopy — берёт первое текстовое вложение буфера, сбрасывает файл и ошибку; OutlinedButton "QR-код" (qr_short) с иконкой QrCode2 → navigate("qr-scanner") (256–294).
6. OutlinedButton на всю ширину "Выбрать файл" (choose_file) с иконкой FileOpen → filePicker.launch(["text/*"]) (296–304).
7. Блок ошибки (306–319): Card с containerColor = colorScheme.errorContainer, текст padding 16.dp, цвет onErrorContainer.
8. GradientButton: текст "Импорт…" (importing) при isLoading, иначе "Импортировать" (import_subscription); loading = isLoading; enabled = !isLoading && (url не пуст || fileContent не пуст) (321–331).

Валидации URL как таковой нет: ни схемы, ни формата — проверяется только непустота; неверный URL приводит к ошибке импорта (текст из исключения либо "Не удалось импортировать подписку").

---

# 4. QR-сканер (QRScannerScreen.kt)

Android-специфика: CameraX (Preview + ImageAnalysis, STRATEGY_KEEP_ONLY_LATEST) + ML Kit BarcodeScanning (только FORMAT_QR_CODE), камера DEFAULT_BACK_CAMERA, PreviewView.ScaleType.FILL_CENTER, отдельный однопоточный executor, подписка на жизненный цикл (190–279).

Логика:
- hasPermission из ContextCompat.checkSelfPermission(CAMERA) (45–50); при отсутствии — сразу запрос разрешения (74–78).
- finishWithResult (54–62): игнорирует пустое и повторное срабатывание (isScanned); пишет rawValue в savedStateHandle ПРЕДЫДУЩЕГО back stack entry под ключом "qr_result" и делает popBackStack(). Первый непустой штрихкод из кадра.
- cameraError заполняется при отказе в разрешении и при ошибке запуска камеры (текст ошибки + ": " + e.message).

UI (80–187): XrayBackground → Scaffold(Transparent):
1. TopAppBar: GradientTitle("Сканирование QR-кода") (qr_scan_title), ArrowBack "Назад" (back).
2. Если нет разрешения — Column по центру, padding 32.dp: Text "Нет разрешения на использование камеры" (error_camera_permission) или текст ошибки, bodyLarge, по центру; Spacer 16.dp; Button "Разрешить доступ" (grant_permission) → повторный запрос.
3. Иначе CameraPreview + слой затемнения Box fillMaxSize, background Color.Black.copy(alpha = 0.35f) (144–148).
4. Рамка: Surface align Center, size 260.dp, shape MaterialTheme.shapes.medium, фон colorScheme.surface.copy(alpha = 0.15f), BorderStroke 2.dp цветом primary (150–160).
5. Card align BottomCenter, padding 24.dp, fillMaxWidth; внутри padding 16.dp: Text "Наведите камеру на QR-код со ссылкой сервера" (qr_instruction), bodyMedium; при ошибке — Spacer 8.dp и текст ошибки bodySmall colorScheme.error (162–182).

Сообщения об ошибках: "Нет разрешения на использование камеры" (error_camera_permission), "Не удалось запустить камеру" (error_camera_unavailable).

Для Windows-порта аналога нет: нужен либо ввод строки/вставка из буфера, либо чтение QR с изображения/экрана (импорт файла изображения).

---

# 5. Экран «Пинг» (PingScreen.kt)

Открывается из SettingsScreen (SettingsScreen.kt:160), не отдельным маршрутом. Сигнатура PingScreen(onBack).

Значения по умолчанию (DataStoreManager.kt:111–115): DEFAULT_PING_METHOD = "proxy-head", DEFAULT_PING_VIAPROXY = "double", DEFAULT_PING_TIMEOUT = "5", DEFAULT_PING_URL = "https://www.gstatic.com/generate_204", DEFAULT_PING_RESULT = "time".

Сохранение: каждое изменение сохраняется сразу (метод, режим, результат, URL), тайм-аут — по окончании перетаскивания слайдера; кнопка "Сохранить" в шапке вызывает save() (все поля, timeout coerceIn(5, 15)) и onBack (67–75, 89).

UI: TunnelScaffold(titleRes = "Пинг", onBack, actions = TextButton "Сохранить" (save)) → Column fillMaxSize, padding(scaffold), verticalScroll, padding 16.dp, spacedBy 12.dp (85–99).

Секции (TunnelSectionTitle: titleSmall, primary, padding start 4.dp, top 8.dp; TunnelCard: Card fillMaxWidth, RoundedCornerShape(16.dp), surface.copy(alpha 0.9f), padding 16.dp, spacedBy 10.dp — TunnelScreens.kt:679–706):

1. "Тип пинга" (ping_section_method) — 5 радио-строк с разделителями HorizontalDivider:
   - "Через прокси (HEAD)" (ping_method_proxy_head) / "HTTP HEAD-запрос через прокси — как в оригинальном клиенте"; value "proxy-head".
   - "Через прокси (GET)" / "HTTP GET-запрос через прокси"; value "proxy-get".
   - "TCP" / "TCP-соединение с узлом напрямую"; value "tcp".
   - "ICMP" / "Системный ping (ICMP echo) без прокси"; value "icmp".
   - "Через активный туннель" / "Замер через уже подключённый прокси"; value "tunnel".
2. "Режим (via Proxy)" (ping_section_viaproxy): "Double" / "Два запроса, берётся лучший" (value "double"); "KeepAlive" / "Один запрос по уже установленному TLS" (value "keepalive").
3. "Тайм-аут прокси-пинга" (ping_timeout_title): строка с текущим значением "%1$d сек" (ping_timeout_value) цветом primary; Slider valueRange 5f..15f, steps = 9 (шаг 1), при отпускании сохраняется coerceIn(5, 15).
4. "Настройки URL-теста" (ping_section_url): OutlinedTextField label "URL для проверки" (ping_url_title), keyboardType Uri, singleLine, shape RoundedCornerShape(12.dp); справа снизу TextButton "Сбросить" (ping_url_reset) → DEFAULT_PING_URL и сохранение.
5. "Результат пинга" (ping_result_title): радио "Время" (ping_result_time, value "time") и "Иконка" (ping_result_icon, value "icon"), без пояснений.

Строка выбора (202–228): Row(clickable = onSelect, padding vertical 6.dp): Column(weight 1f) с заголовком bodyLarge и пояснением bodySmall onSurfaceVariant (если не пусто) + RadioButton.

Примечание: пояснение к режиму говорит, что он имеет смысл только для замеров через прокси (комментарий 116), но UI его не скрывает.

---

# 6. Модели данных

## 6.1 Server (model/Server.kt:7–49)

| Поле | Тип / значение по умолчанию | Смысл |
|---|---|---|
| id | String = UUID.randomUUID().toString() | идентификатор узла; он же serverId в RuntimeStatus |
| name | String = "" | название узла |
| group | String = "" | группа (обычно имя подписки/конфига); пустая — «Без группы» (комментарий 10) |
| groupDescription | String = "" | описание группы из meta.serverDescription |
| description | String = "" | описание подключения; пусто — показываем тип (например "VLESS · XHTTP") |
| providerId | String = "" | провайдер (подписка); пусто — добавлен вручную |
| protocol | Protocol = Protocol.VLESS | VLESS / VMess / Trojan / Shadowsocks / Socks (51–57) |
| address | String = "" | хост |
| port | Int = 443 | порт |
| uuid | String = "" | VLESS/VMess id |
| username | String = "" | SOCKS |
| password | String = "" | Trojan/Shadowsocks/SOCKS |
| method | String = "" | Shadowsocks: aes-256-gcm и т.п. |
| alterId | Int = 0 | VMess |
| network | String = "tcp" | tcp, ws, grpc, h2, http, xhttp |
| path | String = "" | путь |
| host | String = "" | host-заголовок |
| serviceName | String = "" | gRPC |
| tls | String = "none" | none, tls, reality |
| sni | String = "" | SNI |
| alpn | String = "" | ALPN |
| fingerprint | String = "" | fingerprint |
| publicKey | String = "" | REALITY |
| shortId | String = "" | REALITY |
| allowInsecure | Boolean = false | не проверять сертификат |
| flow | String = "" | flow (XTLS) |
| streamJson | String = "" | оригинальный streamSettings из подписки (JSON); пусто — строим из полей выше |
| trafficStats | TrafficStats = TrafficStats() | upload/download/total: Long = 0L (59–64) |

## 6.2 Provider (model/Provider.kt:11–42)

| Поле | По умолчанию | Смысл |
|---|---|---|
| id | UUID | ключ; для ручных узлов используется псевдо-id "local" (это НЕ Provider) |
| url | "" | адрес подписки |
| title | "" | имя; пусто → хост из URL |
| description | "" | описание |
| supportUrl | "" | ссылка поддержки (кнопка «Поддержка») |
| webPageUrl | "" | ссылка на страницу/Telegram (кнопка «Telegram») |
| updateIntervalMinutes | 0 | период автообновления из подписки |
| updatedAt | 0L | время последнего обновления (показывается как HH:mm) |
| upload / download / total | 0L | трафик; used = upload + download (43) |
| expireAt | 0L | дата окончания тарифа |
| pinned | false | закрепление (иконка/меню) |
| order | 0 | позиция в списке |
| features | emptyMap() | что передала подписка: ключ функции → вкл/выкл |
| disabledFeatures | emptyList() | выключено вручную; обновление снимает флаг |
| params | emptyMap() | сырые app-management параметры (см. Managed) |
| disabledParams | emptyList() | параметры, выключенные вручную |
| rawConfigs | emptyMap() | готовые конфиги xray по группам (есть balancers/burstObservatory) |
| backupUrls | emptyList() | резервные адреса подписки |

API: endpoints (43) — url + backupUrls, без пустых и дублей; used (44); featureTransmitted(key) = features[key] == true (46); isFeatureEnabled(key) = передан и не в disabledFeatures (48); param(key) — непустое значение (50); paramBool(key) — "1" | "true" | "on" без учёта регистра (51–54); isParamEnabled(key) = params.containsKey && key !in disabledParams (57).

Features (61–72): node_list, provider_list, rule_list, banner, update_button, auto_update; ORDER = [auto_update, node_list, provider_list, rule_list, banner, update_button].

## 6.3 Managed (model/Managed.kt)

Ключи app-management (строки параметров подписки):
- Подписка/профиль (15–29): profile-title, profile-update-interval, profile-web-page-url, support-url, subscription-userinfo, announce, hide-settings, subscription-pin, subscriptions-collapse, subscriptions-expand-now, subscriptions-sort-type, subscription-autoconnect, subscription-autoconnect-type, subscription-ping-onopen-enabled, subscription-auto-update-enable.
- Прокси/ядро (32–45): proxy-enable, app-auto-start, ping-type, ping-result, mux-enable, mux-tcp-connections, mux-quic, mux-xudp, custom-tunnel-config, socks-auth-mode, socks-auth-user, socks-auth-password, tun-enable, check-url-via-proxy.
- Маршрутизация Android (48–52): include-all-networks-enable, exclude-local-networks-enable, exclude-routes, per-app-proxy-mode, per-app-proxy-list, per-app-proxy-list-invert.
- Дополнительно от панелей Remnawave/INCY (56–63): hide-url, routing, subscription-refill-date, content-disposition, providerid, x-hwid-active, x-hwid-not-supported, x-hwid-max-devices-reached.
- APPLIED (66–88) — что приложение реально применяет и для чего показывает переключатели в настройках; ORDER (91–124) — порядок показа; ALL (127–149) — известные ключи (остальные игнорируются); labelRes (153–187) — подписи; Category (190–198): connection, ping, interface, subscriptions, other, ORDER в этом порядке; category(key) (200–211).

Для паритета важно: hide-url запрещает показывать/менять адрес подписки (используется в меню, ServerListScreen.kt:1715), hide-settings запрещает показ JSON (1605), proxy-enable = 0 блокирует подключение к провайдеру (313–317, 1547), node_list блокирует показ групп (1548–1552).

---

# 7. Общие визуальные элементы (ui/components/StarfieldBackground.kt)

- XrayBackground (136–191): полноэкранный фон = StarfieldBackground(bgBrush, starColor, muted) + (в тёмной теме, кроме Custom) затемнение Color.Black.copy(alpha = 0.12f). Градиент зависит от стиля: Default — вертикальный [background, primary 0.12f, background] в тёмной теме / [surface, primary 0.18f, surface] в светлой; Accent — [primary 0.55f/0.25f, background 0.70f, tertiary 0.40f/0.20f]; Custom — [background 0.15f, surface 0.05f, background 0.35f]. starColor = White в тёмной, primary в светлой.
- GradientTitle (220–237): titleLarge с вертикальным градиентом primary→tertiary, цвета подмешиваются к onBackground, пока контраст WCAG не станет ≥ 3.0 (206–216); maxLines 1, ellipsis.
- GradientButton (241–292): Box fillMaxWidth, heightIn(min 56.dp), RoundedCornerShape(28.dp), градиент primary→tertiary, shadow 10.dp (ambient/spot primary), alpha 0.55f при disabled; при loading — CircularProgressIndicator 20.dp stroke 2.dp + Spacer 12.dp; иконка 20.dp + Spacer 10.dp; текст titleMedium цветом onPrimary.
- GradientFab (296–320): см. 2.5.
- PulseDot (324–345): размер по умолчанию 10.dp, CircleShape, при pulsing — бесконечная анимация alpha 0.35f↔1f, tween(900 мс), RepeatMode.Reverse.

---

# 8. Android-специфика и её смысл для Windows

| Android-механизм | Где | Смысл функции | Что делать на Windows |
|---|---|---|---|
| VpnService.prepare + ActivityResult | ServerListScreen.kt:376–408 | Системный запрос разрешения на VPN перед стартом туннеля; без него туннель не поднять | Прямого аналога нет: туннель поднимается процессом-ядром/системным прокси; запрос разрешения не нужен. Ошибку "Разрешение VPN не выдано" заменить на ошибку прав администратора/driver/WinTun, если применимо |
| startService(ProxyService.ACTION_STOP) и XrayServiceManager.start/startGroup | 419–424, 352–374 | Поднятие/остановка foreground-сервиса с ядром Xray (уведомление, живучесть в фоне) | Заменить на управление дочерним процессом ядра (spawn/kill, статус через pipe/stdout или локальный API). Foreground-уведомление не нужно |
| Toast | везде | Короткие сообщения об успехе/ошибке | Снэкбар/тост в окне; тексты сохранить дословно |
| ClipboardManager + ClipData | 2192–2196, AddSubscriptionScreen.kt:259–267 | Копировать JSON / вставить из буфера | Буфер обмена Windows (Win32/UI-фреймворк) |
| Intent.ACTION_SEND + createChooser | 2200–2207 | «Поделиться» конфигом через другие приложения | Аналог: «Сохранить в файл» / «Копировать»; системного шеринга нет |
| ActivityResultContracts.OpenDocument + ContentResolver | 610–628, AddSubscriptionScreen.kt:100–104 | Выбор файла подписки через SAF | Стандартный диалог открытия файла |
| CameraX + ML Kit BarcodeScanning (только QR) | QRScannerScreen.kt:190–279 | Сканирование QR камерой | Аналога нет: заменить вставкой из буфера/чтением QR из файла изображения либо внешним сканером |
| savedStateHandle("qr_result") | QRScannerScreen.kt:58–61; ServerListScreen.kt:598–608; AddSubscriptionScreen.kt:66–74 | Возврат результата сканера на предыдущий экран | Обычный возврат значения из модального окна |
| requestPermission(CAMERA) | QRScannerScreen.kt:64–78 | Разрешение камеры | Не требуется |
| android.util.Base64.decode | 2218–2227 | Декодирование announce вида "base64:..." | Любой base64-декодер |
| Runtime.exec("ping", "-c", ...) | 132–142 | ICMP-пинг системной утилитой (флаги Linux) | Windows: ping -n 1 -w <ms> host; парсинг другой ("time=" / "время="), нужен отдельный regex |
| NetPing.tcpLatency(viaTunnel) / FastPing.measure / GroupPinger.portFor | 736–815 | TCP-замер; замер через ядро по SOCKS-порту; порт на индекс группы | Сохранить логику, но порты/адреса ядра задавать конфигом Windows-ядра |
| Boot receiver и плитка быстрых настроек | в перечисленных файлах ОТСУТСТВУЮТ, но есть в проекте: receiver/BootReceiver.kt, service/TunnelTileService.kt, AndroidManifest.xml:10, 77, 80, 86 | Автостарт VPN после перезагрузки; кнопка включения туннеля в шторке | Аналога плитки нет; автостарт после входа в систему возможен (Task Scheduler / автозапуск), но требует отдельного решения |

---

# 9. Сводка чисел для паритета

Размеры/отступы:
- FAB 56.dp; иконка FAB по умолчанию; GradientButton min height 56.dp, радиус 28.dp, тень 10.dp.
- Кнопка подключения: height 44.dp, радиус 16.dp; спиннер 20.dp stroke 2.dp.
- CompactIconButton: 38.dp, иконка 21.dp, padding horizontal 1.dp, фон primary 0.12f; спиннер 18.dp.
- LazyColumn: между карточками 12.dp; contentPadding 16/16/8/88 dp.
- Шапка карточки: padding 12/6/6/4 dp; подпись под именем 9.sp.
- Строка группы: внешний padding 2/1 dp, радиус 10.dp, внутренний padding 10/9 dp; чип «Пинг» радиус 999.dp и padding 8/3 dp; точка 10.dp; спиннер 14.dp; кнопка JSON 22.dp; PulseDot 8.dp.
- Полоса трафика: высота 20.dp, радиус 10.dp.
- JSON-диалог: ширина 0.94 экрана, радиус 24.dp, elevation 6.dp, padding 20.dp, блок конфига радиус 10.dp, max height 360.dp.
- Диалог URL: поле 2–4 строки; кнопки QR/Файл в Row spacedBy 8.dp.
- AddSubscription: padding 16.dp, spacedBy 12.dp, поле URL 5–10 строк.
- QR: рамка 260.dp, рамка 2.dp, вуаль 35% чёрного, нижняя карточка padding 24.dp/16.dp.
- Слайдер тайм-аута: 5..15, steps 9.

Тайминги/пороги:
- TAP_WINDOW_MS 400; PING_SERIAL_BUDGET_MS 9000; PING_MEASURE_GUARD_MS 6000; PING_RETRY_MS 1500; PING_BUDGET_MS 2800 (не используется).
- Пинг строки активной группы: timeout 5000 мс через туннель.
- Тайм-аут пинга: 5..15 с, по умолчанию 5.
- Цвета пинга: 150 мс и 400 мс; HEX: 0xFF2E7D32, 0xFFF9C622, 0xFFE06666.
- Автообновление: минуты, только на переднем плане; 0 = из подписки.

Тексты (дословно, strings.xml): см. разделы 2–5; ключевые: "Подключиться", "Отключиться", "Выберите сервер", "Обновление подписки…", "Нет провайдеров. Добавьте подписку.", "Добавить провайдера", "Нет серверов", "Пинг серверов", "Пинг", "н/д", "Запрещено подпиской", "Узлы", "Вручную", "Конфиг подключения", "Сканирование QR-кода", "Импорт…", "Импортировать", "Не найдено ни одного сервера".

---

# 10. Что проверить при портировании (риски паритета)

1. Одна строка = одна ГРУППА, не узел. Число мс относится к группе (первый узел группы / конфиг балансировщика).
2. Двойной тап реализован вручную (400 мс), а не штатным combinedClickable двойным кликом — на десктопе тот же порог нужно эмулировать, иначе разъедется поведение «выбрать vs подключить».
3. Пинг и обновление подписки взаимоисключающие в ОБЕ стороны (pingProvider отменяет refreshJobs, refreshProvider отменяет pingJob).
4. Кнопка «Подключиться» имеет 4 состояния текста; busy-состояние — красная кнопка отключения.
5. Пустой экран показывается только при отсутствии провайдеров; пустой список узлов внутри карточки — строка "Нет серверов".
6. Порядок провайдеров хранится в Provider.order и меняется пунктами меню (вверх/вниз), а не drag-and-drop.
7. Многое скрывается флагами подписки: hide-url, hide-settings, proxy-enable, node_list, update_button, announce — паритет требует тех же условий.
8. Строки "обновлено HH:mm · <интервал>" и "Сброс трафика: dd.MM.yyyy" локализованы форматами: HH:mm, dd.MM.yyyy, «N мин», «H ч», «H ч M мин», размеры «N B / X.Y KB / X.Y MB / X.XX GB» (2254–2275).