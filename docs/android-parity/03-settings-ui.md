# 03 — Настройки, туннель, журналы, фон, разработчик, помощник (Android → desktop parity)

Источник: только чтение `C:\X-BAR\app\src\main\`. Ничего в `C:\X-BAR` не менялось.
Файлы и их реальные размеры (важнее заявленных в задаче):
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\SettingsScreen.kt` — **1692** строки (не 1633).
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\TunnelScreens.kt` — 808.
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\PingScreen.kt` — 228 (экран «Пинг» открывается из настроек; в списке задачи его не было, но без него раздел неполон).
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\LogsScreen.kt` — 341.
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\BackgroundScreen.kt` — 256.
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\DevScreen.kt` — 624.
- `C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\AssistantScreen.kt` — 602.
- `C:\X-BAR\app\src\main\res\values\strings.xml` — 570.
- Значения по умолчанию — из `C:\X-BAR\app\src\main\java\com\xrayclient\app\data\DataStoreManager.kt` (единственный источник правды для «по умолчанию»).

Сокращения ссылок: **S:** = SettingsScreen.kt, **T:** = TunnelScreens.kt, **P:** = PingScreen.kt, **L:** = LogsScreen.kt, **B:** = BackgroundScreen.kt, **D:** = DevScreen.kt, **A:** = AssistantScreen.kt, **DS:** = DataStoreManager.kt, **strings:** = strings.xml. Число после двоеточия — строка.

---

## 1. Экран «Настройки» — оболочка (S:134–184, S:186–249, S:478–503)

`SettingsScreen(navController, darkMode, onDarkModeChange, themeName, onThemeSelected, background, onBackgroundChange, fontScale, onFontScaleChange, textColor, onTextColorChange, menuTextColor, onMenuTextColorChange)` (S:135–149).

Навигация внутри экрана, без NavController: `var screen by remember { mutableStateOf<TunnelScreen?>(null) }` (S:150). Если `screen != null` — рендерится вложенный экран, иначе `SettingsContent`; `back = { screen = null }` (S:153).

`private enum class TunnelScreen { INBOUNDS, VPN, MUX, PER_APP, ROUTING, PING, BACKGROUND }` (S:75) — 7 вложенных экранов.

Оболочка: `XrayBackground { Scaffold(containerColor = Color.Transparent, topBar = TopAppBar(containerColor = Color.Transparent)) }` (S:478–494).
- Title: `GradientTitle(stringResource(R.string.settings_title))` → «Настройки».
- Navigation icon: `Icons.Default.ArrowBack`, `contentDescription = R.string.back` → «Назад», клик = `navController.popBackStack()` (S:486–491).
- Контент: `Column(fillMaxSize, verticalScroll(rememberScrollState()), padding(16.dp), verticalArrangement = spacedBy(12.dp))` (S:496–503).

**Секции свёрнуты по умолчанию**: `expandedSections = setOf<String>()` (S:257). Заголовок секции — кликабельная строка: `clip(RoundedCornerShape(12.dp))`, `padding(horizontal = 4.dp, vertical = 10.dp)`, текст `titleSmall` с `fontSize × 2` и `lineHeight × 2` (S:266–289); иконка справа — `ExpandLess` если раскрыта, иначе `ExpandMore`; контент рендерится только при раскрытии, **без анимации** (S:290–294, комментарий в коде: «Раскрываем без expand/shrink-анимации: при ней старые строки остаются в слое и "наползают" на новые»).
Артефакт: `toggleSection("app")` дополнительно добавляет в набор ключи `"interface"` и `"notification"` (S:258–263), но таких `Section`-ключей нет — мёртвая ветка.

**Порядок секций сверху вниз** (ключ → заголовок):
1. `"app"` → «Настройки приложения» (S:504)
2. `"subs"` → «Подписки» (S:695)
3. `"ping"` → «Проверка пинга» (S:896)
4. `"tunnel"` → «Настройки туннеля» (S:963)
5. `"assistant"` → «Помощник» (S:1077)
6. `"about"` → «О приложении» (S:1101) — внутри ещё три псевдозаголовка: «Обновление», «Сброс», «Логи».

---

## 2. Секция «Настройки приложения» (S:504–693)

### 2.1 Подзаголовок «Интерфейс» (S:505) — карточка S:506–579

1. **Тёмная тема** — Switch, заголовок «Тёмная тема», подпись «Тёмное оформление интерфейса» (S:507–512). Состояние приходит извне (`darkMode`), клик → `onDarkModeChange`.
2. **Divider** (S:513).
3. **Выбор темы** — кликабельна вся строка (`showThemeDialog = true`), `padding(16.dp)`; слева `Icons.Default.Palette` (contentDescription = null), отступ 12.dp; колонка: «Выбор темы» (`bodyLarge`) + текущая тема (`bodySmall`, `onSurfaceVariant`), имя через `ThemeManager.displayNameRes(themeName)` (S:514–535).
4. **Divider** (S:536).
5. **Размер шрифта** — текст «Размер шрифта» (`bodyLarge`), 8.dp, `FlowRow(8.dp/8.dp)` из 4 `FilterChip` (S:537–560):

   | значение | подпись |
   |---|---|
   | 0.9f | «Мелкий» |
   | 1f | «Обычный» |
   | 1.15f | «Крупный» |
   | 1.3f | «Очень крупный» |

   Выбранный чип: `abs(fontScale - scale) < 0.01f`. Клик → `onFontScaleChange(scale)`.
6. **Divider** → **TextColorSelector** «Цвет шрифта на главной странице» (S:562–566).
7. **Divider** → **TextColorSelector** «Цвет шрифта в меню» (S:568–572).
8. **Divider** → строка-переход **«Фон»** с подписью текущего режима: «Своя картинка» / «Акцентные цвета» / «Градиент темы» (`backgroundLabel`, S:574–578, S:1676–1681). Клик → `TunnelScreen.BACKGROUND`.

**TextColorSelector** (S:80–118): `Column(padding 16.dp)`, заголовок `bodyLarge`, 8.dp, `FlowRow(8.dp/8.dp)` из `FilterChip`; в чипе при не-null цвете — кружок `.size(12.dp)`, `CircleShape`, `background(Color(argb))`, отступ 6.dp, затем подпись. Пресеты (S:122–132):

| подпись | ARGB |
|---|---|
| «Как в теме» | `null` (цвет из темы) |
| «Белый» | `0xFFFFFFFF` |
| «Чёрный» | `0xFF121212` |
| «Серый» | `0xFFBDBDBD` |
| «Лиловый» | `0xFFB39DDB` |
| «Голубой» | `0xFF90CAF9` |
| «Зелёный» | `0xFFA5D6A7` |
| «Янтарный» | `0xFFFFCC80` |
| «Розовый» | `0xFFF48FB1` |

### 2.2 Подзаголовок «Уведомление» (S:583) — карточка S:584–634

Пять `SettingsSwitchRow` через `Divider`. Все по умолчанию `false` (DS:160–166, DS:181–193). Ключ — строка в `saveNotificationLine(key, checked)` (DS:168–179).

| # | S: | подпись | пояснение | ключ | дефолт |
|---|---|---|---|---|---|
| 1 | 585 | «Название подключения» | «Отдельная строка с именем группы» | `connection` | false |
| 2 | 595 | «Скорость» | «Текущая скорость приёма и передачи» | `speed` | false |
| 3 | 605 | «Переданные данные» | «Сколько всего отправлено и получено» | `traffic` | false |
| 4 | 615 | «Длительность подключения» | «Время с момента подключения» | `duration` | false |
| 5 | 625 | «Выходной IP» | «Показывать внешний адрес в уведомлении» | `ip` | false |

Замечание для порта: комментарий в DS:159 говорит «По умолчанию — все», код даёт все `false`.

### 2.3 Подзаголовок «Поведение» (S:636) — карточка S:637–667

| # | S: | подпись | пояснение | дефолт |
|---|---|---|---|---|
| 1 | 638 | «Автозапуск» | «Запускать прокси при загрузке устройства» | false (DS:140–145) |
| 2 | 648 | «Сторожевой таймер» | «Переподключаться, если трафик перестал идти (30 секунд без движения)» | false (DS:153–157) |
| 3 | 658 | «Скрывать кнопку подключения» | «Оставить только строки подключений — подключение по нажатию на них» | false (DS:513) |

### 2.4 Подзаголовок «Резервная копия» (S:669) — карточка S:670–691

`Column(padding 16.dp, spacedBy 8.dp)`:
1. `OutlinedButton` на всю ширину — «Экспорт настроек и подписок» (S:677–682). `ActivityResultContracts.CreateDocument("application/json")`, имя по умолчанию **`barcom-backup.json`** (S:678). Затем `BackupManager.export(context)`, запись UTF-8, Toast «Экспортировано: %1$d провайдеров, %2$d узлов»; ошибка → «Не удалось экспортировать» (S:417–443).
2. `Divider` (S:683).
3. `OutlinedButton` — «Импорт из файла» (S:684–689), `OpenDocument()` с MIME `arrayOf("application/json")` (S:685). `BackupManager.import(context, text)` → Toast «Импортировано: %1$d провайдеров, %2$d узлов», затем `reloadSettings()`; ошибка → «Не удалось импортировать: %1$s» (S:445–476).

---

## 3. Секция «Подписки» (S:695–894)

### 3.1 Функции, переданные подпиской (S:696–753)
`val transmittedKeys = Features.ORDER.filter { key -> providers.any { it.featureTransmitted(key) } }` (S:698–700). Для каждой: слева заголовок + **жёстко** подпись «передано подпиской» (`feature_transmitted`, S:725); справа `Switch` = `providers.any { it.isFeatureEnabled(key) }` (S:711, S:730–751).

| ключ | подпись |
|---|---|
| `Features.AUTO_UPDATE` | «Автообновление подписки» |
| `Features.NODE_LIST` | «Показывать список узлов» |
| `Features.PROVIDER_LIST` | «Показывать провайдеров» |
| `Features.RULE_LIST` | «Показывать правила» |
| `Features.BANNER` | «Баннер провайдера» |
| `Features.UPDATE_BUTTON` | «Кнопка обновления» |

Прочие ключи дают `null` → строка пропускается (S:702–710). Переключение: по всем провайдерам с `featureTransmitted(key)` вызывается `enableFeature`/`disableFeature`, затем `reloadProviders()` (S:732–750).

### 3.2 Сортировка (S:757–799)
Приоритет подписки: `subSort = providers.firstNotNullOfOrNull { it.param(Managed.SUBSCRIPTIONS_SORT_TYPE)?.lowercase()?.takeIf { it == "alphabet" || it == "ping" || it == "without" } }` (S:758–762); `effectiveSort = subSort ?: sortType` (S:763). Заголовок «Сортировка» (`bodyLarge`). Если значение из подписки — строка «из подписки: %1$s» (`bodySmall`, `primary`) (S:769–775). Три `RadioButton`-строки, кликабельна вся строка:

| значение | подпись | дефолт |
|---|---|---|
| `without` | «Без сортировки» | да (`DEFAULT_SORT_TYPE`, DS:110) |
| `alphabet` | «По алфавиту» | |
| `ping` | «По пингу» | |

Сохранение — `saveSortType(type)` (S:342–348).

### 3.3 Тайминг автообновления (S:802–838)
Заголовок «Тайминг автообновления», радио-строки (значение — минуты):

| минуты | подпись | дефолт |
|---|---|---|
| 0 | «Из подписки» | да (DS:370–371) |
| 15 | «Каждые 15 минут» | |
| 60 | «Каждый час» | |
| 240 | «Каждые 4 часа» | |

Клик по строке или RadioButton → `saveAutoUpdateMinutes(minutes)`.

### 3.4 Сворачивать провайдеров (S:840–849)
Switch «Сворачивать провайдеров» / «Показывать провайдеров в списке свёрнутыми», дефолт **true** (DS:435–440).

### 3.5 Параметры подписки по категориям (S:851–893)
`applicable = Managed.ORDER.filter { key in Managed.APPLIED && providers.any { provider.param(key)?.let { paramIsBooleanLike(it) } == true } }` (S:851–855); `paramIsBooleanLike` = значение в наборе `{"0","1","true","false","on","off","yes","no"}` после `lowercase()` (S:1471–1473). Категории `Managed.Category.ORDER` **кроме CONNECTION** (S:856–857) выводятся как `SettingsSectionTitle` + карточка Switch-строк; заголовок — `Managed.labelRes(key)`, состояние = `providers.any { it.isParamEnabled(key) }`, переключение по всем провайдерам, у кого ключ есть в `params` (S:858–892).
Заголовки категорий — `categoryTitle(cat)` (S:1461–1469): «Соединение», «Пинг», «Интерфейс», «Подписки», «Прочее».

---

## 4. Секция «Проверка пинга» (S:896–961)

1. **Строка-переход «Пинг»** (S:910–919), подпись — `ping_summary` = **«%1$s · %2$s · %3$s с»** (method · viaProxy · timeout). Лейблы метода (S:898–904): «Через прокси (HEAD)» (дефолт), «Через прокси (GET)», «TCP», «ICMP», «Через активный туннель». Лейблы режима (S:905–909): «KeepAlive» при `keepalive`, иначе «Double» (дефолт `double`, DS:112). Таймаут дефолт **«5»** (DS:113). Клик → `TunnelScreen.PING`.
2. **Divider**, Switch «Пинг при открытии» / «Пинговать узлы при открытии списка серверов» — false (S:921–929, DS:447–452).
3. **Divider**, Switch «Пинг при запуске» / «Пинговать узлы при старте приложения» — false (S:931–939).
4. **Divider**, Switch «Пинг при включении» / «Пинговать узлы, когда туннель подключился» — false (S:941–949).
5. **Divider**, Switch «Пинг при обновлении подписки» / «Пинговать узлы после успешного обновления подписки» — false (S:951–959).

---

## 5. Секция «Настройки туннеля» (S:963–1075)

1. **«Маршрутизация»** / «Правила Proxy / Direct / Block» → `TunnelScreen.ROUTING` (S:970–974).
2. **Divider** (S:975).
3. **«Прокси для приложений»** — подпись зависит от режима (S:965–969, S:976–980): `off` → «Выкл · все приложения»; `on` → «Вкл · отмечено %1$d»; `bypass` → «Обход · отмечено %1$d».
4. **Divider** (S:981).
5. **«Использовать Mux»** — `SettingsSwitchRow` **обёрнут в `Box(clickable { onOpenTunnel(TunnelScreen.MUX) })`** (S:982–995): клик по строке открывает экран Mux, клик по Switch переключает. Подпись «TCP %1$s · XUDP %2$s · QUIC %3$s» (дефолты 8 / 8 / skip). Дефолт включён (DS:510).
6. **Divider**, Switch «Фрагментирование» / «Дробить TLS-хендшейк» — false (S:997–1005, DS:544).
7. **Divider**, **«Inbounds»** — подпись «SOCKS %1$s · HTTP %2$s», при выключенном HTTP подставляется «выкл» (S:1007–1015) → `TunnelScreen.INBOUNDS`.
8. **Divider**, **«Настройки VPN»** / «DNS, анализ пакетов, маршруты» → `TunnelScreen.VPN` (S:1017–1021).
9. **Divider**, Switch «Разрешить подключения из LAN» / «Другие устройства через этот телефон» — false (S:1023–1031, DS:565).

Далее — категория `CONNECTION`: заголовок «Соединение» + карточка Switch-строк (S:1033–1074), логика идентична п. 3.5.

---

## 6. Секция «Помощник» (S:1077–1098)

`Column(padding 16.dp, spacedBy 8.dp)`:
- `OutlinedButton` на всю ширину — **«Открыть помощника»**, клик = `navController.navigate("assistant")` (S:1085–1090);
- `Text` `bodySmall` `onSurfaceVariant`: «Анализ блокировок по правилам и офлайн-агент» (S:1091–1095).

---

## 7. Секция «О приложении» (S:1101–1385)

### 7.1 Блок реквизитов (S:1102–1172)
Кликабельная строка (`padding 16.dp`): слева `Icons.Default.Info` (cd = null), отступ 12.dp, колонка из 6 строк:
1. «X-BAR» (`app_name`, `bodyLarge`) — S:1120–1123
2. «Версия %1$s» (versionName) — S:1124–1128
3. «Xray %1$s» — версия ядра через `libv2ray.Libv2ray.checkVersionX()`, при отказе «неизвестно» (S:1129–1133, S:356–361)
4. `HWID: <id>` (при отсутствии — «…») — S:1134–1138; значение из `getOrCreateHwid()`
5. «Устройство: %1$s» (`Build.MODEL`) — S:1139–1143
6. «Android %1$s (API %2$d)» (`Build.VERSION.RELEASE`, `SDK_INT`) — S:1144–1152
Все четыре нижние строки — `bodySmall` `onSurfaceVariant`.

**Скрытый жест**: каждый клик `aboutClicks++`; при `aboutClicks >= DEV_TAPS_REQUIRED` (10) счётчик обнуляется, открывается диалог кода (S:1106–1113). `LaunchedEffect(aboutClicks)`: если > 0, через **3000 мс** счётчик обнуляется (S:250–255).

Далее `Divider` + две ссылки `AboutLinkRow` (текст `primary`, справа `Icons.Outlined.OpenInNew`, `padding(h16/v12)`, клик = `openUrl`) (S:1476–1501):
- «Проект на GitHub» → `https://github.com/Konstantine863/x-bar` (S:1156–1159)
- «Релизы и обновления» → `https://github.com/Konstantine863/x-bar/releases/latest` (S:1161–1164)
- Если `devMode && devMenuEnabled` — `Divider` + переход **«Для разработчика»** → `navController.navigate("dev")` (S:1165–1171).

