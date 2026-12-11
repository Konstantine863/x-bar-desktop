# X-BAR — Android parity: Activity, Connection screen, starfield, themes

Источник: `C:\X-BAR\app\src\main\` (только чтение; `C:\X-BAR\_backup` игнорировался). Все факты — с указанием файла и строки. Ничего в `C:\X-BAR` не изменялось.

Прочитанные файлы целиком: `MainActivity.kt` (351 стр.), `ui/screens/ConnectionScreen.kt` (426), `ui/components/StarfieldBackground.kt` (345), `ui/theme/Themes.kt` (405), `ui/theme/Theme.kt` (212), `ui/theme/ThemeManager.kt` (71), `res/values/colors.xml` (11), `res/values/themes.xml` (4), `AndroidManifest.xml` (107); дополнительно `core/RuntimeStatus.kt`, `model/Server.kt`, выборка из `data/DataStoreManager.kt` (949), фрагменты `service/ProxyService.kt` и `SettingsScreen.kt`.

Замечание о задании: в задании упомянуты «карточки скорости / пинга / времени», «шестерня», «провайдер», «флаги» на экране подключения. В коде `ConnectionScreen.kt` их **нет**. Экран содержит ровно три блока (info-карточка, статус, кнопка) плюс условные карточки трафика и ошибки. Скорость и пинг живут только в строке уведомления сервиса (`ProxyService.kt:1059,1073-1075,1139-1141`) и на Dev-экране; шестерня — в top bar списка серверов (`ServerListScreen.kt:929-936`). Ниже — только фактическое содержимое.

---

## 1. Activity и навигация

### 1.1 Манифест

- `AndroidManifest.xml:5-13` разрешения: `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `CAMERA`, `REQUEST_INSTALL_PACKAGES`.
- `android.hardware.camera` — `required="false"` (`:15`); `<queries>` для MAIN/LAUNCHER (`:18-23`).
- `application`: `allowBackup="false"`, `usesCleartextTraffic="true"`, тема `@style/Theme.XrayClient` (`:25-33`).
- `MainActivity`: `exported="true"`; intent-filter MAIN/LAUNCHER; VIEW+BROWSABLE для схем `vless`, `vmess`, `trojan`, `ss`, `socks` (`:35-54`); `QS_TILE_PREFERENCES` для долгого нажатия плитки (`:56-60`).
- Сервис `.service.ProxyService`: `permission="android.permission.BIND_VPN_SERVICE"`, `foregroundServiceType="specialUse"`, property `PROPERTY_SPECIAL_USE_FGS_SUBTYPE="vpn"` (`:63-74`).
- `.receiver.BootReceiver` на `BOOT_COMPLETED` (`:76-82`).
- `.service.TunnelTileService` — плитка быстрых настроек (`:85-94`).
- `FileProvider` с authority `${applicationId}.fileprovider` (`:96-104`).

### 1.2 Тема Android и системные бары

- `themes.xml:3`: единственный стиль `Theme.XrayClient`, parent `android:Theme.Material.Light.NoActionBar`.
- **Никакой настройки системных баров в коде нет**: грепом по `app/src/main` не найдены `enableEdgeToEdge`, `setDecorFitsSystemWindows`, `statusBarColor`, `navigationBarColor`, `WindowInsets`, `systemBarsPadding`. Отступы сверху/снизу дают дефолтные window insets `TopAppBar`/`Scaffold` Material3. Статус-бар и навбар — системные (светлый `Material.Light`), контент под них не уходит.
- `colors.xml` (весь файл): `purple_200 #FFBB86FC`, `purple_500 #FF6200EE`, `purple_700 #FF3700B3`, `teal_200 #FF03DAC5`, `teal_700 #FF018786`, `black #FF000000`, `white #FFFFFFFF`, `ic_launcher_background #0B0A14`. Ни один из них UI-кодом не используется.

### 1.3 onCreate (`MainActivity.kt:61-161`)

Порядок:
1. `:65-67` — `handleIntent(intent)` только при `savedInstanceState == null`.
2. `:68` — `requestNotificationPermissionIfNeeded()`: при SDK >= 33 и отсутствии `POST_NOTIFICATIONS` → `requestPermissions(arrayOf(...), 1001)` (`:215-221,225`).
3. `:69` — `UpdateManager.checkOnStart(this)`.
4. `:70` — `requestMaxRefreshRate()`: `display.supportedModes.map { it.refreshRate }`, `maxOrNull()`, запись в `window.attributes.preferredRefreshRate` (`:201-213`).
5. `:71-79` — каждый запуск: `TileService.requestListeningState(this, ComponentName(this, TunnelTileService::class.java))`; ошибки через `runCatching` + `AppLog.w`.
6. `:81-160` — `setContent { ... }`.

Состояние UI (remember, не hoisted во ViewModel): `darkMode = isSystemInDarkTheme()`, `themeName = getAllThemes().first().name` (= «Фиолетовый»), `background = BackgroundStyle.Default`, `fontScale = 1f`, `textColor`/`menuTextColor` = `null` (`:82-88`). Затем `LaunchedEffect(Unit)` (`:90-105`) грузит из DataStore: darkMode; theme — только если `isNotBlank()` и `getThemeByName != null`; fontScale; textColor/menuTextColor как `takeIf { it != -1 }`; background через `backgroundStyleOf(mode, uri, dim, blur)`.

Масштаб шрифта (`:107-113`): `LocalDensity` переопределяется на `Density(density = baseDensity.density, fontScale = baseDensity.fontScale * fontScale)`.

