package xbar.desktop.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xbar.desktop.data.Settings
import xbar.desktop.model.AppModel
import xbar.desktop.model.Managed
import xbar.desktop.model.SettingsMerge
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.Strings
import xbar.desktop.ui.components.StarfieldBackground
import xbar.desktop.ui.theme.settingsTheme
import xbar.desktop.win.InstalledApps
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** Вложенные экраны настроек — как enum TunnelScreen в Android TunnelScreens.kt. */
enum class TunnelScreen { INBOUNDS, VPN, MUX, PER_APP, ROUTING, PING, BACKGROUND }

// ---------------------------------------------------------------- общие элементы

/** Оболочка вложенного экрана: звёздный фон, прозрачный Scaffold, TopAppBar с «Назад». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScreenScaffold(
    settings: Settings,
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        StarfieldBackground(settingsTheme(settings), Modifier.fillMaxSize())
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = { GradientTitle(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = Strings.back)
                        }
                    },
                    actions = actions,
                )
            },
        ) { padding -> content(padding) }
    }
}

/** Заголовок TopAppBar с градиентом primary → tertiary (GradientTitle эталона). */
@Composable
internal fun GradientTitle(text: String) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleLarge.copy(
            brush = Brush.linearGradient(listOf(colors.primary, colors.tertiary))
        ),
    )
}

/** Карточка вложенного экрана: радиус 16 dp, поверхность 0.9, внутренние 16/10. */
@Composable
internal fun TunnelCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            // Карточка полупрозрачная: цвет текста задаём явно, иначе он унаследован от светлой темы.
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
internal fun TunnelSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
internal fun TunnelSwitchRow(
    title: String,
    note: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (!note.isNullOrBlank()) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun TunnelInfoRow(title: String, note: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun TunnelTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
    )
}

/** Ряд чипов выбора; выбранный чип помечен галочкой. */
@Composable
internal fun TunnelChoiceRow(
    title: String?,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) },
                    leadingIcon = if (selected == value) {
                        { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                )
            }
        }
    }
}

/** Радио-строка с пояснением: заголовок и подпись слева, RadioButton справа. */
@Composable
internal fun TunnelRadioRow(
    title: String,
    note: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (note.isNotBlank()) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        RadioButton(selected = selected, onClick = onSelect)
    }
}

/** Строка выбора режима (RadioButton слева) — ModeRow эталона. */
@Composable
internal fun TunnelModeRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Выбор файла картинки для фона; возвращает путь или null. */
private fun pickImageFile(): String? {
    val chooser = JFileChooser().apply {
        dialogTitle = "Выбрать картинку"
        fileFilter = FileNameExtensionFilter("Изображения", "png", "jpg", "jpeg", "webp", "gif", "bmp")
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        chooser.selectedFile?.absolutePath
    } else {
        null
    }
}