### 7.2 Подзаголовок «Обновление» (S:1174) — карточка S:1178–1258
1. Статус (`bodyMedium`, `onSurface`) по `UpdateManager.Phase` (S:1180–1199): «Установлена версия %1$s» (IDLE), «Проверяю обновления…» (CHECKING), «Скачиваю обновление…» (DOWNLOADING), «Доступна версия %1$s» (READY без файла), «Версия %1$s скачана, готова к установке» (READY с файлом), «Обновлений нет» (UP_TO_DATE), «Ошибка: %1$s» (ERROR).
2. Если `busy`: 10.dp + `LinearProgressIndicator` (детерминированный при DOWNLOADING, иначе без значения) (S:1200–1210).
3. 12.dp, Row(8.dp): `Button` «Проверить» (disabled при `busy`) (S:1213–1219); при READY — второй `OutlinedButton`: «Скачать» (файла нет) либо «Установить» (S:1220–1237).
4. `Divider` + Switch «Автообновление» / «Проверять обновления при запуске (не чаще раза в 6 часов)» — из `UpdateManager.isAutoCheckEnabled(context)` (S:1240–1248).
5. `Divider` + Switch «Предзагрузка обновлений» / «Скачивать новую версию сразу после проверки» — `isPrefetchEnabled` (S:1249–1257).