Дерево: `XrayClientTheme(themeName, darkTheme = darkMode, background, textColor = menuTextColor?.let { Color(it) })` → `Surface(fillMaxSize, color = if (customBackground) Color.Transparent else colorScheme.background)` → `XrayApp(...)` (`:114-158`). Комментарий (`:120`): своя картинка рисуется в теме под контентом, Surface не должен её закрывать.

Колбэки сохраняют настройки через `lifecycleScope.launch { dataStoreManager.save... }` (`:130-154`).

### 1.4 Intent-обработка (`MainActivity.kt:163-195,223-231`)

- `onNewIntent` → `setIntent(intent)` + `handleIntent(intent)`.
- Приоритет: extra `UpdateManager.EXTRA_INSTALL_PATH` → `UpdateManager.installDownloaded(this, File(path))` и `return` (`:170-175`).
- Затем `intent.data`: нет URI → выход; нет схемы → выход (`:176-177`).
- `raw.length > 8 * 1024` → отклонение (`:181-184`; `MAX_URL_LENGTH = 8 * 1024`).
- Схемы `https`/`http` без хоста → отклонение (`:185-188`).
- Поддерживаемые схемы: `vless`, `vmess`, `trojan`, `ss`, `socks`, `https`, `http` (`:228-230`) → `pendingUrl = raw`.
- `LaunchedEffect(pendingUrl)` в `XrayApp` → `navigate("add-subscription?url=${Uri.encode(pendingUrl)}") { launchSingleTop = true }` + `onPendingUrlConsumed()` (= `pendingUrl = null`) (`:253-260`).

### 1.5 Граф навигации (`MainActivity.kt:262-350`)

`NavHost(startDestination = "servers")`.

Глобальные переходы (`:265-274`):

| переход | анимация |
|---|---|
| enter | `fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 22 }` |
| exit | `fadeOut(tween(130))` |
| popEnter | `fadeIn(tween(180))` |
| popExit | `fadeOut(tween(130)) + slideOutVertically(tween(200)) { it / 22 }` |

Маршруты:

| route | экран | особенности |
|---|---|---|
| `servers` | `ServerListScreen(navController, mainTextColor = textColor)` | обёрнут в `CompositionLocalProvider(LocalContentColor provides (textColor ?: LocalDefaultTextColor.current))` (`:276-281`) |
| `settings` | `SettingsScreen(...)` | свои анимации (ниже) |
| `connection/{serverId}` | `ConnectionScreen(navController, serverId)` | `serverId` — `NavType.StringType` (`:310-319`) |
| `add-subscription?url={url}` | `AddSubscriptionScreen(initialUrl)` | arg `StringType`, default `""` (`:320-333`) |
| `qr-scanner` | `QRScannerScreen` | `:334-338` |
| `dev` | `DevScreen` | `:339-341` |
| `logs` | `XrayBackground { LogsScreen(onBack = popBackStack) }` | `:342-346` |
| `assistant` | `AssistantScreen(onBack = popBackStack)` | `:347-349` |

Анимации `settings` (`:282-293`): enter `slideInHorizontally(tween(260)) { it } + fadeIn(tween(220))`; exit `fadeOut(tween(140)) + slideOutHorizontally(tween(240)) { -it / 5 }`; popEnter `fadeIn(tween(180)) + slideInHorizontally(tween(240)) { -it / 5 }`; popExit `slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200))`. Комментарий в коде: «Настройки выезжают справа, список при этом слегка уходит влево и гаснет.»

**Важный факт для паритета:** маршрут `connection/{serverId}` объявлен, но **ни одного вызова `navController.navigate("connection/...")` в `app/src/main` нет**. Грепом по `navigate(` найдены только: `add-subscription` (`MainActivity.kt:255`), `servers` (`AddSubscriptionScreen.kt:145`), `qr-scanner` (`AddSubscriptionScreen.kt:282`, `ServerListScreen.kt:1126`), `assistant` (`SettingsScreen.kt:1086`), `dev` (`SettingsScreen.kt:1169`), `logs` (`SettingsScreen.kt:1352`), `settings` (`ServerListScreen.kt:930`). Подключение выполняется прямо из списка кнопкой в top bar: `ConnectButton(... onConnect = { connect() }, modifier = Modifier.weight(1f), height = 44.dp)` (`ServerListScreen.kt:915-926`). Экран `ConnectionScreen` в этой сборке недостижим из UI.

---

## 2. Экран подключения (`ui/screens/ConnectionScreen.kt`)

### 2.1 Вход и данные

`@OptIn(ExperimentalMaterial3Api::class) fun ConnectionScreen(navController: NavController, serverId: String)` (`:45-50`).

Локальное состояние (`:54-62`): `server: Server?`, `isLoaded: Boolean`, `elapsedSeconds: Long`; из `RuntimeStatus`: `state`, `serverId` (activeServerId), `upload`, `download`, `error`.

Загрузка (`:64-67`): `dataStoreManager.loadServers().firstOrNull { it.id == serverId }`, затем `isLoaded = true`.

Производные флаги (`:113-116`):
- `isThisServerActive = activeServerId == serverId`
- `isConnected = isThisServerActive && state == CONNECTED`
- `isConnecting = isThisServerActive && state == CONNECTING`
- `hasError = isThisServerActive && state == ERROR`

Состояния (`core/RuntimeStatus.kt:5-10`): `DISCONNECTED`, `CONNECTING`, `CONNECTED`, `ERROR`. Поля: `state`, `serverId`, `host`, `port`, `upload`, `download`, `error: String?`.

Формы и градиент панелей (`:130-134`): `cardShape = MaterialTheme.shapes.medium` (12 dp, дефолт M3; кастомного `Shapes` в проекте нет — `Theme.kt:135-138` передаёт только `colorScheme` и `typography`); `panelBrush = Brush.linearGradient(listOf(surface.copy(alpha = 0.92f), primary.copy(alpha = 0.12f)))`.

