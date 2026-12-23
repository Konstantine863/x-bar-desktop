package xbar.desktop.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xbar.desktop.core.XrayConfig
import xbar.desktop.core.SubscriptionQrShare
import xbar.desktop.data.AppLog
import xbar.desktop.data.Settings
import xbar.desktop.model.AppModel
import xbar.desktop.model.Managed
import xbar.desktop.model.Provider
import xbar.desktop.model.Server
import xbar.desktop.model.SessionState
import xbar.desktop.model.SettingsMerge
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunElevationMode
import xbar.desktop.ui.Strings
import xbar.desktop.ui.components.CompactIconButton
import xbar.desktop.ui.components.FlagBadge
import xbar.desktop.ui.components.GradientButton
import xbar.desktop.ui.components.flagCode
import xbar.desktop.ui.components.stripFlagEmoji
import xbar.desktop.ui.components.StarfieldBackground
import xbar.desktop.ui.theme.mainTextColor
import xbar.desktop.ui.theme.menuTextColor
import xbar.desktop.ui.theme.LocalDefaultTextColor
import xbar.desktop.ui.theme.textColorOf
import xbar.desktop.ui.theme.withTextColor
import xbar.desktop.ui.theme.settingsTheme
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.swing.JFileChooser

/** Цвет подключённого узла (ConnectedColor эталона). */
private val ConnectedColor = Color(0xFF4ADE80)
private val PingMediumColor = Color(0xFFF9C622)
private val PingSlowColor = Color(0xFFE06666)

// Тексты, которых нет в xbar.desktop.ui.Strings, — дословно из Android strings.xml.
private const val TEXT_CONNECT_NOW = "Подключиться"
private const val TEXT_DISCONNECT_NOW = "Отключиться"
private const val TEXT_PING_ACTION = "Пинг"
private const val TEXT_NEVER_UPDATED = "не обновлялась"
private const val TEXT_MANUAL = "вручную"
private const val TEXT_CHANGE_URL = "Изменить ссылку"
private const val TEXT_REFRESH_SUB = "Обновить подписку"
private const val TEXT_DELETE_PROVIDER = "Удалить провайдера"
private const val TEXT_DELETE_QUESTION = "Провайдер «%s» и все его узлы будут удалены."
private const val TEXT_ACTIONS = "Действия"
private const val TEXT_COLLAPSE = "Свернуть провайдера"
private const val TEXT_EXPAND = "Развернуть провайдера"
private const val TEXT_JSON_SUBTITLE = "%s · %d узлов · %d символов"
private const val TEXT_JSON_COPIED = "JSON скопирован"
private const val TEXT_CONFIG_SAVED = "Конфиг сохранён"
private const val TEXT_SAVE_TITLE = "Поделиться конфигом"
private const val TEXT_SHARE_SUBSCRIPTION = "Поделиться подпиской"
private const val TEXT_SHARE_SUBSCRIPTION_TITLE = "Передача подписки"
private const val TEXT_SHARE_SUBSCRIPTION_SUBTITLE =
    "Выберите способ передачи подписки на другое устройство"
private const val TEXT_SHARE_BY_JSON = "По JSON-файлу"
private const val TEXT_SUBSCRIPTION_JSON_CREATED = "JSON-файл создан"
private const val TEXT_ERROR_UNKNOWN = "Неизвестная ошибка"
private const val TEXT_TRAFFIC_USED = "%s из %s"
private const val TEXT_TRAFFIC_UNLIMITED = "∞"
private const val TEXT_TRAFFIC_EXPIRES = "тариф до %s"
private const val TEXT_TRAFFIC_REFILL = "Сброс трафика: %s"
private const val TEXT_DISABLED_BY_SUB = "Запрещено подпиской"
private const val TEXT_OPEN_TELEGRAM = "Telegram"
private const val TEXT_OPEN_SUPPORT = "Поддержка"
private const val TEXT_INVALID_LINK = "Некорректная ссылка"
private const val TEXT_URL_HINT = "URL-адрес подписки"
private const val TEXT_PASTE = "Вставить"
private const val TEXT_CLIPBOARD_NO_LINK = "В буфере обмена нет ссылки"
private const val TEXT_URL_PLACEHOLDER = "vless://… или https://… (можно несколько строк)"
private const val TEXT_MODE_PROXY = "Прокси"
private const val TEXT_MODE_TUN = "TUN"
private const val TEXT_TUN_TITLE = "Виртуальный адаптер X-BAR"
private const val TEXT_TUN_QUESTION =
    "Режим TUN создаёт сетевой адаптер и требует прав администратора.\n\nПерезапустить X-BAR с правами администратора?"