// ---------------------------------------------------------------- Inbounds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboundsScreen(model: AppModel, onBack: () -> Unit) {
    val settings = model.settings
    var socksPort by remember { mutableStateOf(settings.socksPort.toString()) }
    var auth by remember { mutableStateOf(settings.socksAuth) }
    var socksUser by remember { mutableStateOf(settings.socksUser) }
    var socksPass by remember { mutableStateOf(settings.socksPassword) }
    var httpOn by remember { mutableStateOf(settings.httpInbound) }
    var httpPort by remember { mutableStateOf(settings.httpPort.toString()) }

    fun save() {
        val socks = socksPort.toIntOrNull()?.coerceIn(1, 65535) ?: 10808
        val http = httpPort.toIntOrNull()?.coerceIn(1, 65535) ?: 10809
        socksPort = socks.toString()
        httpPort = http.toString()
        model.updateSettings {
            it.copy(
                socksPort = socks,
                socksAuth = auth,
                socksUser = socksUser,
                socksPassword = socksPass,
                httpInbound = httpOn,
                httpPort = http,
            )
        }
    }

    ScreenScaffold(
        settings = model.settings,
        title = "Inbounds",
        onBack = onBack,
        actions = { TextButton(onClick = { save() }) { Text(Strings.save) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelSectionTitle("SOCKS")
            TunnelCard {
                TunnelTextField("Порт SOCKS5", socksPort, { socksPort = it }, KeyboardType.Number)
                TunnelSwitchRow(
                    "Режим авторизации",
                    "Требовать логин и пароль у локальных подключений",
                    auth,
                ) { auth = it }
                if (auth) {
                    TunnelTextField("Пользователь", socksUser, { socksUser = it }, KeyboardType.Text)
                    TunnelTextField("Пароль", socksPass, { socksPass = it }, KeyboardType.Password, password = true)
                    Text(
                        text = "Логин и пароль защищают локальный SOCKS5; туннель подставляет их автоматически.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            TunnelSectionTitle("HTTP")
            TunnelCard {
                TunnelSwitchRow(
                    "Включить HTTP inbound",
                    "Прокси для браузеров без SOCKS",
                    httpOn,
                ) { httpOn = it }
                if (httpOn) {
                    TunnelTextField("Порт HTTP", httpPort, { httpPort = it }, KeyboardType.Number)
                }
            }

            Text(
                text = "Меняется только локальный inbound ядра. Трафик вне VPN-туннеля не затрагивается.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- Настройки VPN

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnSettingsScreen(model: AppModel, onBack: () -> Unit) {
    val settings = model.settings
    var dnsLocal by remember { mutableStateOf(settings.dnsLocal) }
    var dnsJson by remember { mutableStateOf(settings.dnsJson) }
    var dnsIp by remember { mutableStateOf(settings.dnsIp) }
    var dnsDoh by remember { mutableStateOf(settings.dnsDoh) }
    var sniffing by remember { mutableStateOf(settings.sniffing) }

    fun save() {
        model.updateSettings {
            it.copy(
                dnsLocal = dnsLocal,
                dnsJson = dnsJson,
                dnsIp = dnsIp.trim(),
                dnsDoh = dnsDoh.trim(),
                sniffing = sniffing,
            )
        }
    }

    ScreenScaffold(
        settings = model.settings,
        title = "Настройки VPN",
        onBack = onBack,
        actions = { TextButton(onClick = { save() }) { Text(Strings.save) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelSectionTitle("DNS")
            TunnelCard {
                TunnelSwitchRow("Локальная DNS-заглушка", "Резолвинг внутри устройства", dnsLocal) { dnsLocal = it }
                TunnelSwitchRow("DNS из конфига подписки", "Уважать dns-блок панели", dnsJson) { dnsJson = it }
                if (!dnsJson) {
                    TunnelTextField("DNS сервер", dnsIp, { dnsIp = it }, KeyboardType.Uri)
                    TunnelTextField("DNS over HTTPS", dnsDoh, { dnsDoh = it }, KeyboardType.Uri)
                }
            }

            TunnelSectionTitle("Пакеты и маршруты")
            TunnelCard {
                TunnelSwitchRow("Анализ пакетов", "Sniffing: домены для правил", sniffing) { sniffing = it }
                TunnelInfoRow(
                    title = "Исключённые маршруты",
                    note = model.providers.firstOrNull()?.param(Managed.EXCLUDE_ROUTES) ?: "не заданы",
                )
            }

            Text(
                text = "Меняйте, только если понимаете назначение.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- Mux

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuxScreen(model: AppModel, onBack: () -> Unit) {
    val settings = model.settings
    var enabled by remember { mutableStateOf(settings.mux) }
    var tcp by remember { mutableStateOf(settings.muxTcp.toString()) }
    var xudp by remember { mutableStateOf(settings.muxXudp.toString()) }
    var quic by remember { mutableStateOf(settings.muxQuic) }

    fun save() {
        val tcpValue = tcp.toIntOrNull()?.coerceIn(-1, 1024) ?: 8
        val xudpValue = xudp.toIntOrNull()?.coerceIn(-1, 1024) ?: 8
        tcp = tcpValue.toString()
        xudp = xudpValue.toString()
        model.updateSettings {
            it.copy(mux = enabled, muxTcp = tcpValue, muxXudp = xudpValue, muxQuic = quic)
        }
    }

    ScreenScaffold(
        settings = model.settings,
        title = "Mux",
        onBack = onBack,
        actions = { TextButton(onClick = { save() }) { Text(Strings.save) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelCard {
                TunnelSwitchRow("Использовать Mux", null, enabled) { enabled = it }
            }
            Text(
                text = "Объединяет несколько соединений в одно и снижает накладные расходы на TLS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TunnelSectionTitle("Параметры")
            TunnelCard {
                TunnelTextField("TCP-соединения", tcp, { tcp = it }, KeyboardType.Number)
                TunnelTextField("XUDP-соединения", xudp, { xudp = it }, KeyboardType.Number)
                TunnelChoiceRow(
                    title = "Обработка QUIC",
                    options = listOf(
                        "skip" to "skip",
                        "reject" to "reject",
                        "accept" to "accept",
                    ),
                    selected = quic,
                    onSelect = { quic = it },
                )
                Text(
                    text = "Диапазон значений: −1…1024. Значение −1 — авто.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Прокси для приложений

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppProxyScreen(model: AppModel, onBack: () -> Unit) {
    // Маршрутизация по процессу есть только в Windows: на Linux список приложений
    // не читаем (InstalledApps — PowerShell) и режимы не показываем.
    if (!Platforms.current.perAppProxySupported) {
        ScreenScaffold(settings = model.settings, title = "Прокси для приложений", onBack = onBack) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TunnelCard {
                    Text(
                        text = "Прокси для приложений пока поддерживается только в Windows. " +
                            "В Linux приложения направляются в туннель целиком.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    var tab by remember { mutableStateOf("vpn") }
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledApps.App>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val vpn = model.settings.perAppVpnList
    val direct = model.settings.perAppDirectList
    val selected = if (tab == "vpn") vpn.toSet() else direct.toSet()

    LaunchedEffect(Unit) {
        apps = InstalledApps.catalog((model.settings.perAppVpnList + model.settings.perAppDirectList).toSet())
        loading = false
    }

    fun toggleApp(key: String) {
        model.updateSettings {
            if (tab == "vpn") {
                val list = it.perAppVpnList.toMutableList()
                if (!list.remove(key)) list += key
                it.copy(
                    perAppVpnList = list.sorted(),
                    perAppDirectList = it.perAppDirectList - key,
                    perAppChosen = true,
                )
            } else {
                val list = it.perAppDirectList.toMutableList()
                if (!list.remove(key)) list += key
                it.copy(
                    perAppDirectList = list.sorted(),
                    perAppVpnList = it.perAppVpnList - key,
                    perAppChosen = true,
                )
            }
        }
    }

    fun selectAllShown(keys: Set<String>) {
        model.updateSettings {
            if (tab == "vpn") {
                it.copy(
                    perAppVpnList = (it.perAppVpnList + keys).distinct().sorted(),
                    perAppDirectList = it.perAppDirectList.filterNot { key -> key in keys },
                    perAppChosen = true,
                )
            } else {
                it.copy(
                    perAppDirectList = (it.perAppDirectList + keys).distinct().sorted(),
                    perAppVpnList = it.perAppVpnList.filterNot { key -> key in keys },
                    perAppChosen = true,
                )
            }
        }
    }

    fun clearCurrent() {
        model.updateSettings {
            if (tab == "vpn") it.copy(perAppVpnList = emptyList(), perAppChosen = true)
            else it.copy(perAppDirectList = emptyList(), perAppChosen = true)
        }
    }

    val shown = remember(query, apps) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) apps
        else apps.filter {
            it.label.contains(trimmed, ignoreCase = true) || it.key.contains(trimmed, ignoreCase = true)
        }
    }

    ScreenScaffold(settings = model.settings, title = "Прокси для приложений", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelCard {
                TunnelChoiceRow(
                    title = null,
                    options = listOf(
                        "vpn" to "Через VPN",
                        "direct" to "Напрямую",
                    ),
                    selected = tab,
                    onSelect = { tab = it },
                )
                Text(
                    text = "Через VPN — только отмеченные приложения идут через VPN, остальные — напрямую. " +
                        "Напрямую — отмеченные приложения идут напрямую, остальные — через VPN. " +
                        "Если заполнены оба списка, действует список «Через VPN».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Через VPN: " + vpn.size + " · Напрямую: " + direct.size,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { selectAllShown(shown.map { it.key }.toSet()) }) {
                        Text("Выбрать все")
                    }
                    TextButton(onClick = { clearCurrent() }) {
                        Text("Снять выбор")
                    }
                }
                Text(
                    text = if (model.settings.useTun) {
                        "Применяется в режиме TUN правилами ядра по имени процесса. Сопоставление работает для установленных соединений."
                    } else {
                        "Список применится при включении TUN: в режиме прокси ядро не видит процессы."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Поиск приложения") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )
            when {
                loading -> Text(
                    text = "Читаю список приложений…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                shown.isEmpty() -> Text(
                    text = if (apps.isEmpty()) "Программы не найдены" else "Ничего не найдено",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                        items(shown.take(MAX_LISTED)) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { toggleApp(app.key) }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = app.key in selected,
                                    onCheckedChange = { toggleApp(app.key) },
                                )
                                Column(Modifier.padding(start = 4.dp).weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = app.key + (if (app.missing) " · не найдено на этом ПК" else "") +
                                            (if (app.source == InstalledApps.Source.RUNNING) " · запущено" else ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (shown.size > MAX_LISTED) {
                        Text(
                            text = "Показаны первые " + MAX_LISTED + " приложений — уточните поиск.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_LISTED = 200

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutingScreen(model: AppModel, onBack: () -> Unit) {
    val custom = "custom"
    val stored = model.settings.routingUa
    var choice by remember {
        mutableStateOf(if (stored in listOf("chrome-android", "xray", "v2rayNG")) stored else custom)
    }
    var customValue by remember {
        mutableStateOf(if (stored in listOf("chrome-android", "xray", "v2rayNG")) "" else stored)
    }

    fun save() {
        val value = if (choice == custom) customValue.trim() else choice
        model.updateSettings { it.copy(routingUa = value) }
    }

    ScreenScaffold(
        settings = model.settings,
        title = "Маршрутизация",
        onBack = onBack,
        actions = { TextButton(onClick = { save() }) { Text(Strings.save) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelCard {
                TunnelChoiceRow(
                    title = "User-Agent",
                    options = listOf(
                        "chrome-android" to "chrome-android",
                        "xray" to "xray",
                        "v2rayNG" to "v2rayNG",
                        custom to "Свой",
                    ),
                    selected = choice,
                    onSelect = { choice = it },
                )
                if (choice == custom) {
                    TunnelTextField(
                        label = "Своё значение User-Agent",
                        value = customValue,
                        onValueChange = { customValue = it },
                        keyboardType = KeyboardType.Text,
                    )
                }
                Text(
                    text = "Подставляется в HTTP-запросы пинга и проверки соединения.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Пинг

private data class PingOption(val value: String, val title: String, val note: String)

private val PING_METHODS = listOf(
    PingOption("proxy-head", "Через прокси (HEAD)", "HTTP HEAD-запрос через прокси — как в оригинальном клиенте"),
    PingOption("proxy-get", "Через прокси (GET)", "HTTP GET-запрос через прокси"),
    PingOption("tcp", "TCP", "TCP-соединение с узлом напрямую"),
    PingOption("icmp", "ICMP", "Системный ping (ICMP echo) без прокси"),
    PingOption("tunnel", "Через активный туннель", "Замер через уже подключённый прокси"),
)

private val VIA_PROXY_MODES = listOf(
    PingOption("double", "Double", "Два запроса, берётся лучший"),
    PingOption("keepalive", "KeepAlive", "Один запрос по уже установленному TLS"),
)

private const val DEFAULT_PING_URL = "https://www.gstatic.com/generate_204"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PingSettingsScreen(model: AppModel, onBack: () -> Unit) {
    val settings = model.settings
    // Пока пользователь не выбрал тип пинга сам, действует ping-type подписки — показываем эффективный.
    val subPingMethod = model.providers.firstNotNullOfOrNull { provider ->
        provider.param(Managed.PING_TYPE)?.takeIf { provider.isParamEnabled(Managed.PING_TYPE) }
    }
    var method by remember {
        mutableStateOf(
            SettingsMerge.pingMethod(
                settings.pingMethod.takeIf { settings.pingMethodExplicit },
                subPingMethod,
                settings.pingMethod,
            ),
        )
    }
    var viaProxy by remember { mutableStateOf(settings.pingViaproxyMode) }
    var timeout by remember { mutableStateOf(settings.pingTimeout.toFloat()) }
    var testUrl by remember { mutableStateOf(settings.pingUrl) }
    var result by remember { mutableStateOf(settings.pingResult) }

    fun save() {
        model.updateSettings {
            it.copy(
                pingMethod = method,
                pingViaproxyMode = viaProxy,
                pingTimeout = timeout.toInt().coerceIn(5, 15),
                pingUrl = testUrl.trim(),
                pingResult = result,
                // Тип и вид пинга фиксируются только явным выбором в радиокнопках ниже.
            )
        }
    }

    ScreenScaffold(
        settings = model.settings,
        title = "Пинг",
        onBack = onBack,
        actions = {
            TextButton(onClick = { save(); onBack() }) { Text(Strings.save) }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelSectionTitle("Тип пинга")
            TunnelCard {
                PING_METHODS.forEach { option ->
                    TunnelRadioRow(option.title, option.note, method == option.value) {
                        method = option.value
                        model.updateSettings { it.copy(pingMethod = option.value, pingMethodExplicit = true) }
                    }
                }
            }

            TunnelSectionTitle("Режим (via Proxy)")
            TunnelCard {
                VIA_PROXY_MODES.forEach { option ->
                    TunnelRadioRow(option.title, option.note, viaProxy == option.value) {
                        viaProxy = option.value
                        model.updateSettings { it.copy(pingViaproxyMode = option.value) }
                    }
                }
            }

            TunnelSectionTitle("Тайм-аут прокси-пинга")
            TunnelCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Тайм-аут прокси-пинга",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = timeout.toInt().toString() + " сек",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = timeout,
                    onValueChange = { timeout = it },
                    onValueChangeFinished = {
                        model.updateSettings { it.copy(pingTimeout = timeout.toInt().coerceIn(5, 15)) }
                    },
                    valueRange = 5f..15f,
                    steps = 9,
                )
            }

            TunnelSectionTitle("Настройки URL-теста")
            TunnelCard {
                TunnelTextField("URL для проверки", testUrl, { testUrl = it }, KeyboardType.Uri)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        testUrl = DEFAULT_PING_URL
                        model.updateSettings { it.copy(pingUrl = DEFAULT_PING_URL) }
                    }) {
                        Text("Сбросить")
                    }
                }
            }

            TunnelSectionTitle("Результат пинга")
            TunnelCard {
                TunnelRadioRow("Время", "", result == "time") {
                    result = "time"
                    model.updateSettings { it.copy(pingResult = "time", pingResultExplicit = true) }
                }
                TunnelRadioRow("Иконка", "", result == "icon") {
                    result = "icon"
                    model.updateSettings { it.copy(pingResult = "icon", pingResultExplicit = true) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Фон приложения

private const val MODE_DEFAULT = "default"
private const val MODE_ACCENT = "accent"
private const val MODE_CUSTOM = "custom"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundScreen(model: AppModel, onBack: () -> Unit) {
    val settings = model.settings
    var dim by remember { mutableStateOf(settings.backgroundDim) }
    val image = settings.backgroundImage

    fun chooseImage() {
        val path = pickImageFile() ?: return
        model.updateSettings { it.copy(backgroundMode = MODE_CUSTOM, backgroundImage = path) }
    }

    fun selectMode(value: String) {
        if (value == MODE_CUSTOM && image.isNullOrBlank()) {
            chooseImage()
            return
        }
        model.updateSettings { it.copy(backgroundMode = value) }
    }

    ScreenScaffold(settings = model.settings, title = "Фон приложения", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelSectionTitle("Режим фона")
            TunnelCard {
                TunnelModeRow("Градиент темы", settings.backgroundMode == MODE_DEFAULT) { selectMode(MODE_DEFAULT) }
                TunnelModeRow("Акцентные цвета", settings.backgroundMode == MODE_ACCENT) { selectMode(MODE_ACCENT) }
                TunnelModeRow("Своя картинка", settings.backgroundMode == MODE_CUSTOM) { selectMode(MODE_CUSTOM) }
            }

            TunnelSectionTitle("Картинка")
            TunnelCard {
                Text(
                    text = image?.takeIf { it.isNotBlank() } ?: "Картинка не выбрана",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(onClick = { chooseImage() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Выбрать картинку")
                }
            }

            TunnelSectionTitle("Настройки картинки")
            TunnelCard {
                Text(text = "Затемнение", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = dim,
                    onValueChange = { dim = it },
                    onValueChangeFinished = {
                        model.updateSettings { it.copy(backgroundDim = dim) }
                    },
                    valueRange = 0f..0.8f,
                    enabled = settings.backgroundMode == MODE_CUSTOM,
                )
            }

            TextButton(
                onClick = {
                    dim = 0.45f
                    model.updateSettings {
                        it.copy(backgroundMode = MODE_DEFAULT, backgroundImage = null, backgroundDim = 0.45f)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Сбросить фон")
            }
        }
    }
}