### 2.2 Дерево и все элементы сверху вниз

`XrayBackground { Scaffold(containerColor = Color.Transparent, topBar = {...}) { padding -> ... } }` (`:136-137,155`).

**TopAppBar** (`:140-153`), `containerColor = Color.Transparent` (дефолтная высота M3 64 dp + status-bar inset):
1. `navigationIcon`: `IconButton` с `Icons.Default.ArrowBack`, `contentDescription = stringResource(R.string.back)` = «Назад» (`strings.xml:148`); клик — `navController.popBackStack()`.
2. `title`: `GradientTitle(server?.name?.ifBlank { server?.address.orEmpty() } ?: "")` (`:143`) — имя сервера, при пустом имени — адрес, иначе пустая строка.
3. `actions` **отсутствуют** — шестерни/меню на этом экране нет. FAB нет.

**Заглушки содержимого:**
- `!isLoaded` → `Box(fillMaxSize + padding(padding), contentAlignment = Center)` с `CircularProgressIndicator()`; `return@Scaffold` (`:156-166`).
- `server == null` → `Box(fillMaxSize.padding(padding).padding(32.dp), Center)` с `Text(stringResource(R.string.server_not_found), textAlign = TextAlign.Center, style = bodyLarge)` = «Сервер не найден» (`strings.xml:163`); `return@Scaffold` (`:168-184`).

**Основная колонка** (`:186-193`): `Column(fillMaxSize.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()), horizontalAlignment = CenterHorizontally)`. Внешний отступ 16 dp, контент центрируется по горизонтали и прокручивается.

1) **Info-карточка** (`:194-221`)
- `Card(fillMaxWidth, shape = cardShape, colors.containerColor = Color.Transparent)`, два `background`-слоя: сплошной `scheme.surface`, затем `panelBrush` (`:196-198`).
- Внутри `Column(fillMaxWidth.padding(20.dp), verticalArrangement = spacedBy(8.dp))` (`:202-207`).
- Три строки `InfoRow(label, value)` (`:208-220`):

| label (strings.xml) | value |
|---|---|
| «Протокол» (`protocol`, `:165`) | `current.protocol.name` → `VLESS` / `VMess` / `Trojan` / `Shadowsocks` / `Socks` (`model/Server.kt:51-57`) |
| «Адрес» (`server_address`, `:164`) | `"${current.address}:${current.port}"` (порт по умолчанию 443, `Server.kt:20`) |
| «TLS» (`field_tls`, `:178`) | `current.tls.uppercase(Locale.getDefault())` (значения: `none`, `tls`, `reality`; `Server.kt:36`) |

- `InfoRow` (`:331-347`): `Row(fillMaxWidth, horizontalArrangement = SpaceBetween)`; label — `bodyMedium` + `onSurfaceVariant`; value — `bodyMedium` (цвет наследуется, т.е. onSurface).

2) `Spacer(24.dp)` (`:223`)

3) **Индикатор статуса** `StatusIndicator(state, isThisServerActive, elapsedSeconds)` (`:225-229, 349-382`)
- `currentState = if (isThisServerActive) state else DISCONNECTED` (`:355`) — на экране всегда одно из четырёх состояний.
- `Column(horizontalAlignment = CenterHorizontally)`; внутри `Row(verticalAlignment = CenterVertically)`.
- При `CONNECTED`: `PulseDot(color = color, pulsing = true)` + `Spacer(8.dp)` перед текстом (`:364-367`).
- Текст `headlineSmall`, цвет по состоянию (`:356-361,368-372`):

| состояние | текст (strings.xml) | цвет |
|---|---|---|
| `CONNECTED` | «Подключено» (`connected`, `:107`) | `colorScheme.primary` |
| `CONNECTING` | «Подключение…» (`connecting`, `:109`, символ U+2026) | `colorScheme.tertiary` |
| `ERROR` | «Ошибка» (`state_error`, `:110`) | `colorScheme.error` |
| `DISCONNECTED` | «Отключено» (`disconnected`, `:108`) | `colorScheme.onSurfaceVariant` |

- Только при `CONNECTED`: второй `Text(formatDuration(elapsedSeconds))`, `bodyLarge`, `onSurfaceVariant` (`:374-380`).

4) `Spacer(24.dp)` (`:231`)

5) **Главная кнопка** (`:233-261`)
- Если `isConnected || isConnecting`: `Button(onClick = disconnect(), fillMaxWidth, heightIn(min = 56.dp), colors.containerColor = colorScheme.error)`.
  - при `isConnecting`: `CircularProgressIndicator(size 20.dp, strokeWidth 2.dp, color = onError)` + `Spacer(10.dp)` (`:243-250`).
  - текст «Отключить» (`disconnect`, `strings.xml:112`), стиль `titleMedium`.
- Иначе `GradientButton(text = stringResource(R.string.connect), onClick = { connect() })` — «Подключить» (`strings.xml:111`). Спецификация `GradientButton` (`StarfieldBackground.kt:239-292`): `fillMaxWidth`, `heightIn(min = 56.dp)`, `RoundedCornerShape(28.dp)`, тень `elevation = 10.dp` с `ambientColor/spotColor = primary`, `alpha = 0.55` при `enabled = false`, brush `linearGradient(primary → tertiary)`, текст `onPrimary` / `titleMedium`.