private const val TEXT_TUN_RESTART = "Перезапустить"
private const val TEXT_TUN_GRANT_QUESTION =
    "Режим TUN создаёт сетевой адаптер и требует прав администратора. " +
        "Права выдаются через pkexec (cap_net_admin, cap_net_raw); пароль запросит система."
private const val TEXT_TUN_GRANT = "Выдать права"
private const val TEXT_TUN_STAY_PROXY = "Остаться на прокси"
private const val TEXT_PIN_PROVIDER = "Закрепить сверху"
private const val TEXT_UNPIN_PROVIDER = "Открепить"
private const val TEXT_MOVE_UP = "Переместить вверх"
private const val TEXT_MOVE_DOWN = "Переместить вниз"

/** Конфиг группы для просмотра: заголовок, JSON, число узлов. */
private data class ConfigDialog(val title: String, val text: String, val nodeCount: Int)

/**
 * Свёрнуты ли провайдеры по умолчанию. Как на Android: явный выбор пользователя > ключ
 * subscriptions-collapse подписки > настройка приложения; ключ subscriptions-expand-now
 * разворачивает всех принудительно.
 */
internal fun computeProvidersCollapsed(settings: Settings, providers: List<Provider>): Boolean {
    // subscriptions-collapse=0 — подписка держит список раскрытым, локальный выбор не применяется.
    if (providers.any { isCollapseLocked(it) }) return false
    val fromSub = providers.firstNotNullOfOrNull { provider ->
        if (provider.isParamEnabled(Managed.SUBSCRIPTIONS_COLLAPSE)) {
            provider.paramBool(Managed.SUBSCRIPTIONS_COLLAPSE)
        } else {
            null
        }
    }
    val expandNow = providers.any { provider ->
        provider.isParamEnabled(Managed.SUBSCRIPTIONS_EXPAND_NOW) &&
            provider.paramBool(Managed.SUBSCRIPTIONS_EXPAND_NOW)
    }
    val collapsed = if (settings.collapseProvidersExplicit) {
        settings.collapseProviders
    } else {
        fromSub ?: settings.collapseProviders
    }
    return collapsed && !expandNow
}

/** Подписка держит сворачивание: subscriptions-collapse=0 — шеврон скрыт, раскрытие запрещено. */
internal fun isCollapseLocked(provider: Provider): Boolean =
    provider.isParamEnabled(Managed.SUBSCRIPTIONS_COLLAPSE) &&
        !provider.paramBool(Managed.SUBSCRIPTIONS_COLLAPSE)

/** Подписка закрепила провайдера: переключатель «Закрепить» заблокирован. */
internal fun isPinLocked(provider: Provider): Boolean =
    provider.isParamEnabled(Managed.SUBSCRIPTION_PIN) && provider.paramBool(Managed.SUBSCRIPTION_PIN)

/** Сортировка групп провайдера: ручной выбор > subscriptions-sort-type > «без сортировки». */
internal fun effectiveGroupSort(settings: Settings, provider: Provider): String = SettingsMerge.sortType(
    settings.sortType.takeIf { settings.sortTypeExplicit },
    provider.param(Managed.SUBSCRIPTIONS_SORT_TYPE)
        ?.takeIf { provider.isParamEnabled(Managed.SUBSCRIPTIONS_SORT_TYPE) },
)

/** Порядок групп: по алфавиту или по лучшему пингу (без пинга — в конец). */
internal fun sortedGroups(
    groups: List<Pair<String, List<Server>>>,
    sort: String,
    pingOf: (List<Server>) -> Int?,
): List<Pair<String, List<Server>>> = when (sort) {
    SettingsMerge.SORT_ALPHABET -> groups.sortedBy { it.first.lowercase() }
    SettingsMerge.SORT_PING -> groups.sortedBy { pingOf(it.second) ?: Int.MAX_VALUE }
    else -> groups
}