### 7.3 Подзаголовок «Сброс» (S:1260) — карточка S:1261–1347
`Column(padding 16.dp)`:
1. `OutlinedButton` «Сбросить настройки» (S:1280–1286) → `confirmMode = "settings"`; 6.dp; подпись «Вернуть настройки по умолчанию, подписки останутся» (S:1287–1292).
2. 16.dp; `OutlinedButton` «Полный сброс» цветом `colorScheme.error` (S:1294–1301) → `confirmMode = "all"`; 6.dp; подпись «Удалить подписки и сбросить все настройки» (S:1302–1307).
3. `AlertDialog` при `confirmMode != null` (S:1309–1345): заголовок «Сбросить настройки приложения?» / «Полный сброс приложения?»; текст «Все настройки вернутся к заводским. Подписки и сохранённые подключения останутся.» / «Будут удалены все подписки и узлы, а настройки сброшены к заводским. Это действие необратимо.»; кнопки «Сбросить» / «Удалить всё» и «Отмена».
4. `runReset(keepSubscriptions)` (S:1266–1278): guard `resetting`, `factoryReset(keepSubscriptions)`, `stopService(ProxyService)`, затем `restartApp(context)` — перезапуск процесса: `getLaunchIntentForPackage` + `FLAG_ACTIVITY_CLEAR_TASK or FLAG_ACTIVITY_NEW_TASK` + `Process.killProcess(myPid())` (S:1687–1692). Android-специфика: на desktop — перезапуск окна/перечитывание состояния.

### 7.4 Подзаголовок «Логи» (S:1348) — карточка S:1349–1384
1. `OutlinedButton` «Логи в реальном времени» → `navController.navigate("logs")` (S:1351–1356).
2. 12.dp, «Путь к файлу лога» (`bodyLarge`), 4.dp, сам путь (`bodySmall`, `onSurfaceVariant`) — `AppLog.logFile(context).absolutePath` = `filesDir/logs/app.log` (S:1358–1367; AppLog.kt:52).
3. 12.dp, Row(8.dp): `Button` «Поделиться логом» и `OutlinedButton` «Очистить лог» (S:1369–1382). `shareLog()`: пустой/отсутствующий файл → Toast «Файл лога пуст»; иначе `FileProvider` + `ACTION_SEND` `text/plain`, subject «Лог X-BAR», chooser «Поделиться логом»; ошибка → «Не удалось поделиться логом» (S:366–397). `clearLog()`: `writeText("")` → Toast «Лог очищен» / «Не удалось очистить лог» (S:399–415).

### 7.5 Мёртвый код
S:1387–1394: вычисляется `transmittedParams`, затем `if (transmittedParams.isNotEmpty()) { }` — пустой блок, ничего не рендерит. Не переносить.

---

## 8. Диалоги экрана настроек

### 8.1 Выбор темы — `ThemePickerDialog` (S:1606–1640), `ThemeCard` (S:1643–1673)
- `AlertDialog`: title «Выбор темы», confirm = `TextButton` «Отмена».
- Внутри `LazyVerticalGrid(columns = GridCells.Fixed(2), heightIn(max = 420.dp), 8.dp/8.dp)`.
- Карточка: `RoundedCornerShape(12.dp)`, фон `theme.primaryContainer`, `padding(horizontal = 10.dp, vertical = 12.dp)`; кружок `.size(18.dp)` цвета `theme.primary`, 8.dp, название `bodyMedium` `theme.onPrimaryContainer`, `maxLines = 2`. Выбранная — `BorderStroke(2.dp, colorScheme.primary)`.
- 24 темы (strings:27–50): «Фиолетовый» (дефолт, DS:104), «Океан», «Лес», «Закат», «Полночь», «Кибер», «Пустыня», «Арктика», «Роза», «Уголь», «Лаванда», «Терракота», «Изумруд», «Сакура», «Графит», «Медь», «Морская волна», «Мандарин», «Сталь», «Кобальт», «Хаки», «Полярное сияние», «Вишня», «Туман».

### 8.2 Код разработчика (S:1411–1458)
- `AlertDialog` title «Код разработчика».
- `OutlinedTextField`: `value = devCode`, фильтр `it.filter(Char::isDigit)`, label «Введите код», `KeyboardType.NumberPassword`, `singleLine`.
- «OK»: если `devCode == DEV_CODE` (**`"68680648"`**, S:72) → `devMode = true`, `saveDevMode(true)`, `saveDevMenuEnabled(true)`, Toast «Режим разработчика включён»; иначе Toast «Неверный код».
- «Отмена» — закрыть. `DEV_TAPS_REQUIRED = 10` (S:73).

---

## 9. Вложенные экраны туннеля (TunnelScreens.kt)

### 9.1 Общие элементы
- `TunnelScaffold(titleRes, onBack, actions, content)` (T:652–677): `XrayBackground` + прозрачный `Scaffold`, `TopAppBar` с `GradientTitle`, back-иконка (`R.string.back`), `actions` справа.
- `TunnelCard` (T:679–696): `Card`, `RoundedCornerShape(16.dp)`, `surface.copy(alpha = 0.9f)`, внутренний `Column(padding 16.dp, spacedBy 10.dp)`.
- `TunnelSectionTitle` (T:698–706): `titleSmall`, `primary`, `padding(start = 4.dp, top = 8.dp)`.
- `TunnelSwitchRow` (T:708–731): заголовок `bodyLarge`, подпись `bodySmall` `onSurfaceVariant`, справа `Switch`.
- `TunnelInfoRow` (T:733–748): только текст «заголовок + значение», без управления.
- `TunnelTextField` (T:750–768): `OutlinedTextField`, `singleLine`, `RoundedCornerShape(12.dp)`, `keyboardType`; при `password = true` — `PasswordVisualTransformation()`.
- `TunnelChoiceRow` (T:770–798): опциональный заголовок `bodyLarge`, затем `Row(horizontalScroll)` из `FilterChip`; у выбранного `leadingIcon` = `Icons.Default.Check` 16.dp.
- Все экраны: `Column(fillMaxSize, verticalScroll, padding(16.dp), spacedBy(12.dp))`; «Сохранить» в top bar.

### 9.2 Inbounds (`InboundsScreen`, T:84–170) — SOCKS/HTTP
Top bar: «Сохранить».
1. Подзаголовок «SOCKS». Карточка:
   - поле «Порт SOCKS5» (number), дефолт **`10808`** (DS:492);
   - Switch «Режим авторизации» / «Требовать логин и пароль у локальных подключений», дефолт **false** (DS:501);
   - если включено: поле «Пользователь» (text), поле «Пароль» (password, скрытый ввод), текст «Логин и пароль защищают локальный SOCKS5; туннель подставляет их автоматически.» (T:140–150).
2. Подзаголовок «HTTP». Карточка: Switch «Включить HTTP inbound» / «Прокси для браузеров без SOCKS», дефолт **false** (DS:495); при включении — поле «Порт HTTP», дефолт **`10809`** (DS:498).
3. Внизу: «Меняется только локальный inbound ядра. Трафик вне VPN-туннеля не затрагивается.» (T:163–167).
Валидация `save()` (T:97–110): порт `toIntOrNull()?.coerceIn(1, 65535)`, иначе 10808/10809; логин/пароль сохраняются как есть.

### 9.3 Настройки VPN (`VpnSettingsScreen`, T:174–259)
1. Подзаголовок «DNS». Карточка:
   - Switch «Локальная DNS-заглушка» / «Резолвинг внутри устройства» — false (DS:550); при включении поле «Порт DNS» (number, дефолт **`10853`**, DS:553);
   - Switch «DNS из конфига подписки» / «Уважать dns-блок панели» — **true** (DS:556);
   - если **выключено**: поля «DNS сервер» (Uri, дефолт **`8.8.8.8`**, DS:559) и «DNS over HTTPS» (Uri, дефолт **`https://dns.google/dns-query`**, DS:562).