6) **Карточка трафика** — только при `isConnected` (`:263-295`): `Spacer(16.dp)`, затем `Card(fillMaxWidth, cardShape, containerColor = Transparent)` с теми же двумя слоями (`surface` + `panelBrush`); внутри `Row(fillMaxWidth.padding(16.dp), horizontalArrangement = SpaceEvenly)`:
- `TrafficItem(icon = Icon(Icons.Default.CloudUpload), label = "Отправлено", value = formatBytes(upload))`
- `TrafficItem(icon = Icon(Icons.Default.CloudDownload), label = "Получено", value = formatBytes(download))`
- `TrafficItem` (`:384-403`): `Column(CenterHorizontally)` → icon (M3 24 dp, тинт по умолчанию) → `Spacer(4.dp)` → значение `titleMedium` → подпись `bodySmall` цветом `onSurfaceVariant`.
- Тексты: «Отправлено» (`upload`, `strings.xml:113`), «Получено» (`download`, `:114`). Иконки с `contentDescription = null`.
- Значения — **накопительные** счётчики сервиса с момента старта туннеля: `ProxyService.kt:820-848` (дельты ядра суммируются: `totalUp += up`, `totalDown += down`), запись в `RuntimeStatus.upload/download` раз в 1000 мс (`delay(1_000)`, `:908`). Скорости `speedUpBps`/`speedDownBps` (`:886-887`) в `RuntimeStatus` не публикуются и на экране не показываются.

7) **Карточка ошибки** — только при `hasError` (`:297-325`): `Spacer(16.dp)`, `Card(fillMaxWidth, colors.containerColor = colorScheme.errorContainer)` (shape по дефолту `CardDefaults`, 12 dp), внутри `Column(padding(16.dp))`:
1. «Ошибка подключения» (`connection_error`, `strings.xml:187`) — `titleSmall`, `onErrorContainer`.
2. `Spacer(4.dp)`.
3. Текст ошибки `error ?: stringResource(R.string.error_unknown)` → «Неизвестная ошибка» (`:188`), цвет `onErrorContainer`, стиль по умолчанию (bodyLarge).
4. `Spacer(8.dp)`.
5. `Button(onClick = { connect() }, modifier = Modifier.align(Alignment.End))` с текстом «Повторить» (`retry`, `:190`) — по правому краю, размер по контенту.

### 2.3 Действия

- **connect()** (`:96-104`): `VpnService.prepare(context)`; если Intent != null → `vpnPermissionLauncher.launch(prepareIntent)`, иначе сразу `startProxy()`.
- **Результат разрешения VPN** (`:81-94`): `RESULT_OK` → `startProxy()`; иначе `Toast.makeText(context, R.string.error_vpn_permission, LENGTH_LONG).show()` = «Разрешение VPN не выдано» (`strings.xml:189`). При отказе состояние не меняется.
- **startProxy()** (`:69-79`): если `server == null` — только `AppLog.w(TAG, "[UI] startProxy: сервер не загружен")`; иначе `ContextCompat.startForegroundService(context, Intent(context, ProxyService::class.java).setAction(ProxyService.ACTION_START).putExtra(ProxyService.EXTRA_SERVER_ID, target.id))`.
- **disconnect()** (`:106-111`): `context.startService(Intent(...).setAction(ProxyService.ACTION_STOP))` — обычный `startService`, не foreground.
- Константы сервиса (`ProxyService.kt:1173-1177`): `ACTION_START = "com.xrayclient.app.action.START"`, `ACTION_STOP = "...STOP"`, `ACTION_RECONNECT`, `ACTION_PING`, `EXTRA_SERVER_ID = "server_id"`.

### 2.4 Таймер и форматирование

- Таймер (`:118-128`): при `state == CONNECTED && activeServerId == serverId` → `elapsedSeconds = 0` и цикл `delay(1000); elapsedSeconds += 1`; иначе `elapsedSeconds = 0`. При уходе из CONNECTED счётчик сбрасывается и скрывается.
- `formatBytes(bytes: Long)` (`:405-415`): `< 1024` → `"$bytes B"`; иначе деление на 1024 по единицам `KB`, `MB`, `GB`, `TB`; `String.format(Locale.getDefault(), "%.1f %s", value, units[index])` (одна цифра после точки, локальная запятая в ru).
- `formatDuration(seconds: Long)` (`:417-426`): при `hours > 0` → `"%02d:%02d:%02d"`, иначе `"%02d:%02d"` (например `00:07`, `01:02:03`).

### 2.5 Матрица состояний (по коду)

| состояние | статус | кнопка | трафик | ошибка |
|---|---|---|---|---|
| `DISCONNECTED` (или чужой сервер) | «Отключено» / `onSurfaceVariant` | `GradientButton` «Подключить» | нет | нет |
| `CONNECTING` | «Подключение…» / `tertiary` | красная `Button` «Отключить» + спиннер 20 dp | нет | нет |
| `CONNECTED` | «Подключено» / `primary` + пульс-точка + таймер | красная `Button` «Отключить» | есть | нет |
| `ERROR` | «Ошибка» / `error` | `GradientButton` «Подключить» | нет | карточка `errorContainer` + «Повторить» |

---

## 3. Звёздный фон (`ui/components/StarfieldBackground.kt`)

### 3.1 Модель (`:52-59`)

`Star(dirX, dirY, z, phase, twinkle, size)` — все величины предвычислены, `draw()` не аллоцирует (комментарий `:48-51`).

### 3.2 Генерация (`:77-91`)

- Сид фиксированный: `Random(42)` → картинка детерминирована между запусками.
- `starCount: Int = 130` (`:74`; в KDoc 100..150).
- `angle = random.nextFloat() * 2π`; `dirX = cos(angle)`, `dirY = sin(angle)`.
- `z = random.nextFloat()` (0..1).
- `phase = random.nextFloat() * 2π`.
- `twinkle = 1.5f + random.nextFloat() * 2.5f` (1.5..4.0).
- `size = 0.6f + random.nextFloat() * 1.8f` dp (0.6..2.4).