/** Результат пинга строки: ручной выбор > ping-result подписки > настройка. */
internal fun pingAsIcon(settings: Settings, provider: Provider): Boolean = SettingsMerge.pingResult(
    settings.pingResult.takeIf { settings.pingResultExplicit },
    provider.param(Managed.PING_RESULT)?.takeIf { provider.isParamEnabled(Managed.PING_RESULT) },
    settings.pingResult,
) == SettingsMerge.PING_RESULT_ICON

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerListScreen(
    model: AppModel,
    onAddProvider: () -> Unit,
    onOpenQrShare: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    val settings = model.settings
    val screenTextColor = textColorOf(settings.textColorMain?.toLongOrNull(16))
        ?: LocalDefaultTextColor.current
        ?: MaterialTheme.colorScheme.onSurface
    val colors = withTextColor(MaterialTheme.colorScheme, screenTextColor)
    val scope = rememberCoroutineScope()

    // Раскрытие карточек: явный выбор пользователя поверх ключей подписки и collapse_providers.
    val expandedOverrides = remember { mutableStateMapOf<String, Boolean>() }
    var configDialog by remember { mutableStateOf<ConfigDialog?>(null) }
    var deleteTarget by remember { mutableStateOf<Provider?>(null) }
    var urlEditor by remember { mutableStateOf<Provider?>(null) }
    var shareTarget by remember { mutableStateOf<Provider?>(null) }
    var showTunElevation by remember { mutableStateOf(false) }

    // Закреплённые провайдеры сверху — как сортировка providerCards эталона.
    val providers = remember(model.providers, settings.pinProvider) {
        model.providers.sortedWith(
            compareBy<Provider>({ if (settings.pinProvider && !it.pinned) 1 else 0 }, { it.order })
        )
    }

    // Свёрнутость по умолчанию: явный выбор в настройках > ключ subscriptions-collapse; expand-now разворачивает всегда.
    val providersCollapsed = computeProvidersCollapsed(settings, providers)

    // Пинг при открытии списка: своя настройка или subscription-ping-onopen-enabled (как на Android).
    LaunchedEffect(providers) {
        if (providers.isEmpty() || model.pingResults.isNotEmpty()) return@LaunchedEffect
        val fromSubscription = providers.any { provider ->
            provider.isParamEnabled(Managed.SUBSCRIPTION_PING_ON_OPEN) &&
                provider.paramBool(Managed.SUBSCRIPTION_PING_ON_OPEN)
        }
        if (settings.pingOnOpen || fromSubscription) {
            AppLog.i("ServerList", "[PING] пинг при открытии списка")
            model.pingAll()
        }
    }

    // subscription-autoconnect: один раз за запуск, только если узел уже выбран.
    LaunchedEffect(providers) {
        model.autoconnectFromSubscription()
    }

    val isBusy = model.sessionState == SessionState.Connected || model.sessionState == SessionState.Connecting
    val isConnecting = model.sessionState == SessionState.Connecting
    val canConnect = model.activeServerId != null
    val isUpdating = model.updatingProviderId != null

    fun openConfig(provider: Provider, group: String, nodes: List<Server>) {
        val first = nodes.firstOrNull() ?: return
        val title = group.ifBlank { provider.title }
        scope.launch {
            // buildConfig блокирующий (JSON + файлы ядра) — только вне UI-потока.
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    XrayConfig.buildConfig(
                        servers = model.groupServers(first),
                        settings = model.settings,
                        useTun = false,
                        provider = provider,
                    )
                }.getOrElse { "{}" }
            }
            configDialog = ConfigDialog(title = title, text = text, nodeCount = nodes.size)
        }
    }

    MaterialTheme(colorScheme = colors) {
    Box(Modifier.fillMaxSize()) {
        StarfieldBackground(settingsTheme(settings), Modifier.fillMaxSize())
        Scaffold(
            containerColor = Color.Transparent,
            // Без сброса inset чипы режима уезжали на 24 dp вниз от шапки.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            floatingActionButton = {
                FloatingActionButton(
                    onClick = onAddProvider,
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    shape = CircleShape,
                ) {
                    Icon(Icons.Default.Add, contentDescription = Strings.addProvider)
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                // Режим туннеля и шестерня настроек в одной строке, вплотную к шапке окна.
                Box(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !settings.useTun,
                            onClick = { model.setTunnelMode(false) },
                            label = { Text(TEXT_MODE_PROXY, maxLines = 1, softWrap = false) },
                        )
                        Spacer(Modifier.width(8.dp))
                        FilterChip(
                            selected = settings.useTun,
                            onClick = {
                                // Без прав адаптер не поднять: спрашиваем до сохранения (ApplyMode).
                                if (model.tunNeedsElevation) showTunElevation = true
                                else model.setTunnelMode(true)
                            },
                            label = { Text(TEXT_MODE_TUN, maxLines = 1, softWrap = false) },
                        )
                    }
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onOpenQrShare,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Default.QrCode,
                                contentDescription = TEXT_SHARE_SUBSCRIPTION_TITLE,
                                tint = colors.onSurface,
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = Strings.settings,
                                tint = colors.onSurface,
                            )
                        }
                    }
                }
                // Кнопка подключения: своя шапка вместо M3 TopAppBar (у него фиксированные 64 dp).
                Row(
                    modifier = Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (providers.isNotEmpty() && !settings.hideConnectButton) {
                        ConnectButton(
                            isBusy = isBusy,
                            isConnecting = isConnecting,
                            canConnect = canConnect,
                            isUpdating = isUpdating,
                            onConnect = { model.toggleConnection() },
                            onDisconnect = { model.disconnect() },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
                if (model.sessionState == SessionState.Error) {
                    Text(
                        text = model.errorMessage ?: TEXT_ERROR_UNKNOWN,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (providers.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyProviders(onAdd = onAddProvider)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    ) {
                        items(providers, key = { it.id }) { provider ->
                            ProviderCard(
                                model = model,
                                provider = provider,
                                nodes = model.serversOf(provider.id),
                                expanded = expandedOverrides[provider.id] ?: !providersCollapsed,
                                isRefreshing = model.updatingProviderId == provider.id,
                                isPinging = model.pingInProgress,
                                onToggle = {
                                    expandedOverrides[provider.id] =
                                        !(expandedOverrides[provider.id] ?: !providersCollapsed)
                                },
                                onShowConfig = { group, groupNodes -> openConfig(provider, group, groupNodes) },
                                onEditUrl = { urlEditor = provider },
                                onShareSubscription = { shareTarget = provider },
                                onDelete = { deleteTarget = provider },
                            )
                        }
                    }
                }
            }
        }

        configDialog?.let { dialog ->
            ConfigOverlay(
                dialog = dialog,
                onDismiss = { configDialog = null },
                onCopy = {
                    copyToClipboard(dialog.text)
                    model.toast = TEXT_JSON_COPIED
                },
                onShare = {
                    if (saveConfigToFile(dialog.text)) model.toast = TEXT_CONFIG_SAVED
                },
            )
        }

        deleteTarget?.let { provider ->
            AlertDialog(
                onDismissRequest = { deleteTarget = null },
                title = { Text(TEXT_DELETE_PROVIDER) },
                text = {
                    Text(
                        String.format(
                            Locale.getDefault(),
                            TEXT_DELETE_QUESTION,
                            provider.title.ifBlank { provider.url },
                        )
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        deleteTarget = null
                        model.removeProvider(provider.id)
                    }) {
                        Text(Strings.delete, color = colors.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deleteTarget = null }) { Text(Strings.cancel) }
                },
            )
        }

        urlEditor?.let { provider ->
            ProviderUrlDialog(
                provider = provider,
                onDismiss = { urlEditor = null },
                onSave = { url ->
                    model.changeProviderUrl(provider.id, url)
                    urlEditor = null
                },
            )
        }

        shareTarget?.let { provider ->
            SubscriptionShareDialog(
                onDismiss = { shareTarget = null },
                onSaveJson = {
                    if (saveSubscriptionToFile(provider.url)) {
                        model.toast = TEXT_SUBSCRIPTION_JSON_CREATED
                    }
                    shareTarget = null
                },
            )
        }

        // TUN без прав администратора: спрашиваем, как ApplyMode в WPF (MainWindow.xaml.cs:159-204).
        if (showTunElevation) {
            val access = model.tunAccessState
            val mode = Platforms.current.tunElevationMode
            TunElevationOverlay(
                question = when {
                    access is TunAccess.Unsupported -> access.reason
                    mode == TunElevationMode.GRANT_CAPABILITIES -> TEXT_TUN_GRANT_QUESTION
                    else -> TEXT_TUN_QUESTION
                },
                grantLabel = if (mode == TunElevationMode.GRANT_CAPABILITIES) TEXT_TUN_GRANT else TEXT_TUN_RESTART,
                showGrant = access !is TunAccess.Unsupported,
                onGrant = {
                    showTunElevation = false
                    model.restartElevated()
                },
                onStayProxy = {
                    showTunElevation = false
                    model.setTunnelMode(false)
                },
                onDismiss = { showTunElevation = false },
            )
        }
    }
    }
}