2. Подзаголовок «Пакеты и маршруты». Карточка:
   - Switch «Анализ пакетов» / «Sniffing: домены для правил» — **true** (DS:547);
   - `TunnelInfoRow` «Исключённые маршруты» = `providers.firstOrNull()?.param(Managed.EXCLUDE_ROUTES)`, при пустом — «не заданы» (T:246–249, T:208).
3. Внизу: «Меняйте, только если понимаете назначение.» (T:252–256).
Валидация (T:188–199): порт DNS `coerceIn(1, 65535)`, иначе 10853; IP/DoH обрезаются `trim()`.

### 9.4 Mux (`MuxScreen`, T:263–338)
1. Карточка: Switch «Использовать Mux» (без подписи) — дефолт **true** (DS:510).
2. Текст «Объединяет несколько соединений в одно и снижает накладные расходы на TLS.»
3. Подзаголовок «Параметры». Карточка:
   - поле «TCP-соединения» — дефолт **`8`**; поле «XUDP-соединения» — **`8`** (number, `coerceIn(-1, 1024)`, T:275–276);
   - чипы «Обработка QUIC»: `skip` / `reject` / `accept`, дефолт **`skip`** (DS:541);
   - подпись «Диапазон значений: −1…1024. Значение −1 — авто.»

### 9.5 Прокси для приложений (`AppProxyScreen`, T:348–483)
1. Карточка: `TunnelChoiceRow` без заголовка — «Выкл» / «Вкл» / «Обход» (значения `off`/`on`/`bypass`), дефолт **`off`** (DS:568). Подпись «Вкл — только отмеченные приложения идут через VPN. Обход — все, кроме отмеченных.». Если режим ≠ off — строка «Выбрано: %1$d» (`labelMedium`, `primary`).
2. `OutlinedTextField` поиска: placeholder «Поиск приложений», иконка `Icons.Default.Search`, `RoundedCornerShape(14.dp)`.
3. Список: `LazyColumn(8.dp, bottom 16.dp)`; строка — `Card(RoundedCornerShape(14.dp), surface.copy(alpha = 0.75f))`, `padding(h12/v10)`, иконка `.size(32.dp)`, название (`bodyMedium`, 1 строка, ellipsis), пакет (`bodySmall`, 1 строка, ellipsis), `Checkbox` справа; при `mode == "off"` строки и чекбоксы `enabled = false`.
4. Состояния: «Загрузка приложений…», «Приложения не найдены».
5. Ограничение: показываются **первые 200** совпадений (`filtered.take(200)`, T:394); если всего больше — строка «Показаны первые %1$d приложений — уточните поиск.» (T:469–477).
6. Поведение: чекбокс сразу сохраняет список (`savePerAppList(selected.toSet())`, T:466); выбор режима `off` очищает выбранные (T:360–364). Источник данных — `queryIntentActivities(ACTION_MAIN + CATEGORY_LAUNCHER)`, сортировка по имени, дедуп по пакету, работа в IO-диспетчере (T:370–388).
Android-специфика: на desktop заменяется списком приложений/процессов или скрывается.

### 9.6 Маршрутизация (`RoutingScreen`, T:532–596)
Один блок: чипы «User-Agent» — `chrome-android` (дефолт, T:539) / `xray` / `v2rayNG` / «Свой»; при «Свой» — поле «Своё значение User-Agent». Подпись «Подставляется в HTTP-запросы пинга и проверки соединения.». Сохранение — `saveRoutingUa(value)` (T:542–545). Правила маршрутизации на экране **не отображаются**; функции `RuleTag` (T:598–613) и `parseRules`/`parseRulesFromJson` (T:615–648) объявлены, но не вызываются — мёртвый код/задел.

### 9.7 Пинг (`PingScreen`, P:55–200) — открывается из настроек
Top bar: «Сохранить» — сохраняет **и** делает `onBack()` (P:89).
1. Подзаголовок «Тип пинга» — 5 радио-строк (заголовок + пояснение), дефолт `proxy-head` (DS:111):

   | значение | заголовок | пояснение |
   |---|---|---|
   | `proxy-head` | «Через прокси (HEAD)» | «HTTP HEAD-запрос через прокси — как в оригинальном клиенте» |
   | `proxy-get` | «Через прокси (GET)» | «HTTP GET-запрос через прокси» |
   | `tcp` | «TCP» | «TCP-соединение с узлом напрямую» |
   | `icmp` | «ICMP» | «Системный ping (ICMP echo) без прокси» |
   | `tunnel` | «Через активный туннель» | «Замер через уже подключённый прокси» |

2. Подзаголовок «Режим (via Proxy)» — 2 строки: «Double» / «Два запроса, берётся лучший» (дефолт) и «KeepAlive» / «Один запрос по уже установленному TLS» (DS:112).
3. Подзаголовок «Тайм-аут прокси-пинга»: текст + «%1$d сек» (`primary`), `Slider` `valueRange = 5f..15f`, **`steps = 9`** (шаг 1 с), дефолт 5 (P:133–156).
4. Подзаголовок «Настройки URL-теста»: поле «URL для проверки» (`KeyboardType.Uri`, дефолт **`https://www.gstatic.com/generate_204`**, DS:114), справа внизу `TextButton` «Сбросить» → дефолтный URL.
5. Подзаголовок «Результат пинга»: радио «Время» (`time`, дефолт DS:115) / «Иконка» (`icon`).
Сохранение: timeout дополнительно `coerceIn(5, 15)` (P:71).

### 9.8 Разрешения (Android-специфика, вне этих экранов)
- **VPN-разрешение** — не в настройках, а при подключении: `VpnService.prepare(context)` → если не null, системный диалог; отказ → Toast «Разрешение VPN не выдано» (`C:\X-BAR\app\src\main\java\com\xrayclient\app\ui\screens\ConnectionScreen.kt:81–104`; то же в `ServerListScreen.kt:380–396`).
- **POST_NOTIFICATIONS** (API 33+) — `C:\X-BAR\app\src\main\java\com\xrayclient\app\MainActivity.kt:215–221`.
- Переключателя «Режим VPN / TUN» в UI **нет**: `saveVpnMode/loadVpnMode` (DS:195–205, дефолт true) объявлены, но нигде не используются; строка `vpn_mode` «Режим VPN» (strings:11) в интерфейсе не показана. Следствие для порта: TUN — не пользовательская настройка, а единственный режим работы сервиса.
- «Размытие» фона — только Android 12+: `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S` (B:211).

---

## 10. Экран «Логи» (`LogsScreen`, L:82–310)

Отдельный маршрут `"logs"`; фон прозрачный (вставляется внутрь `XrayBackground` на уровне навигации).
Константы (L:69–76): `TAIL_BYTES = 64 * 1024`, `COPY_BYTES = 200 * 1024`, `REFRESH_MS = 700L`, `MAX_LINES = 2000`, `EMPTY_LOGS_TEXT = "Логи пусты. Запустите подключение или включите подробные логи"`.

Структура сверху вниз (`Column(padding h12/v8, spacedBy 8.dp)`):
1. **TopAppBar**: title «Логи», back с `contentDescription = "Назад"`.
2. **Карточка (alpha 0.65f)**: строка `padding(h12/v4)` — «Подробные логи (verbose)» + `Switch`. Дефолт **true** (DS:217–220). Переключение: `AppLog.setVerbose(enabled)` + `saveVerboseLogging` (L:113–121).
3. **Row** двух кнопок (8.dp, 50/50): `Button` с `Stop`/`PlayArrow` и текстом «Остановить» / «Запустить» (L:239–246); `OutlinedButton` `ContentCopy` + «Копировать» (L:247–251).
4. **Row**: `OutlinedButton` `Delete` + «Очистить»; `OutlinedButton` `Share` + «Поделиться» (L:254–265).
5. **Карточка просмотра** (`weight(1f)`, alpha 0.65f): пусто → по центру «Логи пусты. Запустите подключение или включите подробные логи»; иначе `LazyColumn` строк `FontFamily.Monospace`, **`fontSize = 11.sp`, `lineHeight = 15.sp`**, `onSurface`, `contentPadding = 8.dp` (L:267–307).

Поведение:
- Живой просмотр: `LaunchedEffect(running)` — цикл `refreshLogs(); delay(700)`, пока активно (L:188–194). Автопрокрутка к последней строке при изменении (L:98–101).
- Чтение: последние 64 КБ, первая обрезанная строка отбрасывается, пустые строки фильтруются, не более 2000 строк (L:95–102, L:316–341).
- «Копировать»: последние 200 КБ → клипборд `ClipData.newPlainText("Логи Xray Replika", text)`, Toast «Лог скопирован в буфер обмена»; пусто → Toast «Логи пусты…» (L:123–137).
- «Очистить»: `logFile.writeText("")`, Toast «Лог очищен» (L:139–149).
- «Поделиться»: `FileProvider` + `ACTION_SEND`/`text/plain`, subject «Логи Xray Replika», chooser «Поделиться логом»; ошибка → «Не удалось поделиться логом» (L:151–176).
- Файл и ротация: `filesDir/logs/app.log`, `MAX_BYTES = 2 * 1024 * 1024` (`C:\X-BAR\app\src\main\java\com\xrayclient\app\util\AppLog.kt:18,52`).