### 3.3 Анимация (`:93-99`)

`rememberInfiniteTransition`; `progress: 0f → 1f`, `tween(durationMillis = 8000, easing = LinearEasing)`, бесконечно (цикл полёта 8 с).

### 3.4 Отрисовка (`:101-126`)

- Первый слой: `drawRect(brush = bgBrush)`.
- Центр `(w/2, h/2)`; `maxRadius = max(w, h) * 0.55f`.
- `travel = (z + progress) % 1f`; `eased = travel * travel` (квадратичный разгон от центра).
- `x = cx + dirX * eased * maxRadius`; `y = cy + dirY * eased * maxRadius`.
- Мерцание: `twinkleFactor = 0.55f + 0.45f * sin(phase + progress * 6.2831855f * twinkle)` (0.10..1.00).
- `alpha = (0.12f + 0.88f * eased) * mutedFactor * twinkleFactor`; при `alpha <= 0.02f` звезда пропускается; итог `coerceIn(0f, 0.95f)`.
- `radius = star.size * density * (0.35f + eased * 1.4f)` (0.35×..1.75× базового, px через density).
- `mutedFactor = if (muted) 0.45f else 1f`.

### 3.5 `XrayBackground` (`:136-191`)

Признак тёмной темы: `isDark = scheme.surface.luminance() < 0.5f` (`:141`) — не флаг `isDark` темы, а расчёт по яркости surface. Градиент по `LocalBackgroundStyle`, всегда `Brush.verticalGradient` (`:143-173`):

| стиль | стопы |
|---|---|
| `Custom` | `background@0.15`, `surface@0.05`, `background@0.35` |
| `Accent` | `primary@0.55` (тёмная) / `primary@0.25` (светлая), `background@0.70`, `tertiary@0.40` / `tertiary@0.20` |
| `Default`, тёмная | `background`, `primary@0.12`, `background` |
| `Default`, светлая | `surface`, `primary@0.18`, `surface` |

Слои (`:175-190`):
1. `StarfieldBackground(bgBrush = gradient, starColor = if (isDark) Color.White else scheme.primary, muted = !isDark, Modifier.fillMaxSize())`.
2. Если `isDark && style !is Custom` → `Box(fillMaxSize).background(Color.Black.copy(alpha = 0.12f))` (вуаль 12 %).
3. `content()` — последним слоем.

---

## 4. Общие компоненты экрана

### 4.1 `GradientTitle` (`StarfieldBackground.kt:219-237`)

- Brush: `linearGradient(readableOn(primary, background, onBackground) → readableOn(tertiary, background, onBackground))`.
- `Text(maxLines = 1, overflow = TextOverflow.Ellipsis, style = titleLarge.copy(brush = brush))`.
- Подмешивание (`:193-216`): `contrastRatio(a,b) = (max(lum)+0.05)/(min(lum)+0.05)` (WCAG 1..21). `readableOn`: если контраст `>= 3f` — вернуть цвет как есть; иначе `lerp(color, onBackground, step)` с `step` от `0.2f` до `0.9f` шагом `0.15f` до контраста 3.0.

### 4.2 `GradientButton` (`:239-292`)

См. §2.2(5). Дополнительно: `loading = true` → `CircularProgressIndicator(20.dp, strokeWidth 2.dp, onPrimary)` + `Spacer(12.dp)`; `icon` → `Icon(20.dp, tint onPrimary)` + `Spacer(10.dp)`; клик отключён при `enabled == false || loading == true`.

### 4.3 `GradientFab` (`:294-320`)

`size(56.dp)`, `shadow(elevation 8.dp, CircleShape, ambient/spot = primary)`, `clip(CircleShape)`, brush `primary → tertiary`, иконка `onPrimary`. На экране подключения не используется (только FAB списка: `ServerListScreen.kt:939-948`).

### 4.4 `PulseDot` (`:322-345`)

`size(10.dp)`, `CircleShape`, фон `color.copy(alpha = alpha)`. При `pulsing = true`: `rememberInfiniteTransition("statusPulse")`, `animateFloat(0.35f → 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse))`; при `false` — `alpha = 1f`.

---

## 5. Темы и палитры

### 5.1 Модель (`ui/theme/Themes.kt:5-23`)

`data class XrayTheme(name, primary, secondary, tertiary, background, surface, onPrimary, onSecondary, onBackground, onSurface, error = Color(0xFFB3261E), isDark = false, primaryContainer = primary, onPrimaryContainer = onPrimary, surfaceVariant = surface, onSurfaceVariant = onBackground, outline = onSurface.copy(alpha = 0.55f))`.

Ни одна тема не переопределяет `error` (греп `error =` по файлу пуст) → у всех `error = #B3261E`.

### 5.2 Список тем (`ThemeManager.kt:9-34`) — порядок важен, первая тема = дефолт