/**
 * Диалог «Виртуальный адаптер X-BAR»: 94% ширины, заголовок и кнопки в одну строку
 * (AlertDialog переносил текст и кнопки — жалоба пользователя 10.12.2026).
 */
@Composable
private fun TunElevationOverlay(
    question: String,
    grantLabel: String,
    showGrant: Boolean,
    onGrant: () -> Unit,
    onStayProxy: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                Text(
                    text = TEXT_TUN_TITLE,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = question,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onStayProxy) {
                        Text(TEXT_TUN_STAY_PROXY, maxLines = 1, softWrap = false)
                    }
                    if (showGrant) {
                        Spacer(Modifier.width(4.dp))
                        TextButton(onClick = onGrant) {
                            Text(grantLabel, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/** Кнопка подключения в заголовке: красная «Отключиться» при занятой сессии, иначе градиентная. */
@Composable
private fun ConnectButton(
    isBusy: Boolean,
    isConnecting: Boolean,
    canConnect: Boolean,
    isUpdating: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isBusy) {
        Button(
            onClick = onDisconnect,
            enabled = !isConnecting,
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
        ) {
            if (isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onError,
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(if (isConnecting) TEXT_CONNECT_NOW else TEXT_DISCONNECT_NOW)
        }
    } else {
        GradientButton(
            text = when {
                isUpdating -> Strings.updateSubscriptionNow
                canConnect -> TEXT_CONNECT_NOW
                else -> Strings.chooseServer
            },
            onClick = onConnect,
            enabled = canConnect && !isUpdating,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EmptyProviders(onAdd: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = Strings.noProviders,
            style = MaterialTheme.typography.bodyLarge,
            // Цвет шрифта главного экрана из настроек действует и на пустое состояние.
            color = mainTextColor(MaterialTheme.colorScheme.onSurfaceVariant),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(16.dp))
        GradientButton(text = Strings.addProvider, onClick = onAdd, modifier = Modifier.width(260.dp))
    }
}

@Composable
private fun ProviderCard(
    model: AppModel,
    provider: Provider,
    nodes: List<Server>,
    expanded: Boolean,
    isRefreshing: Boolean,
    isPinging: Boolean,
    onToggle: () -> Unit,
    onShowConfig: (String, List<Server>) -> Unit,
    onEditUrl: () -> Unit,
    onShareSubscription: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(16.dp)
    val cardBrush = Brush.linearGradient(
        listOf(colors.surface.copy(alpha = 0.88f), colors.primary.copy(alpha = 0.10f))
    )
    var menuExpanded by remember { mutableStateOf(false) }

    val activeServer = model.activeServer
    val collapseLocked = isCollapseLocked(provider)
    val pinLocked = isPinLocked(provider)
    val headerTitle = provider.title.ifBlank {
        provider.url.substringAfter("://", provider.url).substringBefore('/').ifBlank { Strings.manually }
    }
    val subscriptionInterval = if (SettingsMerge.providerAutoUpdates(provider)) {
        provider.updateIntervalMinutes
    } else {
        0
    }
    val interval = SettingsMerge.autoUpdateMinutes(model.settings.autoUpdateMinutes, subscriptionInterval)
    val showPingAsIcon = pingAsIcon(model.settings, provider)
    val updatedLine = updatedText(provider.updatedAt)
    val updateLine = if (interval > 0) formatInterval(interval) else TEXT_MANUAL

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = colors.surface, shape = cardShape)
            .background(brush = cardBrush, shape = cardShape),
        shape = cardShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !collapseLocked, onClick = onToggle)
                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!collapseLocked) {
                    CompactIconButton(
                        icon = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) TEXT_COLLAPSE else TEXT_EXPAND,
                        onClick = onToggle,
                    )
                }
                flagCode(headerTitle)?.let { code ->
                    FlagBadge(code)
                    Spacer(Modifier.width(8.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stripFlagEmoji(headerTitle),
                        style = MaterialTheme.typography.titleSmall,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = mainTextColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = updatedLine + " · " + updateLine,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = mainTextColor(colors.onSurfaceVariant),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (provider.description.isNotBlank()) {
                        Text(
                            text = provider.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = mainTextColor(colors.onSurfaceVariant),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                CompactIconButton(
                    icon = Icons.Default.Speed,
                    contentDescription = Strings.pingServers,
                    onClick = { model.pingAll(provider.id) },
                )
                if (isRefreshing) {
                    Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                } else if (provider.url.isNotBlank()) {
                    CompactIconButton(
                        icon = Icons.Default.Refresh,
                        contentDescription = TEXT_REFRESH_SUB,
                        onClick = { model.refreshProvider(provider.id) },
                    )
                }
                CompactIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = TEXT_ACTIONS,
                    onClick = { menuExpanded = true },
                )
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    CompositionLocalProvider(LocalContentColor provides menuTextColor()) {
                    val menuColors = MenuDefaults.itemColors(
                        textColor = menuTextColor(),
                        leadingIconColor = menuTextColor(),
                        trailingIconColor = menuTextColor(),
                        disabledTextColor = menuTextColor().copy(alpha = 0.38f),
                        disabledLeadingIconColor = menuTextColor().copy(alpha = 0.38f),
                        disabledTrailingIconColor = menuTextColor().copy(alpha = 0.38f),
                    )
                    val urlHidden = provider.isParamEnabled(Managed.HIDE_URL) && provider.paramBool(Managed.HIDE_URL)
                    if (!urlHidden) {
                        DropdownMenuItem(
                            text = { Text(TEXT_CHANGE_URL) },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            colors = menuColors,
                            onClick = {
                                menuExpanded = false
                                onEditUrl()
                            },
                        )
                    }
                        DropdownMenuItem(
                            text = { Text(TEXT_REFRESH_SUB) },
                            leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                            colors = menuColors,
                        enabled = provider.url.isNotBlank(),
                        onClick = {
                            menuExpanded = false
                            model.refreshProvider(provider.id)
                        },
                    )
                        DropdownMenuItem(
                            text = { Text(TEXT_SHARE_SUBSCRIPTION) },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            colors = menuColors,
                        enabled = provider.url.isNotBlank(),
                        onClick = {
                            menuExpanded = false
                            onShareSubscription()
                        },
                    )
                        DropdownMenuItem(
                            text = { Text(if (provider.pinned) TEXT_UNPIN_PROVIDER else TEXT_PIN_PROVIDER) },
                            leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                            colors = menuColors,
                        enabled = !pinLocked,
                        onClick = {
                            menuExpanded = false
                            model.setProviderPinned(provider.id, !provider.pinned)
                        },
                    )
                    // Границы как у moveProvider: сосед по сохранённому порядку.
                    val rawIndex = model.providers.indexOfFirst { it.id == provider.id }
                    DropdownMenuItem(
                        text = { Text(TEXT_MOVE_UP) },
                        leadingIcon = { Icon(Icons.Default.ArrowUpward, contentDescription = null) },
                        colors = menuColors,
                        enabled = rawIndex > 0,
                        onClick = {
                            menuExpanded = false
                            model.moveProvider(provider.id, -1)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(TEXT_MOVE_DOWN) },
                        leadingIcon = { Icon(Icons.Default.ArrowDownward, contentDescription = null) },
                        colors = menuColors,
                        enabled = rawIndex in 0 until model.providers.lastIndex,
                        onClick = {
                            menuExpanded = false
                            model.moveProvider(provider.id, 1)
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(TEXT_DELETE_PROVIDER, color = colors.error) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = colors.error) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                    }
                }
            }

            ProviderTrafficBar(provider = provider)
            val refill = provider.param(Managed.REFILL_DATE)?.toLongOrNull()
            if (refill != null && refill > 0) {
                Text(
                    text = String.format(Locale.getDefault(), TEXT_TRAFFIC_REFILL, formatDate(refill * 1000L)),
                    style = MaterialTheme.typography.labelSmall,
                    color = mainTextColor(colors.onSurfaceVariant),
                    modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                )
            }

            val announce = provider.param(Managed.ANNOUNCE)?.let(::decodeBase64Value)
            if (expanded && provider.isParamEnabled(Managed.ANNOUNCE) && !announce.isNullOrBlank()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = announce.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = mainTextColor(colors.onSurface),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (expanded) {
                if (provider.isParamEnabled(Managed.PROXY_ENABLE) && !provider.paramBool(Managed.PROXY_ENABLE)) {
                    Text(
                        text = TEXT_DISABLED_BY_SUB,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                } else {
                    val groups = sortedGroups(
                        nodes.groupBy { it.group }.toList(),
                        effectiveGroupSort(model.settings, provider),
                    ) { groupNodes -> groupNodes.mapNotNull { model.pingResults[it.id] }.minOrNull() }
                    if (groups.isEmpty()) {
                        Text(
                            text = Strings.noServers,
                            style = MaterialTheme.typography.bodySmall,
                            color = mainTextColor(colors.onSurfaceVariant),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    } else {
                        groups.forEach { (rawGroup, groupNodes) ->
                            val pings = groupNodes.map { model.pingResults[it.id] }
                            val hasPing = groupNodes.any { model.pingResults.containsKey(it.id) }
                            // Активная группа — та, в которой лежит выбранный узел.
                            val isActive = activeServer != null &&
                                activeServer.providerId == provider.id && activeServer.group == rawGroup
                            val hideSettings = provider.isParamEnabled(Managed.HIDE_SETTINGS) &&
                                provider.paramBool(Managed.HIDE_SETTINGS)
                            GroupRow(
                                title = rawGroup.ifBlank { provider.title.ifBlank { Strings.manually } },
                                description = groupNodes.firstOrNull { it.groupDescription.isNotBlank() }
                                    ?.groupDescription.orEmpty(),
                                pingMs = pings.filterNotNull().minOrNull(),
                                hasPing = hasPing,
                                pingAsIcon = showPingAsIcon,
                                isPinging = isPinging ||
                                    (isActive && model.sessionState == SessionState.Connecting),
                                isActive = isActive,
                                onClick = { groupNodes.firstOrNull()?.let { model.selectServer(it.id) } },
                                onShowConfig = if (hideSettings) null else {
                                    { onShowConfig(rawGroup, groupNodes) }
                                },
                                onPingActive = groupNodes.firstOrNull()?.takeIf { isActive }?.let { node ->
                                    { model.measurePing(node, true) }
                                },
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

/** Строка группы: флаг, название, описание, пинг и переход к конфигу. */
@Composable
private fun GroupRow(
    title: String,
    description: String,
    pingMs: Int?,
    hasPing: Boolean,
    pingAsIcon: Boolean,
    isPinging: Boolean,
    isActive: Boolean,
    onClick: () -> Unit,
    onShowConfig: (() -> Unit)?,
    onPingActive: (suspend () -> Int?)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var localPing by remember { mutableStateOf<Int?>(null) }
    var pingBusy by remember { mutableStateOf(false) }
    // У неактивной строки индивидуальный замер сбрасываем (как ProviderGroupRow эталона).
    LaunchedEffect(isActive) {
        if (!isActive) {
            localPing = null
            pingBusy = false
        }
    }
    val shownPing = localPing ?: pingMs
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) colors.primary.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        flagCode(title)?.let { code ->
            FlagBadge(code)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = stripFlagEmoji(title),
                style = MaterialTheme.typography.bodyMedium,
                color = if (isActive) colors.primary else mainTextColor(colors.onSurface),
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) colors.primary.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        // Кнопка живёт только у подключённой строки: пинг именно этого узла, через туннель.
        if (onPingActive != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.primary.copy(alpha = 0.14f))
                    .clickable(enabled = !pingBusy) {
                        pingBusy = true
                        scope.launch {
                            localPing = onPingActive()
                            pingBusy = false
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                if (pingBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = TEXT_PING_ACTION,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
        }
        if (isPinging) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        } else if (hasPing || localPing != null) {
            if (pingAsIcon) {
                val color = when {
                    shownPing == null -> colors.error
                    shownPing < 150 -> ConnectedColor
                    shownPing < 400 -> PingMediumColor
                    else -> PingSlowColor
                }
                Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            } else {
                Text(
                    text = shownPing?.let { it.toString() + " мс" } ?: Strings.notAvailable,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isActive) colors.primary else colors.onSurfaceVariant,
                )
            }
        }
        if (onShowConfig != null) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = if (isActive) 0.22f else 0.12f))
                    .clickable(onClick = onShowConfig),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "›",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) colors.primary else colors.primary.copy(alpha = 0.85f),
                )
            }
        }
        if (isActive) {
            Spacer(Modifier.width(6.dp))
            GroupPulseDot(color = ConnectedColor, modifier = Modifier.size(8.dp))
        }
    }
}

/** Полоса израсходованного трафика подписки + срок действия. */
@Composable
private fun ProviderTrafficBar(provider: Provider) {
    val colors = MaterialTheme.colorScheme
    val used = provider.used
    val total = provider.total
    val fraction = if (total > 0) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val percent = if (total > 0) ((used * 100L) / total).toInt().coerceIn(0, 100) else 0

    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (provider.webPageUrl.isNotBlank()) {
            CompactIconButton(
                icon = Icons.Default.Send,
                contentDescription = TEXT_OPEN_TELEGRAM,
                onClick = { openUrl(provider.webPageUrl) },
            )
        }
        if (provider.supportUrl.isNotBlank()) {
            CompactIconButton(
                icon = Icons.Default.SupportAgent,
                contentDescription = TEXT_OPEN_SUPPORT,
                onClick = { openUrl(provider.supportUrl) },
            )
        }
        Column(Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                if (total > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(colors.primary, colors.tertiary)))
                            .align(Alignment.CenterStart),
                    )
                }
                Text(
                    text = if (total > 0) {
                        String.format(
                            Locale.getDefault(),
                            TEXT_TRAFFIC_USED,
                            listFormatBytes(used),
                            listFormatBytes(total),
                        ) + " · " + percent + "%"
                    } else {
                        TEXT_TRAFFIC_UNLIMITED
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (total > 0) colors.onPrimary else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (provider.expireAt > 0) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = String.format(Locale.getDefault(), TEXT_TRAFFIC_EXPIRES, formatDate(provider.expireAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = mainTextColor(colors.onSurfaceVariant),
                )
            }
        }
    }
}

/** Диалог «Конфиг подключения»: 94% ширины, радиус 24 dp, конфиг в прокрутке до 360 dp. */
@Composable
private fun ConfigOverlay(
    dialog: ConfigDialog,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val panelInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = scrimInteraction, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .clickable(interactionSource = panelInteraction, indication = null, onClick = {}),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(Strings.connectionConfig, style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = String.format(
                        Locale.getDefault(),
                        TEXT_JSON_SUBTITLE,
                        dialog.title,
                        dialog.nodeCount,
                        dialog.text.length,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    ) {
                        Text(
                            text = dialog.text,
                            softWrap = false,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(Strings.close, maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = onCopy) {
                        Text(Strings.copy, maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = onShare) {
                        Text(Strings.share, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

/** Диалог изменения ссылки подписки (ProviderUrlDialog эталона, без QR и файлов). */
@Composable
private fun ProviderUrlDialog(
    provider: Provider,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var url by remember { mutableStateOf(provider.url) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(TEXT_CHANGE_URL) },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        error = null
                    },
                    label = { Text(TEXT_URL_HINT) },
                    placeholder = { Text(TEXT_URL_PLACEHOLDER) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        val link = clipboardLinkOrNull(clipboardText())
                        if (link != null) onSave(link) else error = TEXT_CLIPBOARD_NO_LINK
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(TEXT_PASTE)
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val link = url.trim()
                    if (looksLikeHttpUrl(link)) onSave(link) else error = TEXT_INVALID_LINK
                },
                enabled = url.isNotBlank(),
            ) {
                Text(Strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Strings.cancel) }
        },
    )
}

/** «Передача подписки»: на ПК нет камеры, поэтому только сохранение JSON-файла со ссылкой. */
@Composable
private fun SubscriptionShareDialog(
    onDismiss: () -> Unit,
    onSaveJson: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(TEXT_SHARE_SUBSCRIPTION_TITLE) },
        text = {
            Text(
                text = TEXT_SHARE_SUBSCRIPTION_SUBTITLE,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onSaveJson) { Text(TEXT_SHARE_BY_JSON) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Strings.cancel) }
        },
    )
}

/** Пульсирующая точка активной группы (PulseDot эталона). */
@Composable
private fun GroupPulseDot(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "group-pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "group-pulse-alpha",
    )
    Box(modifier.clip(CircleShape).background(color.copy(alpha = alpha)))
}

private fun looksLikeHttpUrl(raw: String): Boolean =
    Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(raw.trim())

/** Ссылка из буфера обмена: trim + проверка http(s); null — буфер пуст или не ссылка (порт Android 1.0.19). */
internal fun clipboardLinkOrNull(raw: String?): String? =
    raw?.trim()?.takeIf { looksLikeHttpUrl(it) }

private fun copyToClipboard(text: String) {
    runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }
}

/** Текст из системного буфера обмена; null — буфер пуст, недоступен или в нём не текст. */
private fun clipboardText(): String? = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
}.getOrNull()