Замечание: тексты внутри LogsScreen **захардкожены по-русски**, а не взяты из strings.xml (в отличие от экрана настроек).

---

## 11. Экран «Фон приложения» (`BackgroundScreen`, B:48–235)

Открывается из настроек (строка «Фон»). Top bar: «Фон приложения», back.
Состояние: `savedUri/savedDim/savedBlur` из хранилища (B:63–71); `custom = background as? BackgroundStyle.Custom`; `dim = custom?.dim ?: savedDim` (B:119), `shownUri = custom?.uri ?: savedUri` (B:120).
Дефолты (DS:105–108): режим `default`, URI `""`, затемнение **`0.45f`**, размытие **`false`**.

Порядок:
1. Подзаголовок «Режим фона». Карточка — 3 `ModeRow` (RadioButton + текст `bodyLarge`, роль `Role.RadioButton`): «Градиент темы» (`default`), «Акцентные цвета» (`accent`), «Своя картинка» (`custom`). Выбор — `selectMode(mode)` (B:96–117): сохраняет режим; для `custom` без сохранённой картинки сразу открывает пикер.
2. Подзаголовок «Картинка». Карточка: текст `shownUri` (до 3 строк, ellipsis) либо «Картинка не выбрана»; `Button` «Выбрать картинку» — системный пикер (`PickVisualMedia.ImageOnly`), берётся persistable URI permission, сохраняются mode=custom, uri, dim, blur (B:73–94).
3. Подзаголовок «Настройки картинки». Карточка:
   - «Затемнение» (`bodyLarge`), `Slider` `valueRange = 0f..0.8f`, `enabled = custom != null`; живое применение при перетаскивании, запись — по `onValueChangeFinished` (B:181–191);
   - «Размытие» + подпись «Требуется Android 12+», `Switch` `enabled = custom != null && SDK_INT >= 31` (B:192–213).
4. `TextButton` на всю ширину «Сбросить фон» — пишет дефолты (default / "" / 0.45f / false) и переключает на `BackgroundStyle.Default` (B:216–232).

Метрики: `TunnelCard` — радиус 16.dp, внутренние 10.dp; экран — 16.dp и 12.dp.

---

## 12. Экран «Для разработчика» (`DevScreen`, D:53–535)

Открывается из «О приложении» при `devMode && devMenuEnabled`. Top bar: «Для разработчика», back = `navController.popBackStack()`.
Секции — `DevSectionTitle` (`titleSmall` × 2, `primary`) + `DevCard` (градиент как в настройках: `surface.copy(alpha = 0.92f)` → `primary.copy(alpha = 0.12f)`, форма `shapes.medium`).

1. **«Меню»** (D:301): Switch «Показывать меню разработчика» — дефолт **true** (DS:393); при выключении Toast «Меню скрыто. Верните его 10 нажатиями на «О приложении» и кодом.» (D:312–318).
2. **«Переопределения интерфейса»** (D:323): «Показывать все функции подписки», «Показывать сырые параметры», «Показывать отключённых провайдеров» — все false (D:325–359).
3. **«Диагностика подключения»** (D:362–402): `DevInfoRow` (label `bodyMedium` `onSurfaceVariant` / value `bodyMedium`, выравнивание по концу, 2 строки): «Состояние» = `state.name` (`RuntimeStatus.state`); «Сервер» = `serverId ?: "—"`; «Загружено» = `formatBytes(upload)`; «Скачано» = `formatBytes(download)`; «Ошибка» — если есть. Кнопки: «Проверить DNS» (`InetAddress.getByName("cloudflare.com")`, Toast «DNS: cloudflare.com → <ip>» / «DNS: ошибка <Exception>»); «Проверить доступ в интернет» (`NetPing.httpHeadLatency("https://www.gstatic.com/generate_204", timeoutMs = 5000)`, Toast «Интернет доступен: <ms> мс» / «Интернет недоступен»); Row: `Button` «Скопировать лог» + `OutlinedButton` «Поделиться логом» (D:90–171).
   `formatBytes`: «%.1f МБ» / «%.1f КБ» / «<n> Б» (D:620–624).
   Копирование лога: первые **200 КБ** (`LOG_COPY_LIMIT`), клипборд «BAR-COM log», Toast «Лог скопирован (<n> симв.)» (D:122–145).
4. **«Тест скорости»** (D:404–429): `Button` «Тест скорости» / «Замер скорости…» (disabled во время замера); скачивание `https://speed.cloudflare.com/__down?bytes=10000000`, `connectTimeout 15000`, `readTimeout 30000`, буфер 64 КБ; результат «%.1f Мбит/с · %.1f с» либо «Ошибка теста скорости» (D:174–223).
5. **«Подписка»** (D:431–504): подпись «Форсировать функции подписки», 5 Switch: «Показывать список узлов», «Показывать провайдеров», «Показывать правила», «Баннер провайдера», «Кнопка обновления»; `OutlinedButton` «Сбросить переопределения» — обнуляет все 8 dev-флагов, Toast «Переопределения сброшены».
6. **«Опасное»** (D:506–531): «Выключить режим разработчика» (`saveDevMode(false)`, Toast «Режим разработчика выключен»); «Очистить кэш xray-ассетов» (`filesDir/xray-assets` `deleteRecursively()`, Toast «Кэш xray-ассетов очищен» / «Нечего очищать»); «Остановить VPN-сервис» (`stopService(ProxyService)`, Toast «VPN-сервис остановлен»).

---

## 13. Экран «Помощник» (`AssistantScreen`, A:72–267)

Top bar: «Помощник», back «Назад». `Column(verticalScroll, padding 16.dp, spacedBy 12.dp)`.
При открытии: `refreshModelState()` + автоматический `runCheck()` (A:200–203).

### 13.1 Карточка «Умная проверка» (`CheckCard`, A:303–326)
- Заголовок «Умная проверка» (`titleMedium`, SemiBold).
- Подпись: «Анализ последних ~200 КБ журнала, состояния туннеля и подписок. Работает офлайн, без модели.»
- `Button` на всю ширину: `Refresh` + «Проверить» / «Проверяю…» (disabled при выполнении); при выполнении — `LinearProgressIndicator`.
- Смысл: `RulesAssistant.analyze(context)` — детерминированные правила, **без LLM**. Находки (A:107; RulesAssistant.kt): «Сеть или узел блокируют TLS», «Не хватает geo-ассетов», «Невалидный конфиг из подписки», «Локальный SOCKS не поднялся», «Проблемы DNS или маршрута», «Нестабильный канал», «Лимит устройств у провайдера», «Туннель поднят, но данные не идут», «Ошибка подключения», «Проблем не найдено». При исключении — карточка «Ошибка анализа» + hint «Повторите проверку. Если ошибка повторяется — сообщите разработчику.»

### 13.2 Карточки находок (`FindingCard`, A:328–362)
`AssistantCard` (радиус 16.dp, `surface.copy(alpha = 0.9f)`, `padding 16.dp`, `spacedBy 10.dp`). Точка `.size(10.dp)` `CircleShape` по severity: ERROR → `error`, WARNING → `tertiary`, OK → `primary`; далее title (`titleSmall` SemiBold), detail (`bodySmall` `onSurfaceVariant`), hint (`bodySmall`, цвет severity).

### 13.3 Карточка «Офлайн-агент» (`OfflineAgentCard`, A:364–496)
- Заголовок «Офлайн-агент», подпись «Модель работает на телефоне без сети. Выберите вариант под свой телефон.»
- 3 модели, каждая — кликабельная строка (`RoundedCornerShape(12.dp)`, `padding(v6/h4)`) с `RadioButton`:

  | id | имя | params | размер | ОЗУ | примечание |
  |---|---|---|---|---|---|
  | `qwen2.5-0.5b` | Qwen2.5 0.5B | «0,5 млрд» | ~470 МБ | 2 ГБ | «Самая быстрая, для слабых телефонов. Отвечает коротко, иногда путается.» |
  | `qwen2.5-1.5b` | Qwen2.5 1.5B | «1,5 млрд» | ~1120 МБ | 4 ГБ | «Рекомендуется: понятные ответы и разбор лога за 5–10 секунд.» (**recommended**, дефолт) |
  | `qwen2.5-3b` | Qwen2.5 3B | «3 млрд» | ~2000 МБ | 6 ГБ | «Лучшее качество для сложных вопросов, но медленнее и греет телефон.» |

  Строка параметров: `<params> параметров · ~<sizeMb> МБ · от <ramGb> ГБ ОЗУ`; бейджи «рекомендуется» (`primary`) и «скачана» (`secondary`). Файлы: `filesDir/assistant/<id>.gguf`, выбор — `selected.txt` (OfflineAgent.kt:76–93). URL — HuggingFace GGUF q4_k_m (`huggingface.co/Qwen/Qwen2.5-<size>-Instruct-GGUF/resolve/main/qwen2.5-<size>-instruct-q4_k_m.gguf?download=true`).