| # | name (RU) | primary | secondary | tertiary | background | surface | onPrimary | onBackground | isDark |
|---|---|---|---|---|---|---|---|---|---|
| 1 | «Фиолетовый» | `#6750A4` | `#625B71` | `#7D5260` | `#FFFBFE` | `#FFFBFE` | White | `#1C1B1F` | false |
| 2 | «Океан» | `#006874` | `#37677F` | `#47658F` | `#F5FDFF` | `#F5FDFF` | White | `#001F29` | false |
| 3 | «Лес» | `#2E7D32` | `#386A4F` | `#4A6B3C` | `#F5FBF5` | `#F5FBF5` | White | `#0A1F0A` | false |
| 4 | «Закат» | `#BF360C` | `#8C4B32` | `#9C5A3E` | `#FFF8F5` | `#FFF8F5` | White | `#2B0E04` | false |
| 5 | «Полночь» | `#D0BCFF` | `#CCC2DC` | `#EFB8C8` | `#141218` | `#1C1B1F` | `#381E72` | `#E6E1E5` | **true** |
| 6 | «Кибер» | `#00E5FF` | `#7C4DFF` | `#FF4081` | `#0D0D1A` | `#1A1A2E` | `#003847` | `#E0E0E0` | **true** |
| 7 | «Пустыня» | `#D4A574` | `#8B6914` | `#C08A5A` | `#FFFAF0` | `#FFFAF0` | `#3E2723` | `#2C1810` | false |
| 8 | «Арктика» | `#4FC3F7` | `#81D4FA` | `#B3E5FC` | `#F0FAFF` | `#F0FAFF` | `#002B36` | `#0A1929` | false |
| 9 | «Роза» | `#AD1457` | `#880E4F` | `#C2185B` | `#FFF0F5` | `#FFF0F5` | White | `#2D0A1A` | false |
| 10 | «Уголь» | `#FF6F00` | `#E65100` | `#FF8F00` | `#1A1A1A` | `#242424` | `#000000` | `#E0E0E0` | **true** |
| 11 | «Лаванда» | `#7E57C2` | `#5E35B1` | `#AA00FF` | `#F8F0FF` | `#F8F0FF` | White | `#1A0A2E` | false |
| 12 | «Терракота» | `#8D4A32` | `#77574E` | `#6C5D2F` | `#FFF8F6` | `#FFF8F6` | White | `#201A18` | false |
| 13 | «Изумруд» | `#006B5B` | `#4A635D` | `#426277` | `#F4FBF7` | `#F4FBF7` | White | `#161D1B` | false |
| 14 | «Сакура» | `#984061` | `#74565F` | `#7C5635` | `#FFF8F8` | `#FFF8F8` | White | `#22191C` | false |
| 15 | «Графит» | `#B9C2CF` | `#BFC7D5` | `#9EC6E0` | `#101418` | `#181C20` | `#24303D` | `#E1E5EA` | **true** |
| 16 | «Медь» | `#B05A35` | `#8A5340` | `#6F5B2E` | `#FFF8F5` | `#FFF8F5` | White | `#221A16` | false |
| 17 | «Морская волна» | `#00696E` | `#4A6365` | `#4F5F7D` | `#F4FBFB` | `#F4FBFB` | White | `#161D1E` | false |
| 18 | «Мандарин» | `#8B4F00` | `#735A3E` | `#59633A` | `#FFF8F3` | `#FFF8F3` | White | `#1F1B16` | false |
| 19 | «Сталь» | `#3F5F7F` | `#535F70` | `#6B5778` | `#F8F9FF` | `#F8F9FF` | White | `#191C20` | false |
| 20 | «Кобальт» | `#254EDB` | `#5A5D72` | `#77536D` | `#F9F9FF` | `#F9F9FF` | White | `#1A1B21` | false |
| 21 | «Хаки» | `#5F6142` | `#5F6058` | `#3F6563` | `#F9FAEF` | `#F9FAEF` | White | `#1B1D16` | false |
| 22 | «Полярное сияние» | `#7EF0C5` | `#8ED4FF` | `#D8B4FF` | `#071318` | `#101C21` | `#00382A` | `#D9E4E8` | **true** |
| 23 | «Вишня» | `#9B1B3F` | `#74565D` | `#7B5634` | `#FFF8F8` | `#FFF8F8` | White | `#22191B` | false |
| 24 | «Туман» | `#56636B` | `#5A6068` | `#6A5D7C` | `#F7FAFC` | `#F7FAFC` | White | `#191C1E` | false |

Исключения по `onSecondary` (у остальных = White): «Полночь» `#332D41`, «Кибер» `#21005D`, «Уголь» `#FFFFFF`, «Графит» `#232C36`, «Полярное сияние» `#00344A`. `onSurface` везде равен `onBackground`.

Переопределённые контейнеры (13 тем; у остальных `primaryContainer = primary`, `onPrimaryContainer = onPrimary`, `surfaceVariant = surface`, `onSurfaceVariant = onBackground`, `outline = onSurface@0.55`):

| тема | primaryContainer | onPrimaryContainer | surfaceVariant | onSurfaceVariant | outline |
|---|---|---|---|---|---|
| Терракота | `#FFDBCF` | `#3A0B00` | `#F5DED8` | `#53433F` | `#85736E` |
| Изумруд | `#7EF8DF` | `#00201A` | `#DAE5E0` | `#3F4946` | `#6F7976` |
| Сакура | `#FFD9E2` | `#3E001D` | `#F2DDE1` | `#514347` | `#837377` |
| Графит | `#3A4553` | `#D5E0EE` | `#2A3138` | `#BFC7CF` | `#89929B` |
| Медь | `#FFDBCD` | `#3A0B00` | `#F5DED6` | `#53433C` | `#85736B` |
| Морская волна | `#6FF6FE` | `#002022` | `#DAE4E5` | `#3F4849` | `#6F797A` |
| Мандарин | `#FFDCBE` | `#2C1600` | `#F1E0CF` | `#51453A` | `#837468` |
| Сталь | `#D2E4FF` | `#001D34` | `#DDE3EA` | `#41474D` | `#72787E` |
| Кобальт | `#DCE1FF` | `#001454` | `#E2E1EC` | `#45464F` | `#767680` |
| Хаки | `#E4E6BF` | `#1B1D05` | `#E3E4D5` | `#46483C` | `#76786A` |
| Полярное сияние | `#00513E` | `#9BFDD4` | `#243238` | `#BECBD1` | `#88959B` |
| Вишня | `#FFD9DF` | `#3F0016` | `#F2DDE0` | `#514346` | `#837376` |
| Туман | `#D9E6EF` | `#111E26` | `#DDE3E8` | `#41474B` | `#71787C` |