/** Сохранение конфига в файл: диалог выбора пути как в выборе картинки фона. */
private fun saveConfigToFile(text: String): Boolean {
    val chooser = JFileChooser().apply {
        dialogTitle = TEXT_SAVE_TITLE
        selectedFile = java.io.File("xbar-config.json")
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return false
    val file = chooser.selectedFile ?: return false
    return runCatching { file.writeText(text) }.isSuccess
}

private fun saveSubscriptionToFile(subscriptionUrl: String): Boolean {
    val chooser = JFileChooser().apply {
        dialogTitle = TEXT_SHARE_SUBSCRIPTION_TITLE
        selectedFile = java.io.File("xbar-subscription.json")
    }
    if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return false
    val file = chooser.selectedFile ?: return false
    return runCatching {
        file.writeText(SubscriptionQrShare.generateSubscriptionJson(subscriptionUrl))
    }.isSuccess
}

private fun openUrl(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

private fun listFormatBytes(bytes: Long): String {
    if (bytes < 1024) return bytes.toString() + " B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var index = 0
    while (value >= 1024.0 && index < units.size - 1) {
        value /= 1024.0
        index++
    }
    return String.format(Locale.US, "%.1f %s", value, units[index])
}

private fun formatDate(millis: Long): String =
    SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(millis))

private fun formatTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

private fun formatInterval(minutes: Int): String {
    if (minutes < 60) return minutes.toString() + " мин"
    val hours = minutes / 60
    val rest = minutes % 60
    return if (rest == 0) hours.toString() + " ч" else hours.toString() + " ч " + rest + " мин"
}

/** Строка «обновлено …» относительным временем, как просит десктопный бриф. */
private fun updatedText(updatedAt: Long): String {
    if (updatedAt <= 0L) return TEXT_NEVER_UPDATED
    val minutes = ((System.currentTimeMillis() - updatedAt) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> Strings.updatedJustNow
        minutes < 60 -> "обновлено " + minutes + " мин назад"
        minutes < 1440 -> "обновлено " + (minutes / 60) + " ч назад"
        else -> "обновлено " + formatTime(updatedAt)
    }
}

/** Значения вида base64:… из подписки декодируем, остальное отдаём как есть. */
internal fun decodeBase64Value(raw: String): String {
    val text = if (raw.startsWith("base64:", ignoreCase = true)) {
        runCatching {
            String(java.util.Base64.getMimeDecoder().decode(raw.substringAfter(':')), Charsets.UTF_8)
        }.getOrDefault(raw)
    } else {
        raw
    }
    // Переносы строк из подписки сохраняем: объявление рисуется построчно по центру карточки.
    return text.replace("\r\n", "\n").replace('\r', '\n')
        .lines().joinToString("\n") { it.trim() }.trim()
}