- Статус (`modelStatusText`, A:584–589): «Скачивание модели…» / «Модель скачана · X МБ» / «Файл неполный (X МБ) — скачайте заново» / «Модель не скачана».
- При скачивании: прогресс (`ratio = downloaded/total`, иначе индикатор без значения) + «N% · X МБ из Y МБ» либо «Скачано X МБ» (A:591–595).
- Кнопки: `Button` «Скачать <name>» / «Скачать заново»; `OutlinedButton` «Удалить» (`Delete` 18.dp) — только когда модель/файл есть и нет загрузки.
- Ошибка: «Не удалось скачать: <message>» `colorScheme.error`.

Модели объявлены в `C:\X-BAR\app\src\main\java\com\xrayclient\app\core\OfflineAgent.kt:40–72`; `modelById` при неизвестном id возвращает `MODELS[1]` (1.5B, OfflineAgent.kt:74).

### 13.4 Карточка «Спросить модель» (`ModelChatCard`, A:498–563)
- Заголовок «Спросить модель». Подпись: при наличии модели «Локальная модель (GGUF) отвечает без сети. Первый ответ — 5–20 с, дальше быстрее.», иначе «Сначала скачайте модель выше.»
- `OutlinedTextField` (`minLines = 2`, `maxLines = 5`, enabled = модель есть и нет запроса), placeholder «Например: почему не работает YouTube через VPN?».
- `Button` на всю ширину: «Спросить»; во время ответа — `CircularProgressIndicator` 18.dp, stroke 2.dp + «Думаю…».
- `OutlinedButton` «Разобрать последнюю ошибку»: сам подставляет вопрос `Объясни последнюю ошибку из лога простыми словами и что сделать?` и диагностику с `logChars = 2500, limit = 2500` (A:191–198).
- Ответ — `Text` `bodyMedium` под кнопками; ошибка — «Не удалось получить ответ: <...>».

### 13.5 Что именно уходит в модель (важно для порта)
- `askModel()` (A:177–188): если вопрос совпал с `IDENTITY_QUESTION`, ответ берётся **из кода**, модель не вызывается. Regex (A:270–274): `"что ты за модель|что ты за ии|кто ты|какая ты модель|какая модель|chto ty|kto ty|what model|who are you|what are you|which model"` (ignore case). Ответ (A:276–278): «Я локальный помощник BAR-COM: модель Qwen2.5 (GGUF) через llama.cpp, работает офлайн на этом телефоне. Без доступа к интернету. Разбираю проблемы подключения по логу и настройкам приложения.»
- Если вопрос технический (`TECHNICAL_QUESTION`, A:281–284: `"vpn|подключ|туннел|прокси|пинг|узел|сервер|групп|лог|ошибк|не работ|блокир|tls|dns|трафик"`) — в контекст добавляется диагностика; иначе `diagnosticsText = ""`.
- `diagnosticsFor` (A:286–301): строки находок `[<severity>] <title>: <detail>. <hint>` + хвост лога (`Лог:` + `readText().takeLast(logChars)`); по умолчанию `logChars = 900, limit = 1200`.
- Исполнение: `LlamaRunner.ask(context, question, diagnostics)` — llama.cpp/JNI, офлайн.

---

## 14. Строковые ресурсы — сгруппированно, дословно

### 14.1 Навигация и общее
`app_name` «X-BAR»; `settings_title` «Настройки»; `server_list_title` «Серверы»; `connection_screen_title` «Подключение»; `cancel` «Отмена»; `ok` «OK»; `save` «Сохранить»; `back` «Назад»; `delete` «Удалить»; `action_delete` «Удалить»; `edit` «Редактировать»; `action_edit` «Изменить»; `close` «Закрыть»; `retry` «Повторить»; `unknown` «неизвестно»; `more_actions` «Действия»; `action_clear` «Очистить»; `error_unknown` «Неизвестная ошибка»; `connection_error` «Ошибка подключения»; `error_vpn_permission` «Разрешение VPN не выдано».

### 14.2 Настройки — оформление
`dark_mode` «Тёмная тема»; `dark_mode_description` «Тёмное оформление интерфейса»; `theme_selection` «Выбор темы»; `section_appearance` «Оформление»; `app_settings_title` «Настройки приложения»; `section_interface` «Интерфейс»; `font_size_title` «Размер шрифта»; `font_size_small` «Мелкий»; `font_size_normal` «Обычный»; `font_size_large` «Крупный»; `font_size_xl` «Очень крупный»; `text_color_title` «Цвет шрифта на главной странице»; `text_color_menu_title` «Цвет шрифта в меню»; `text_color_theme` «Как в теме»; `text_color_white` «Белый»; `text_color_black` «Чёрный»; `text_color_gray` «Серый»; `text_color_purple` «Лиловый»; `text_color_blue` «Голубой»; `text_color_green` «Зелёный»; `text_color_amber` «Янтарный»; `text_color_pink` «Розовый».
Темы: `theme_purple` «Фиолетовый», `theme_ocean` «Океан», `theme_forest` «Лес», `theme_sunset` «Закат», `theme_midnight` «Полночь», `theme_cyber` «Кибер», `theme_desert` «Пустыня», `theme_arctic` «Арктика», `theme_rose` «Роза», `theme_ember` «Уголь», `theme_lavender` «Лаванда», `theme_terracotta` «Терракота», `theme_emerald` «Изумруд», `theme_sakura` «Сакура», `theme_graphite` «Графит», `theme_copper` «Медь», `theme_sea_wave` «Морская волна», `theme_mandarin` «Мандарин», `theme_steel` «Сталь», `theme_cobalt` «Кобальт», `theme_khaki` «Хаки», `theme_aurora` «Полярное сияние», `theme_cherry` «Вишня», `theme_fog` «Туман».

### 14.3 Фон
`background_title` «Фон»; `section_background` «Фон приложения»; `background_mode` «Режим фона»; `background_mode_default` «Градиент темы»; `background_mode_accent` «Акцентные цвета»; `background_mode_custom` «Своя картинка»; `background_image` «Картинка»; `background_pick` «Выбрать картинку»; `background_not_set` «Картинка не выбрана»; `background_effects` «Настройки картинки»; `background_dim` «Затемнение»; `background_blur` «Размытие»; `background_blur_note` «Требуется Android 12+»; `background_reset` «Сбросить фон».

### 14.4 Поведение, уведомления, резервная копия, сброс
`auto_start` «Автозапуск»; `auto_start_description` «Запускать прокси при загрузке устройства»; `watchdog_title` «Сторожевой таймер»; `watchdog_note` «Переподключаться, если трафик перестал идти (30 секунд без движения)»; `hide_connect_title` «Скрывать кнопку подключения»; `hide_connect_note` «Оставить только строки подключений — подключение по нажатию на них».
`section_notification` «Уведомление»; `notif_line_connection` «Название подключения»; `notif_line_connection_note` «Отдельная строка с именем группы»; `notif_line_speed` «Скорость»; `notif_line_speed_note` «Текущая скорость приёма и передачи»; `notif_line_traffic` «Переданные данные»; `notif_line_traffic_note` «Сколько всего отправлено и получено»; `notif_line_duration` «Длительность подключения»; `notif_line_duration_note` «Время с момента подключения»; `notif_line_ip` «Выходной IP»; `notif_line_ip_note` «Показывать внешний адрес в уведомлении»; `notif_ip_value` «IP: %1$s».
`section_backup` «Резервная копия»; `backup_export` «Экспорт настроек и подписок»; `backup_import` «Импорт из файла»; `backup_exported` «Экспортировано: %1$d провайдеров, %2$d узлов»; `backup_imported` «Импортировано: %1$d провайдеров, %2$d узлов»; `backup_failed` «Не удалось импортировать: %1$s»; `backup_export_failed` «Не удалось экспортировать».
`section_reset` «Сброс»; `reset_settings` «Сбросить настройки»; `reset_settings_note` «Вернуть настройки по умолчанию, подписки останутся»; `reset_all` «Полный сброс»; `reset_all_note` «Удалить подписки и сбросить все настройки»; `reset_settings_confirm` «Сбросить настройки приложения?»; `reset_settings_confirm_note` «Все настройки вернутся к заводским. Подписки и сохранённые подключения останутся.»; `reset_all_confirm` «Полный сброс приложения?»; `reset_all_confirm_note` «Будут удалены все подписки и узлы, а настройки сброшены к заводским. Это действие необратимо.»; `reset_confirm_ok` «Сбросить»; `reset_confirm_all_ok` «Удалить всё»; `reset_cancel` «Отмена»; `reset_in_progress` «Сбрасываю…».

