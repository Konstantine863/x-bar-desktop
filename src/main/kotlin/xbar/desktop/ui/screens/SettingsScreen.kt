package xbar.desktop.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xbar.desktop.data.AppLog
import xbar.desktop.data.HwidStore
import xbar.desktop.model.AppModel
import xbar.desktop.model.Features
import xbar.desktop.model.Managed
import xbar.desktop.model.SettingsMerge
import xbar.desktop.platform.OperationResult
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.AppVersion
import xbar.desktop.ui.Strings
import xbar.desktop.ui.theme.Theme
import xbar.desktop.ui.theme.allThemes
import xbar.desktop.ui.theme.textColorPresets
import xbar.desktop.ui.theme.themeByName
import java.io.File
import javax.swing.JFileChooser
import kotlin.math.abs

private const val DEV_CODE = "68680648"
private const val DEV_TAPS_REQUIRED = 10

internal const val THIRD_PARTY_NOTICES_FALLBACK =
    "Текст сторонних лицензий недоступен: ресурс THIRD_PARTY_NOTICES.txt не найден в сборке."

/** Читает /THIRD_PARTY_NOTICES.txt из classpath (UTF-8); при отсутствии или ошибке — понятный fallback. */
internal fun thirdPartyNoticesText(stream: java.io.InputStream?): String =
    runCatching { stream?.use { it.readBytes().toString(Charsets.UTF_8) }?.takeIf { it.isNotBlank() } }
        .getOrNull() ?: THIRD_PARTY_NOTICES_FALLBACK