Русские имена — `strings.xml:27-50` (`theme_purple` … `theme_fog`), маппинг `ThemeManager.displayNameRes(name)` (`ThemeManager.kt:44-69`), для неизвестной темы `null` → показывается `name` как есть.

### 5.3 Переключение тем

- Выбор: `SettingsScreen` → диалог `ThemePickerDialog` (`SettingsScreen.kt:1606-1640`): `AlertDialog`, title «Выбор темы» (`theme_selection`), тело — `LazyVerticalGrid(GridCells.Fixed(2), fillMaxWidth, heightIn(max = 420.dp), h/v spacing 8.dp)`, confirmButton — `TextButton` «Отмена».
- Карточка темы (`:1642-1673`): `Card` `RoundedCornerShape(12.dp)`, фон `theme.primaryContainer`, при выбранной — `BorderStroke(2.dp, colorScheme.primary)`; `Row(padding(h 10.dp, v 12.dp))`: кружок `18.dp` цветом `theme.primary`, `Spacer(8.dp)`, текст `bodyMedium` цветом `theme.onPrimaryContainer`, `maxLines = 2`.
- Применение: `onThemeSelected(name)` → `MainActivity` `:134-137`: `themeName = name` + `saveTheme(name)` → `XrayClientTheme(themeName, darkTheme = darkMode, ...)`. Ключ хранения `"theme"` (`DataStoreManager.kt:41`), дефолт `DEFAULT_THEME = "Фиолетовый"` (`:104`). `ThemeManager.THEME_KEY = "theme_name"` (`ThemeManager.kt:7`) нигде не используется.

### 5.4 Маппинг в Material3 (`Theme.kt:60-109`)

- `dark = darkTheme || theme.isDark` (`:120`) — тёмная тема принудительно включает dark.
- `dark && theme.isDark` → `darkColorScheme(primary, onPrimary, primaryContainer, onPrimaryContainer, secondary, onSecondary, tertiary, background, onBackground, surface, onSurface, surfaceVariant, onSurfaceVariant, outline, error)` (`:62-79`). Не передаются `secondaryContainer`, `tertiaryContainer`, `errorContainer`, `surfaceContainer*` — остаются дефолтами `darkColorScheme()` Material3 (material3 1.3.0, BOM `2024.09.00`; `build.gradle.kts:70,73`).
- `dark && !theme.isDark` → `darkColorScheme(primary, secondary, tertiary, error)` (`:80-89`), комментарий: «Светлая тема при включённом тёмном режиме: тёмные поверхности M3, акценты — из выбранной темы.» `onPrimary`/`onBackground` тут не берутся из темы (дефолты M3) — это влияет на контраст акцентных кнопок.
- `!dark` → `lightColorScheme(...)` с тем же набором параметров (`:91-107`).

Пользовательский цвет шрифта (`Theme.kt:121-132`): при `textColor != null` → `base.copy(onBackground = textColor, onSurface = textColor, onSurfaceVariant = textColor.copy(alpha = 0.78f))` (фон не трогается).

`LocalDefaultTextColor` (`:58,134`) = `theme.toColorScheme(dark).onBackground` — «чистый» дефолтный цвет без оверрайда.

### 5.5 Фон: `BackgroundStyle` (`Theme.kt:36-56`)

`sealed interface BackgroundStyle { Default; Accent; data class Custom(uri: String, dim: Float = 0.45f, blur: Boolean = false) }`.
`backgroundStyleOf(mode, uri, dim, blur)`: `"accent" → Accent`; `"custom" → Custom(uri, dim, blur)` только при непустом uri, иначе `Default`; иначе `Default`. Дефолты DataStore: mode `"default"`, uri `""`, dim `0.45f` (кламп `0f..0.8f`, `DataStoreManager.kt:253-264`), blur `false`.

Картинка (`:170-197`): `BackgroundImage(uri, blur, maxSize = 1920)` декодирует через `BitmapFactory` с `inSampleSize` (пока `width/(sample*2) >= maxSize || height/(sample*2) >= maxSize`, `:199-212`), `ContentScale.Crop`; `blur` — `Modifier.blur(18.dp)` только при `SDK_INT >= 31`. Вуаль — `Color.Black.copy(alpha = custom.dim.coerceIn(0f, 0.8f))` (`:155-159`).

Структура дерева темы (`:139-164`): `Box(fillMaxSize).background(colorScheme.background)` → `Box(fillMaxSize)` с картинкой/вуалью → `content()`; комментарий: структура постоянна, чтобы смена фона не пересоздавала навигацию.

---

## 6. Типографика

- Кастомной типографики нет: `MaterialTheme(colorScheme = scheme, typography = Typography())` (`Theme.kt:135-138`) — дефолтная шкала Material3 (Roboto).
- Масштаб шрифта — множитель `fontScale` поверх системного (`MainActivity.kt:107-113`), диапазон `0.85..1.35`, дефолт `1f` (`DataStoreManager.kt:266-277`).

| стиль | где | M3 размер / line height / weight |
|---|---|---|
| `headlineSmall` | статус (`ConnectionScreen.kt:370`) | 24 sp / 32 sp / 400 |
| `titleLarge` | `GradientTitle` в top bar (`StarfieldBackground.kt:235`) | 22 sp / 28 sp / 400 |
| `titleMedium` | текст главной кнопки, значения трафика (`ConnectionScreen.kt:253,395`); `GradientButton` `:288` | 16 sp / 24 sp / 500 / ls 0.15 sp |
| `titleSmall` | «Ошибка подключения» (`ConnectionScreen.kt:308`) | 14 sp / 20 sp / 500 / ls 0.1 sp |
| `bodyLarge` | таймер `:377`; «Сервер не найден» `:180`; текст ошибки (дефолт) | 16 sp / 24 sp / 400 / ls 0.5 sp |
| `bodyMedium` | `InfoRow` label и value `:339,344` | 14 sp / 20 sp / 400 / ls 0.25 sp |
| `bodySmall` | подписи «Отправлено»/«Получено» `:399` | 12 sp / 16 sp / 400 / ls 0.4 sp |