### 14.5 Подписки и функции
`section_subs` «Подписки»; `sort_title` «Сортировка»; `sort_without` «Без сортировки»; `sort_alphabet` «По алфавиту»; `sort_ping` «По пингу»; `collapse_title` «Сворачивать провайдеров»; `collapse_note` «Показывать провайдеров в списке свёрнутыми»; `auto_update_interval` «Тайминг автообновления»; `auto_interval_from_sub` «Из подписки»; `auto_interval_15` «Каждые 15 минут»; `auto_interval_60` «Каждый час»; `auto_interval_240` «Каждые 4 часа»; `provider_update_every` «каждые %1$s»; `provider_update_manual` «вручную»; `param_from_subscription` «из подписки: %1$s».
`section_features` «Функции из подписки»; `feature_auto_update` «Автообновление подписки»; `feature_node_list` «Показывать список узлов»; `feature_provider_list` «Показывать провайдеров»; `feature_rule_list` «Показывать правила»; `feature_banner` «Баннер провайдера»; `feature_update_button` «Кнопка обновления»; `feature_transmitted` «передано подпиской»; `feature_not_transmitted` «подписка не передаёт»; `feature_note` «Выключенное вручную включится снова после обновления подписки, если провайдер её передаёт.».
Категории: `params_cat_connection` «Соединение», `params_cat_ping` «Пинг», `params_cat_interface` «Интерфейс», `params_cat_subscriptions` «Подписки», `params_cat_other` «Прочее».

### 14.6 Пинг
`section_ping` «Проверка пинга»; `settings_ping_row` «Пинг»; `ping_summary` «%1$s · %2$s · %3$s с»; `ping_page_title` «Пинг»; `ping_section_method` «Тип пинга»; `ping_method_proxy_head` «Через прокси (HEAD)»; `ping_method_proxy_head_note` «HTTP HEAD-запрос через прокси — как в оригинальном клиенте»; `ping_method_proxy_get` «Через прокси (GET)»; `ping_method_proxy_get_note` «HTTP GET-запрос через прокси»; `ping_method_tcp` «TCP»; `ping_method_tcp_note` «TCP-соединение с узлом напрямую»; `ping_method_icmp` «ICMP»; `ping_method_icmp_note` «Системный ping (ICMP echo) без прокси»; `ping_method_tunnel` «Через активный туннель»; `ping_method_tunnel_note` «Замер через уже подключённый прокси»; `ping_section_viaproxy` «Режим (via Proxy)»; `ping_viaproxy_double` «Double»; `ping_viaproxy_double_note` «Два запроса, берётся лучший»; `ping_viaproxy_keepalive` «KeepAlive»; `ping_viaproxy_keepalive_note` «Один запрос по уже установленному TLS»; `ping_timeout_title` «Тайм-аут прокси-пинга»; `ping_timeout_value` «%1$d сек»; `ping_section_url` «Настройки URL-теста»; `ping_url_title` «URL для проверки»; `ping_url_reset` «Сбросить»; `ping_result_title` «Результат пинга»; `ping_result_time` «Время»; `ping_result_icon` «Иконка».
Пинг в остальном UI: `ping_on_open_title` «Пинг при открытии»; `ping_on_open_note` «Пинговать узлы при открытии списка серверов»; `ping_on_startup_title` «Пинг при запуске»; `ping_on_startup_note` «Пинговать узлы при старте приложения»; `ping_on_connect_title` «Пинг при включении»; `ping_on_connect_note` «Пинговать узлы, когда туннель подключился»; `ping_on_update_title` «Пинг при обновлении подписки»; `ping_on_update_note` «Пинговать узлы после успешного обновления подписки»; `ping_servers` «Пинг серверов»; `ping_key_hint` «Проверка доступности узлов провайдера»; `ping_not_available` «н/д»; `ping_action` «Пинг»; `ms` «мс»; `ping_not_measured` «—»; `ping_mode_group` «Через каждый узел»; `ping_mode_group_note` «Поднимать соединение группы и мерить через него — как в реальности, но медленнее»; `ping_mode_tunnel` «Через активный туннель»; `ping_mode_tunnel_note` «Быстро, но только когда прокси подключён»; `ping_mode_direct` «Напрямую (TCP)»; `ping_mode_direct_note` «Без прокси, показывает задержку до сервера».

### 14.7 Туннель
`section_tunnel` «Настройки туннеля»; `tunnel_routing` «Маршрутизация»; `tunnel_routing_note` «Правила Proxy / Direct / Block»; `tunnel_per_app` «Прокси для приложений»; `tunnel_per_app_off` «Выкл · все приложения»; `tunnel_per_app_on` «Вкл · отмечено %1$d»; `tunnel_per_app_bypass` «Обход · отмечено %1$d»; `tunnel_mux_note` «TCP %1$s · XUDP %2$s · QUIC %3$s»; `tunnel_fragment` «Фрагментирование»; `tunnel_fragment_note` «Дробить TLS-хендшейк»; `tunnel_inbounds` «Inbounds»; `tunnel_inbounds_note` «SOCKS %1$s · HTTP %2$s»; `tunnel_http_off` «выкл»; `tunnel_vpn` «Настройки VPN»; `tunnel_vpn_note` «DNS, анализ пакетов, маршруты»; `tunnel_lan` «Разрешить подключения из LAN»; `tunnel_lan_note` «Другие устройства через этот телефон»; `mux_title` «Использовать Mux»; `mux_note` «Мультиплексировать соединения через туннель».
Inbounds: `inbounds_title` «Inbounds»; `inbounds_section_socks` «SOCKS»; `inbounds_socks_port` «Порт SOCKS5»; `inbounds_socks_auth` «Режим авторизации»; `inbounds_socks_auth_note` «Требовать логин и пароль у локальных подключений»; `inbounds_user` «Пользователь»; `inbounds_pass` «Пароль»; `inbounds_socks_note` «Логин и пароль защищают локальный SOCKS5; туннель подставляет их автоматически.»; `inbounds_section_http` «HTTP»; `inbounds_http_enable` «Включить HTTP inbound»; `inbounds_http_enable_note` «Прокси для браузеров без SOCKS»; `inbounds_http_port` «Порт HTTP»; `inbounds_note` «Меняется только локальный inbound ядра. Трафик вне VPN-туннеля не затрагивается.»; `inbounds_port_hint` «1…65535».
VPN: `vpn_title` «Настройки VPN»; `vpn_section_dns` «DNS»; `vpn_dns_local` «Локальная DNS-заглушка»; `vpn_dns_local_note` «Резолвинг внутри устройства»; `vpn_dns_port` «Порт DNS»; `vpn_dns_json` «DNS из конфига подписки»; `vpn_dns_json_note` «Уважать dns-блок панели»; `vpn_dns_ip` «DNS сервер»; `vpn_dns_doh` «DNS over HTTPS»; `vpn_section_packets` «Пакеты и маршруты»; `vpn_sniffing` «Анализ пакетов»; `vpn_sniffing_note` «Sniffing: домены для правил»; `vpn_excluded_routes` «Исключённые маршруты»; `vpn_excluded_routes_none` «не заданы»; `vpn_note` «Меняйте, только если понимаете назначение.»; `vpn_mode` «Режим VPN».
Mux: `mux_screen_title` «Mux»; `mux_screen_note` «Объединяет несколько соединений в одно и снижает накладные расходы на TLS.»; `mux_section_params` «Параметры»; `mux_tcp` «TCP-соединения»; `mux_xudp` «XUDP-соединения»; `mux_quic` «Обработка QUIC»; `mux_quic_skip`/`reject`/`accept` = «skip»/«reject»/«accept»; `mux_range_note` «Диапазон значений: −1…1024. Значение −1 — авто.».
Per-app: `perapp_title` «Прокси для приложений»; `perapp_mode_off` «Выкл»; `perapp_mode_on` «Вкл»; `perapp_mode_bypass` «Обход»; `perapp_mode_note` «Вкл — только отмеченные приложения идут через VPN. Обход — все, кроме отмеченных.»; `perapp_search` «Поиск приложений»; `perapp_selected` «Выбрано: %1$d»; `perapp_empty` «Приложения не найдены»; `perapp_loading` «Загрузка приложений…»; `perapp_limit_note` «Показаны первые %1$d приложений — уточните поиск.».
Маршрутизация: `routing_title` «Маршрутизация»; `routing_ua` «User-Agent»; `routing_ua_note` «Подставляется в HTTP-запросы пинга и проверки соединения.»; `routing_ua_chrome` «chrome-android»; `routing_ua_xray` «xray»; `routing_ua_v2rayng` «v2rayNG»; `routing_ua_custom` «Свой»; `routing_ua_custom_hint` «Своё значение User-Agent»; `routing_section_rules` «Правила»; `routing_add_rule` «Добавить правило»; `routing_rules_from_sub` «Правила приходят из подписки»; `routing_rules_empty` «Подписка не передала правил»; `routing_rules_only_in_config` «Правила маршрутизации передаёт провайдер: здесь они не отображаются. Посмотреть их можно в конфиге подключения (кнопка «›»), если провайдер это разрешает.»; `routing_show_sub_rules_note` «Пришло правил: %1$d. По умолчанию скрыты — правилами управляет провайдер.»; `routing_rules_hidden` «Правила из подписки скрыты (%1$d). Включите переключатель выше, чтобы посмотреть.»; `routing_tag_proxy` «PROXY»; `routing_tag_block` «BLOCK»; `routing_tag_direct` «DIRECT».