@Composable
fun SettingsScreen(
    model: AppModel,
    onBack: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenAssistant: () -> Unit,
) {
    var screen by remember { mutableStateOf<TunnelScreen?>(null) }
    val current = screen
    if (current != null) {
        val back: () -> Unit = { screen = null }
        when (current) {
            TunnelScreen.INBOUNDS -> InboundsScreen(model, back)
            TunnelScreen.VPN -> VpnSettingsScreen(model, back)
            TunnelScreen.MUX -> MuxScreen(model, back)
            TunnelScreen.PER_APP -> AppProxyScreen(model, back)
            TunnelScreen.ROUTING -> RoutingScreen(model, back)
            TunnelScreen.PING -> PingSettingsScreen(model, back)
            TunnelScreen.BACKGROUND -> BackgroundScreen(model, back)
        }
    } else {
        SettingsContent(model, onBack, onOpenLogs, onOpenDev, onOpenAssistant) { screen = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsContent(
    model: AppModel,
    onBack: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenTunnel: (TunnelScreen) -> Unit,
) {
    val settings = model.settings
    // Разделы свёрнуты по умолчанию: раскрывается только нужный.
    var expandedSections by remember { mutableStateOf(setOf<String>()) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showDevDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var devCode by remember { mutableStateOf("") }
    var aboutClicks by remember { mutableIntStateOf(0) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showFragmentDialog by remember { mutableStateOf(false) }
    var fragmentPacketsDraft by remember { mutableStateOf("") }
    var fragmentLengthDraft by remember { mutableStateOf("") }
    var fragmentIntervalDraft by remember { mutableStateOf("") }

    fun toggleSection(key: String) {
        expandedSections = if (key in expandedSections) expandedSections - key else expandedSections + key
    }

    fun exportBackup() {
        val chooser = JFileChooser().apply {
            dialogTitle = "Экспорт настроек X-BAR"
            selectedFile = File("barcom-backup.json")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return
        chooser.selectedFile?.let { model.exportBackup(it) }
    }

    fun importBackup() {
        val chooser = JFileChooser().apply { dialogTitle = "Импорт настроек X-BAR" }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return
        chooser.selectedFile?.let { model.importBackup(it) }
    }

    // 10 подряд нажатий на «О приложении»; пауза 3 с обнуляет счётчик.
    LaunchedEffect(aboutClicks) {
        if (aboutClicks > 0) {
            delay(3000)
            aboutClicks = 0
        }
    }

    @Composable
    fun Section(key: String, title: String, content: @Composable () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { toggleSection(key) }
                .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val style = MaterialTheme.typography.titleSmall
            Text(
                text = title,
                style = style.copy(fontSize = style.fontSize * 2f, lineHeight = style.lineHeight * 2f),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (key in expandedSections) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        // Без expand/shrink-анимации: при ней старые строки «наползают» на новые.
        if (key in expandedSections) content()
    }

    val theme = themeByName(settings.theme)
    val backgroundNote = when (settings.backgroundMode) {
        "custom" -> "Своя картинка"
        "accent" -> "Акцентные цвета"
        else -> "Градиент темы"
    }

    ScreenScaffold(settings = settings, title = "Настройки", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("app", "Настройки приложения") {
                SettingsSectionTitle("Интерфейс")
                SettingsCard {
                    SettingsSwitchRow(
                        title = "Тёмная тема",
                        note = "Тёмное оформление интерфейса",
                        checked = settings.darkTheme,
                    ) { checked -> model.updateSettings { s -> s.copy(darkTheme = checked) } }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showThemeDialog = true }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Palette, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Выбор темы", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = theme.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Размер шрифта", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                0.9f to "Мелкий",
                                1f to "Обычный",
                                1.15f to "Крупный",
                                1.3f to "Очень крупный",
                            ).forEach { (scale, label) ->
                                FilterChip(
                                    selected = abs(settings.fontScale - scale) < 0.01f,
                                    onClick = { model.updateSettings { s -> s.copy(fontScale = scale) } },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Фиксация окна",
                        note = "Окно остаётся поверх остальных окон",
                        checked = settings.windowPinned,
                    ) { checked -> model.updateSettings { s -> s.copy(windowPinned = checked) } }
                    HorizontalDivider()
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Размер окна", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                "small" to "Маленькое",
                                "medium" to "Среднее",
                                "large" to "Большое",
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.windowSize == mode,
                                    onClick = { model.updateSettings { s -> s.copy(windowSize = mode) } },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    TextColorSelector(
                        title = "Цвет шрифта на главной странице",
                        selected = settings.textColorMain?.toLongOrNull(16),
                    ) { color -> model.updateSettings { s -> s.copy(textColorMain = color) } }
                    HorizontalDivider()
                    TextColorSelector(
                        title = "Цвет шрифта в меню",
                        selected = settings.textColorMenu?.toLongOrNull(16),
                    ) { color -> model.updateSettings { s -> s.copy(textColorMenu = color) } }
                    HorizontalDivider()
                    SettingsNavigateRow(title = "Фон", note = backgroundNote) {
                        onOpenTunnel(TunnelScreen.BACKGROUND)
                    }
                }

                SettingsSectionTitle("Поведение")
                SettingsCard {
                    // Автозапуск живёт в ОС (реестр Windows / XDG-файл Linux), а не только в профиле:
                    // начальное состояние читаем у платформы, переключение применяем и откатываем при отказе.
                    val platform = remember { Platforms.current }
                    var autoStart by remember { mutableStateOf(platform.autostartEnabled()) }
                    SettingsSwitchRow(
                        title = "Автозапуск",
                        note = "Запускать прокси при загрузке устройства",
                        checked = autoStart,
                    ) { checked ->
                        val previous = autoStart
                        model.updateSettings { s -> s.copy(autoStart = checked) }
                        val result = runCatching { platform.setAutostart(checked) }
                            .getOrElse { OperationResult(false, it.message ?: "Автозапуск не изменён") }
                        if (result.ok) {
                            autoStart = checked
                        } else {
                            autoStart = previous
                            model.updateSettings { s -> s.copy(autoStart = previous) }
                            model.toast = result.message ?: "Автозапуск не изменён"
                        }
                    }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Сторожевой таймер",
                        note = "Переподключаться, если трафик перестал идти (30 секунд без движения)",
                        checked = settings.watchdog,
                    ) { checked -> model.updateSettings { s -> s.copy(watchdog = checked) } }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Скрывать кнопку подключения",
                        note = "Оставить только строки подключений — подключение по нажатию на них",
                        checked = settings.hideConnectButton,
                    ) { checked -> model.updateSettings { s -> s.copy(hideConnectButton = checked) } }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Сворачивать в трей",
                        note = "Кнопка закрытия окна прячет X-BAR в трей, не завершая приложение",
                        checked = settings.closeToTray,
                    ) { checked -> model.updateSettings { s -> s.copy(closeToTray = checked) } }
                }

                SettingsSectionTitle("Резервная копия")
                SettingsCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { exportBackup() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Экспорт настроек")
                        }
                        OutlinedButton(onClick = { importBackup() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Импорт из файла")
                        }
                        Text(
                            text = "Подписки и узлы останутся; копия переносит настройки между устройствами.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Section("subs", "Подписки") {
                SettingsCard {
                    val transmittedKeys = Features.ORDER.filter { key ->
                        model.providers.any { it.featureTransmitted(key) }
                    }
                    transmittedKeys.forEachIndexed { index, key ->
                        val label = featureLabel(key) ?: return@forEachIndexed
                        if (index > 0) HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "передано подпиской",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = model.providers.any { it.isFeatureEnabled(key) },
                                onCheckedChange = { checked -> model.setFeatureEnabled(key, checked) },
                            )
                        }
                    }

                    if (transmittedKeys.isNotEmpty()) HorizontalDivider()

                    val subSort = if (settings.sortTypeExplicit) {
                        null
                    } else {
                        model.providers.firstNotNullOfOrNull { provider ->
                            provider.param(Managed.SUBSCRIPTIONS_SORT_TYPE)
                                ?.takeIf { provider.isParamEnabled(Managed.SUBSCRIPTIONS_SORT_TYPE) }
                                ?.let(SettingsMerge::subscriptionSort)
                        }
                    }
                    val effectiveSort = SettingsMerge.sortType(
                        settings.sortType.takeIf { settings.sortTypeExplicit },
                        subSort,
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Сортировка", style = MaterialTheme.typography.bodyLarge)
                        if (subSort != null) {
                            Text(
                                text = "из подписки: " + subSort,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        listOf(
                            "without" to "Без сортировки",
                            "alphabet" to "По алфавиту",
                            "ping" to "По пингу",
                        ).forEach { (value, label) ->
                            SettingsRadioRow(title = label, selected = effectiveSort == value) {
                                model.updateSettings { s -> s.copy(sortType = value, sortTypeExplicit = true) }
                            }
                        }
                    }

                    HorizontalDivider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Тайминг автообновления", style = MaterialTheme.typography.bodyLarge)
                        // Интервал из подписки может быть вне списка — тогда выбран пункт «Из подписки».
                        val autoInterval = settings.autoUpdateMinutes
                            .takeIf { it == 15 || it == 60 || it == 240 } ?: 0
                        listOf(
                            0 to "Из подписки",
                            15 to "Каждые 15 минут",
                            60 to "Каждый час",
                            240 to "Каждые 4 часа",
                        ).forEach { (minutes, label) ->
                            SettingsRadioRow(title = label, selected = autoInterval == minutes) {
                                model.updateSettings { s -> s.copy(autoUpdateMinutes = minutes) }
                            }
                        }
                    }

                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Сворачивать провайдеров",
                        note = "Показывать провайдеров в списке свёрнутыми",
                        checked = settings.collapseProviders,
                    ) { checked -> model.updateSettings { s -> s.copy(collapseProviders = checked, collapseProvidersExplicit = true) } }
                }

                val applicable = Managed.ORDER.filter { key ->
                    key in Managed.APPLIED && model.providers.any { provider ->
                        provider.param(key)?.let { raw -> paramIsBooleanLike(raw) } == true
                    }
                }
                Managed.Category.ORDER
                    .filter { it != Managed.Category.CONNECTION }
                    .forEach { category ->
                        val keys = applicable.filter { Managed.category(it) == category }
                        if (keys.isNotEmpty()) {
                            SettingsSectionTitle(categoryTitle(category))
                            SettingsCard {
                                keys.forEachIndexed { index, key ->
                                    val label = Managed.label(key) ?: return@forEachIndexed
                                    if (index > 0) HorizontalDivider()
                                    SettingsSwitchRow(
                                        title = label,
                                        note = null,
                                        checked = model.providers.any { it.isParamEnabled(key) },
                                    ) { checked -> model.setParamEnabled(key, checked) }
                                }
                            }
                        }
                    }
            }

            Section("ping", "Проверка пинга") {
                SettingsCard {
                    val methodLabel = when (settings.pingMethod) {
                        "proxy-get" -> "Через прокси (GET)"
                        "tcp" -> "TCP"
                        "icmp" -> "ICMP"
                        "tunnel" -> "Через активный туннель"
                        else -> "Через прокси (HEAD)"
                    }
                    val modeLabel = if (settings.pingViaproxyMode == "keepalive") "KeepAlive" else "Double"
                    SettingsNavigateRow(
                        title = "Пинг",
                        note = methodLabel + " · " + modeLabel + " · " + settings.pingTimeout + " с",
                    ) { onOpenTunnel(TunnelScreen.PING) }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Пинг при открытии",
                        note = "Пинговать узлы при открытии списка серверов",
                        checked = settings.pingOnOpen,
                    ) { checked -> model.updateSettings { s -> s.copy(pingOnOpen = checked) } }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Пинг при запуске",
                        note = "Пинговать узлы при старте приложения",
                        checked = settings.pingOnStartup,
                    ) { checked -> model.updateSettings { s -> s.copy(pingOnStartup = checked) } }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Пинг при включении",
                        note = "Пинговать узлы, когда туннель подключился",
                        checked = settings.pingOnConnect,
                    ) { checked -> model.updateSettings { s -> s.copy(pingOnConnect = checked) } }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Пинг при обновлении подписки",
                        note = "Пинговать узлы после успешного обновления подписки",
                        checked = settings.pingOnUpdate,
                    ) { checked -> model.updateSettings { s -> s.copy(pingOnUpdate = checked) } }
                }
            }

            Section("tunnel", "Настройки туннеля") {
                SettingsCard {
                    val perAppNote = if (settings.perAppVpnList.isEmpty() && settings.perAppDirectList.isEmpty()) {
                        "Выкл · все приложения"
                    } else {
                        "Через VPN: " + settings.perAppVpnList.size +
                            " · Напрямую: " + settings.perAppDirectList.size
                    }
                    SettingsNavigateRow(
                        title = "Маршрутизация",
                        note = "Правила Proxy / Direct / Block",
                    ) { onOpenTunnel(TunnelScreen.ROUTING) }
                    HorizontalDivider()
                    SettingsNavigateRow(title = "Прокси для приложений", note = perAppNote) {
                        onOpenTunnel(TunnelScreen.PER_APP)
                    }
                    HorizontalDivider()
                    Box(modifier = Modifier.clickable { onOpenTunnel(TunnelScreen.MUX) }) {
                        SettingsSwitchRow(
                            title = "Использовать Mux",
                            note = "TCP " + settings.muxTcp + " · XUDP " + settings.muxXudp + " · QUIC " + settings.muxQuic,
                            checked = settings.mux,
                        ) { checked -> model.updateSettings { s -> s.copy(mux = checked) } }
                    }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Фрагментирование",
                        note = "Дробить TLS-хендшейк",
                        checked = settings.fragment,
                    ) { checked -> model.updateSettings { s -> s.copy(fragment = checked) } }
                    if (settings.fragment) {
                        HorizontalDivider()
                        SettingsNavigateRow(
                            title = "Параметры фрагментации",
                            note = settings.fragmentPackets + " · " + settings.fragmentLength +
                                " байт · " + settings.fragmentInterval + " мс",
                        ) {
                            fragmentPacketsDraft = settings.fragmentPackets
                            fragmentLengthDraft = settings.fragmentLength
                            fragmentIntervalDraft = settings.fragmentInterval
                            showFragmentDialog = true
                        }
                    }
                    HorizontalDivider()
                    SettingsNavigateRow(
                        title = "Inbounds",
                        note = "SOCKS " + settings.socksPort + " · HTTP " +
                            (if (settings.httpInbound) settings.httpPort.toString() else "выкл"),
                    ) { onOpenTunnel(TunnelScreen.INBOUNDS) }
                    HorizontalDivider()
                    SettingsNavigateRow(
                        title = "Настройки VPN",
                        note = "DNS, анализ пакетов, маршруты",
                    ) { onOpenTunnel(TunnelScreen.VPN) }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Разрешить подключения из LAN",
                        note = "Другие устройства через этот компьютер",
                        checked = settings.lan,
                    ) { checked -> model.updateSettings { s -> s.copy(lan = checked) } }
                }

                val applicable = Managed.ORDER.filter { key ->
                    key in Managed.APPLIED && model.providers.any { provider ->
                        provider.param(key)?.let { raw -> paramIsBooleanLike(raw) } == true
                    }
                }
                val connKeys = applicable.filter { Managed.category(it) == Managed.Category.CONNECTION }
                if (connKeys.isNotEmpty()) {
                    SettingsSectionTitle("Соединение")
                    SettingsCard {
                        connKeys.forEachIndexed { index, key ->
                            val label = Managed.label(key) ?: return@forEachIndexed
                            if (index > 0) HorizontalDivider()
                            SettingsSwitchRow(
                                title = label,
                                note = null,
                                checked = model.providers.any { it.isParamEnabled(key) },
                            ) { checked -> model.setParamEnabled(key, checked) }
                        }
                    }
                }
            }

            Section("assistant", "Помощник") {
                SettingsCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = onOpenAssistant, modifier = Modifier.fillMaxWidth()) {
                            Text("Открыть помощника")
                        }
                        Text(
                            text = "Анализ блокировок по журналу и настройкам. Локальную модель можно " +
                                "скачать на этом экране — в сборку она не входит.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Section("about", "О приложении") {
                SettingsCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                aboutClicks++
                                if (aboutClicks >= DEV_TAPS_REQUIRED) {
                                    aboutClicks = 0
                                    devCode = ""
                                    showDevDialog = true
                                }
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(Strings.appForPlatform(Platforms.current.osLabel), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Версия " + AppVersion.VERSION,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Ядро: " + AppVersion.CORE,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "HWID: " + (HwidStore.value ?: "…"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider()
                    AboutLinkRow("Проект на GitHub", "https://github.com/Konstantine863/x-bar-desktop")
                    HorizontalDivider()
                    AboutLinkRow("Релизы и обновления", "https://github.com/Konstantine863/x-bar-desktop/releases/latest")
                    HorizontalDivider()
                    SettingsNavigateRow(title = "Лицензии") { showLicensesDialog = true }
                    if (settings.devMode && settings.devMenuEnabled) {
                        HorizontalDivider()
                        SettingsNavigateRow(title = "Для разработчика") { onOpenDev() }
                    }
                }

                SettingsSectionTitle("Обновление")
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = model.updateStatus.ifBlank { "Установлена версия " + AppVersion.VERSION },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (model.updateDownloading) {
                            Spacer(Modifier.height(10.dp))
                            if (model.updateProgress > 0f) {
                                LinearProgressIndicator(
                                    progress = { model.updateProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        } else if (model.updateChecking) {
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val readyFile = model.updateReadyFile
                        if (readyFile != null) {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { model.installUpdate() },
                                enabled = !model.updateDownloading,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Установить обновление")
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { model.checkUpdates() },
                                enabled = !model.updateChecking && !model.updateDownloading,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Проверить")
                            }
                            val releaseUrl = model.updateReleaseUrl
                            if (releaseUrl != null) {
                                OutlinedButton(
                                    onClick = { openUrl(releaseUrl) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Открыть")
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    SettingsSwitchRow(
                        title = "Автообновление",
                        note = "Проверять при запуске и скачивать обновление",
                        checked = settings.updateCheckEnabled,
                    ) { checked -> model.updateSettings { s -> s.copy(updateCheckEnabled = checked) } }
                }

                SettingsSectionTitle("Сброс")
                SettingsCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { showResetConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Сбросить настройки")
                        }
                        Text(
                            text = "Вернуть настройки по умолчанию, подписки останутся.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                SettingsSectionTitle("Логи")
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
                            Text("Логи в реальном времени")
                        }
                    }
                }
            }
        }
    }

    if (showThemeDialog) {
        ThemePickerDialog(
            themes = allThemes,
            currentThemeName = settings.theme,
            onSelect = { name ->
                model.updateSettings { s -> s.copy(theme = name) }
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    if (showDevDialog) {
        AlertDialog(
            onDismissRequest = { showDevDialog = false },
            title = { Text("Код разработчика") },
            text = {
                OutlinedTextField(
                    value = devCode,
                    onValueChange = { value -> devCode = value.filter(Char::isDigit) },
                    label = { Text("Введите код") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (devCode == DEV_CODE) {
                        showDevDialog = false
                        devCode = ""
                        model.updateSettings { s -> s.copy(devMode = true, devMenuEnabled = true) }
                        AppLog.i("Settings", "режим разработчика включён")
                        onOpenDev()
                    } else {
                        AppLog.w("Settings", "неверный код разработчика")
                        model.toast = "Неверный код"
                    }
                }) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDevDialog = false }) {
                    Text("Отмена")
                }
            },
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Лицензии") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = thirdPartyNoticesText(
                            Thread.currentThread().contextClassLoader?.getResourceAsStream("THIRD_PARTY_NOTICES.txt"),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text("Закрыть")
                }
            },
        )
    }

    if (showFragmentDialog) {
        val packetsOk = Regex("^(?:\\d{1,3}(?:-\\d{1,3})?|tlshello|all)$").matches(fragmentPacketsDraft.trim())
        val rangeOk = { value: String -> Regex("^\\d{1,4}(?:-\\d{1,4})?$").matches(value.trim()) }
        val valid = packetsOk && rangeOk(fragmentLengthDraft) && rangeOk(fragmentIntervalDraft)
        AlertDialog(
            onDismissRequest = { showFragmentDialog = false },
            title = { Text("Параметры фрагментации") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fragmentPacketsDraft,
                        onValueChange = { fragmentPacketsDraft = it },
                        label = { Text("Пакеты (tlshello, all или 1-3)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = fragmentLengthDraft,
                        onValueChange = { fragmentLengthDraft = it },
                        label = { Text("Длина, байт (100-200)") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = fragmentIntervalDraft,
                        onValueChange = { fragmentIntervalDraft = it },
                        label = { Text("Интервал, мс (10-20)") },
                        singleLine = true,
                    )
                    Text(
                        "Параметры подписки (fragmentation-*) важнее этих значений.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!valid) {
                            model.toast = "Проверьте формат: tlshello / all / 1-3 и диапазоны вида 100-200"
                            return@TextButton
                        }
                        model.updateSettings { s ->
                            s.copy(
                                fragmentPackets = fragmentPacketsDraft.trim(),
                                fragmentLength = fragmentLengthDraft.trim(),
                                fragmentInterval = fragmentIntervalDraft.trim(),
                            )
                        }
                        showFragmentDialog = false
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { showFragmentDialog = false }) { Text("Отмена") }
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Сбросить настройки приложения?") },
            text = { Text("Все настройки вернутся к заводским. Подписки и сохранённые подключения останутся.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        model.resetSettings()
                    },
                ) {
                    Text("Сбросить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

/** Тумблер показываем только для булевых значений (1/0/true/false/on/off). */
private fun paramIsBooleanLike(raw: String): Boolean =
    raw.lowercase() in setOf("0", "1", "true", "false", "on", "off", "yes", "no")

/** Заголовок категории параметров подписки. */
private fun categoryTitle(category: String): String = when (category) {
    Managed.Category.CONNECTION -> "Соединение"
    Managed.Category.PING -> "Пинг"
    Managed.Category.INTERFACE -> "Интерфейс"
    Managed.Category.SUBSCRIPTIONS -> "Подписки"
    else -> "Прочее"
}

private fun featureLabel(key: String): String? = when (key) {
    Features.AUTO_UPDATE -> "Автообновление подписки"
    Features.NODE_LIST -> "Показывать список узлов"
    Features.PROVIDER_LIST -> "Показывать провайдеров"
    Features.RULE_LIST -> "Показывать правила"
    Features.BANNER -> "Баннер провайдера"
    Features.UPDATE_BUTTON -> "Кнопка обновления"
    else -> null
}

/** Строка-переход на вложенный экран; справа шеврон. */
@Composable
private fun SettingsNavigateRow(title: String, note: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Строка с переключателем; без note — только заголовок и Switch. */
@Composable
private fun SettingsSwitchRow(
    title: String,
    note: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** Радио-строка сортировки/тайминга: кликабельна вся строка. */
@Composable
private fun SettingsRadioRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Выбор цвета шрифта из 9 пресетов, круг-подсказка в чипе. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TextColorSelector(title: String, selected: Long?, onSelect: (String?) -> Unit) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            textColorPresets.forEach { preset ->
                val label = preset.first
                val argb = preset.second
                FilterChip(
                    selected = argb == selected,
                    onClick = { onSelect(argb?.let { value -> "%08X".format(value) }) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (argb != null) {
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(argb)))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(label)
                        }
                    },
                )
            }
        }
    }
}

/** Базовая карточка раздела: непрозрачная подложка + градиент surface → primary.0.12. */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = colors.surface, shape = shape)
            .background(
                brush = Brush.linearGradient(
                    listOf(colors.surface.copy(alpha = 0.92f), colors.primary.copy(alpha = 0.12f))
                ),
                shape = shape,
            ),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent,
            // contentColor обязателен: M3 не выводит цвет текста из Transparent и рисует чёрным.
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(content = content)
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

/** Строка-ссылка: открывает URL во внешнем браузере. */
@Composable
private fun AboutLinkRow(title: String, url: String) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { openUrl(url) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Outlined.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ThemePickerDialog(
    themes: List<Theme>,
    currentThemeName: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выбор темы") },
        text = {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(themes, key = { it.name }) { item ->
                    ThemeCard(
                        theme = item,
                        selected = item.name == currentThemeName,
                        onClick = { onSelect(item.name) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        },
    )
}

/** Превью темы: кружок основного цвета и название на фоне контейнера темы. */
@Composable
private fun ThemeCard(theme: Theme, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = theme.primaryContainer),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(theme.primary))
            Spacer(Modifier.width(8.dp))
            Text(
                text = theme.name,
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onPrimaryContainer,
                maxLines = 2,
            )
        }
    }
}

private fun openUrl(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
        .onFailure { AppLog.w("Settings", "не удалось открыть ссылку: " + it.message) }
}