Формы: `MaterialTheme.shapes.medium` = 12 dp (дефолт M3 `Shapes`) — все карточки; `GradientButton` — `RoundedCornerShape(28.dp)`; `ThemeCard` — `RoundedCornerShape(12.dp)`; `GradientFab`/`PulseDot` — `CircleShape`. Кастомного `Shapes` объекта в проекте нет.

---

## 7. Android-специфика (нет прямого аналога в Windows) и её смысл

| механизм | где | смысл |
|---|---|---|
| `VpnService.prepare(context)` + `ActivityResultContracts.StartActivityForResult` | `ConnectionScreen.kt:81-104` | Системный диалог согласия на VPN-сессию; `prepare` вернул `null` — разрешение уже есть. На Windows аналога нет: локальный прокси/TUN не требует системного диалога (кроме UAC при установке драйвера). |
| `ContextCompat.startForegroundService` + `BIND_VPN_SERVICE` + `foregroundServiceType="specialUse"` | `ConnectionScreen.kt:75-78`, `AndroidManifest.xml:63-74` | Туннель живёт в foreground-сервисе: уведомление в шторке, процесс не убивается, состояние общее через `RuntimeStatus`. На Windows — фоновый процесс/служба, возможно tray-иконка. |
| Плитка быстрых настроек + `TileService.requestListeningState` в `onCreate` | `MainActivity.kt:71-79`, `AndroidManifest.xml:85-94` | Кнопка в шторке Android для вкл/выкл туннеля; принудительный ре-бинд после ребута/обновления (комментарий `:71-73`). Аналог — tray-меню/горячая клавиша. |
| `BootReceiver` | `AndroidManifest.xml:76-82` | Автозапуск после перезагрузки (`RECEIVE_BOOT_COMPLETED`). На Windows — Startup/Планировщик задач. |
| `POST_NOTIFICATIONS` (SDK >= 33), request code `1001` | `MainActivity.kt:215-221,225` | Без него не показать уведомление foreground-сервиса и его действия «Подключить»/«Отключить» (`ProxyService.kt:1021-1027`). |
| `preferredRefreshRate = maxRate` | `MainActivity.kt:201-213` | Просьба отдать максимальную частоту панели (120/144/165 Гц). На Windows — VSync монитора, управлять не нужно. |
| Камера QR (`CAMERA`, `hardware.camera required=false`, маршрут `qr-scanner`) | `AndroidManifest.xml:11,15`, `MainActivity.kt:334-338` | Сканирование QR для импорта подписки. На Windows — буфер обмена/файл/веб-камера. |
| `REQUEST_INSTALL_PACKAGES` + `UpdateManager.installDownloaded` + `EXTRA_INSTALL_PATH` | `AndroidManifest.xml:13`, `MainActivity.kt:169-175` | Самообновление APK из уведомления. На Windows — другой механизм (MSI/portable zip). |
| content:// URI для фона + `FileProvider` | `Theme.kt:170-212`, `AndroidManifest.xml:96-104` | Доступ к выбранной картинке через SAF. На Windows — путь к файлу. |
| `Uri.encode(pendingUrl)` + deep links `vless://` и т.п. | `MainActivity.kt:255`, `AndroidManifest.xml:45-54` | Открытие конфигурации по ссылке из браузера. На Windows — регистрация протокола в реестре. |
| `Toast` | `ConnectionScreen.kt:88-92` | Системное всплывающее сообщение «Разрешение VPN не выдано»; на десктопе — inline-ошибка/снекбар. |

---

## 8. Критично для десктопного паритета (вывод из фактов)

1. Порядок и содержимое: info-карточка (3 строки, 8 dp между строками, padding 20 dp) → 24 dp → статус → 24 dp → кнопка 56 dp → 16 dp → трафик (только CONNECTED) → 16 dp → ошибка (только ERROR).
2. «Подключить» — градиент `primary → tertiary`, радиус 28 dp, min-height 56 dp, тень 10 dp; «Отключить» — плоская `error`-кнопка тем же min-height 56 dp со спиннером 20 dp при CONNECTING.
3. Статус всегда один из четырёх и всегда с фиксированным цветом роли (primary/tertiary/error/onSurfaceVariant), плюс пульс-точка 10 dp (0.35→1.0 alpha, 900 мс, reverse) только в CONNECTED.
4. Таймер `00:07` / `01:02:03` тикает ровно 1 с и сбрасывается при любом уходе из CONNECTED; трафик накопительный, формат `%.1f KB/MB/GB/TB`, локаль системы.
5. Фон обязателен: вертикальный градиент по стилю + 130 звёзд с сидом 42, полёт 8 с от центра, `eased = t²`, `maxRadius = 0.55·max(w,h)`, чёрная вуаль 12 % в тёмной теме.
6. 24 темы заданы таблицей HEX, дефолт «Фиолетовый»; в тёмном режиме светлая тема получает только акценты (M3-поверхности), а `isDark`-темы всегда тёмные независимо от переключателя.
7. Кастомный цвет текста меняет только `onBackground`/`onSurface`/`onSurfaceVariant@0.78`, фон не меняется; шрифт масштабируется множителем 0.85–1.35.