### 14.8 Логи, помощник
`section_logs` «Логи»; `logs_open_live` «Логи в реальном времени»; `logs_path_label` «Путь к файлу лога»; `logs_share` «Поделиться логом»; `logs_clear` «Очистить лог»; `logs_empty` «Файл лога пуст»; `logs_cleared` «Лог очищен»; `logs_share_failed` «Не удалось поделиться логом»; `logs_clear_failed` «Не удалось очистить лог»; `logs_share_subject` «Лог X-BAR».
`section_assistant` «Помощник»; `assistant_open` «Открыть помощника»; `assistant_open_note` «Анализ блокировок по правилам и офлайн-агент».

### 14.9 О приложении и обновление
`section_about` «О приложении»; `about_app` «X-BAR»; `about_github` «Проект на GitHub»; `about_releases` «Релизы и обновления»; `app_version` «Версия %1$s»; `xray_version` «Версия Xray»; `xray_version_arg` «Xray %1$s»; `about_device` «Устройство: %1$s»; `about_android` «Android %1$s (API %2$d)»; `section_app_info` «О приложении»; `app_info_version` «Версия приложения».
`section_update` «Обновление»; `update_status_idle` «Установлена версия %1$s»; `update_status_checking` «Проверяю обновления…»; `update_status_downloading` «Скачиваю обновление…»; `update_status_available` «Доступна версия %1$s»; `update_status_ready` «Версия %1$s скачана, готова к установке»; `update_status_uptodate` «Обновлений нет»; `update_status_error` «Ошибка: %1$s»; `update_check_now` «Проверить»; `update_download` «Скачать»; `update_install` «Установить»; `update_auto_title` «Автообновление»; `update_auto_note` «Проверять обновления при запуске (не чаще раза в 6 часов)»; `update_prefetch_title` «Предзагрузка обновлений»; `update_prefetch_note` «Скачивать новую версию сразу после проверки»; `update_title` «Доступно обновление»; `update_text` «Версия %1$s готова к установке»; `update_install_now` «Установить»; `update_later` «Позже».

### 14.10 Разработчик
`dev_section_title` «Для разработчика»; `dev_activation_title` «Код разработчика»; `dev_activation_hint` «Введите код»; `dev_activated` «Режим разработчика включён»; `dev_wrong_code` «Неверный код»; `dev_ui_overrides` «Переопределения интерфейса»; `dev_menu_enabled` «Показывать меню разработчика»; `dev_menu_section` «Меню»; `dev_menu_hidden` «Меню скрыто. Верните его 10 нажатиями на «О приложении» и кодом.»; `dev_show_all_features` «Показывать все функции подписки»; `dev_show_raw_params` «Показывать сырые параметры»; `dev_show_disabled_providers` «Показывать отключённых провайдеров»; `dev_diagnostics` «Диагностика подключения»; `dev_dns_test` «Проверить DNS»; `dev_internet_test` «Проверить доступ в интернет»; `dev_copy_log` «Скопировать лог»; `dev_share_log` «Поделиться логом»; `dev_speed_test` «Тест скорости»; `dev_speed_running` «Замер скорости…»; `dev_subscription` «Подписка»; `dev_force_features` «Форсировать функции подписки»; `dev_reset_overrides` «Сбросить переопределения»; `dev_danger` «Опасное»; `dev_disable` «Выключить режим разработчика»; `dev_clear_assets` «Очистить кэш xray-ассетов»; `dev_kill_vpn` «Остановить VPN-сервис».

### 14.11 Уведомления / плитка (контекст)
`notification_channel_name` «Proxy Service»; `notification_channel_description` «Статус подключения»; `proxy_service_notification_title` «X-BAR»; `proxy_service_notification_text` «Прокси активен»; `notification_disconnect` «Отключить»; `notification_none` «нет узла»; `notification_connecting` «Подключение…»; `notif_action_connect` «Подключить»; `notif_action_disconnect` «Отключить»; `notif_action_reconnect` «Переподключить»; `notif_action_ping` «Пинг»; `notif_title_connected` «Подключено»; `notif_title_disconnected` «Отключено`; `notif_title_connecting` «Подключение…»; `notif_ping_result` «Пинг: %1$s»; `notif_ping_failed` «Пинг: нет ответа»; `notif_no_saved_server` «Нет сохранённого сервера»; `tile_connected` «Подключено»; `tile_connecting` «Подключение…»; `tile_disconnected` «Отключено»; `tile_open_app` «Открыть X-BAR».

---

## 15. Сводка значений по умолчанию

| настройка | ключ/поле | дефолт | источник |
|---|---|---|---|
| Тема | `theme` | «Фиолетовый» | DS:104 |
| Тёмная тема | — | вне стора (`darkMode` prop) | S:137 |
| Размер шрифта | `fontScale` | 1f (чип «Обычный») | S:143 |
| Цвет текста / меню | `textColor`/`menuTextColor` | `null` = из темы | S:145–148 |
| Фон | `background_mode` | `default` | DS:105 |
| Затемнение фона | `background_dim` | `0.45f` | DS:107 |
| Размытие фона | `background_blur` | false | DS:108 |
| Строки уведомления (5) | — | все false | DS:160–166 |
| Автозапуск | `auto_start` | false | DS:140 |
| Сторожевой таймер | `watchdog` | false | DS:153 |
| Скрывать кнопку | `hide_connect` | false | DS:513 |
| Сортировка | `sort_type` | `without` | DS:110 |
| Автообновление подписок | `auto_update_minutes` | 0 («Из подписки») | DS:370 |
| Сворачивать провайдеров | `collapse` | true | DS:435 |
| Пинг: метод | `ping_method` | `proxy-head` | DS:111 |
| Пинг: viaProxy | `ping_viaproxy` | `double` | DS:112 |
| Пинг: таймаут | `ping_timeout` | «5» (5–15) | DS:113 |
| Пинг: URL | `ping_url` | `https://www.gstatic.com/generate_204` | DS:114 |
| Пинг: результат | `ping_result` | `time` | DS:115 |
| Пинг при открытии/старте/включении/обновлении | 4 ключа | false | DS:447–476 |
| Mux | `mux` | true | DS:510 |
| Mux TCP / XUDP / QUIC | — | «8» / «8» / `skip` | DS:535–541 |
| Фрагментирование | `fragment` | false | DS:544 |
| SOCKS порт | — | «10808» | DS:492 |
| SOCKS auth / user / pass | — | false / "" / "" | DS:501–507 |
| HTTP inbound / порт | — | false / «10809» | DS:495–498 |
| LAN | `lan` | false | DS:565 |
| Per-app режим | `per_app_mode` | `off` | DS:568 |
| DNS локальная заглушка / порт | — | false / «10853» | DS:550–553 |
| DNS из конфига | — | true | DS:556 |
| DNS сервер / DoH | — | `8.8.8.8` / `https://dns.google/dns-query` | DS:559–562 |
| Sniffing | — | true | DS:547 |
| Routing UA | — | `chrome-android` | T:539 |
| Verbose-логи | — | true | DS:217–220 |
| Режим разработчика / меню | — | false / true | DS:388, DS:393 |
| Dev-переопределения (5) | — | false | DS:394–433 |

---

## 16. Выводы для порта

1. **Порядок и вложенность секций** заданы кодом, не данными: «Настройки приложения» → «Подписки» → «Проверка пинга» → «Настройки туннеля» → «Помощник» → «О приложении»; «Обновление», «Сброс», «Логи» — подзаголовки внутри «О приложении».
2. **Скрытая механика**: 10 нажатий на блок реквизитов (сброс счётчика через 3 с) + код `68680648` → dev mode; меню разработчика видно при `devMode && devMenuEnabled`.
3. **Mux-строка** — единственный элемент с двойным действием (строка открывает экран, Switch переключает).
4. **Managed-параметры подписки** рендерятся из данных провайдера («Соединение» — в «Туннеле», остальные категории — в «Подписках»); тумблер только для булево-подобных значений.
5. **Все дефолты — из DataStoreManager**, не из UI.
6. **Android-зависимое для замены**: FileProvider-шаринг лога, системный фото-пикер + persistable URI, `Build.MODEL`/`VERSION`/`SDK_INT`, `VpnService.prepare`, `POST_NOTIFICATIONS`, размытие только API 31+, `Process.killProcess` при сбросе, `queryIntentActivities` для per-app, `libv2ray.checkVersionX()`.
7. **Мёртвый код, не переносить**: S:1387–1394 (пустой блок), `RuleTag`/`parseRules` (T:598–648), `saveVpnMode/loadVpnMode` (DS:195–205), ключи `"interface"`/`"notification"` в `toggleSection`.
8. **Расхождение комментария и кода**: DS:159 «по умолчанию — все» строки уведомления, фактически все `false`.
9. Тексты в `LogsScreen`, `DevScreen`, `AssistantScreen` **захардкожены по-русски** (не в strings.xml) — решить при локализации.
