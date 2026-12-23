package xbar.desktop.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.nio.file.Path
import java.util.UUID
import xbar.desktop.core.StatsClient
import xbar.desktop.core.PingService
import xbar.desktop.core.LocalPorts
import xbar.desktop.core.PortSelection
import xbar.desktop.core.SubscriptionManager
import xbar.desktop.core.SubscriptionMetadata
import xbar.desktop.core.toProvider
import xbar.desktop.core.XrayConfig
import xbar.desktop.core.UpdateService
import xbar.desktop.core.XrayRunner
import xbar.desktop.core.installerVersion
import xbar.desktop.core.isStaleInstaller
import xbar.desktop.core.parseInstallResult
import xbar.desktop.data.AppLog
import xbar.desktop.data.BackupManager
import xbar.desktop.data.Paths
import xbar.desktop.data.InstanceLock
import xbar.desktop.data.Profile
import xbar.desktop.data.Profiles
import xbar.desktop.data.Settings
import xbar.desktop.ui.AppVersion
import xbar.desktop.platform.Platform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult

/**
 * Состояние приложения: профиль (провайдеры, узлы, настройки) и сессия туннеля.
 * Единственный владелец изменяемых данных — UI читает отсюда и зовёт методы.
 */
private const val TAG = "Session"

/** Сторожевой таймер: тик опроса, порог простоя и предел перезапусков (Android MonitorService). */
private const val WATCHDOG_TICK_MS = 5_000L
private const val WATCHDOG_IDLE_MS = 30_000L
private const val WATCHDOG_MAX_RESTARTS = 3

/** Пинг всех групп: общий бюджет последовательного прохода и добор по TCP (Android ServerListScreen). */
    private const val PING_BUDGET_MS = 9_000L
private const val PING_RETRY_MS = 1_500L

/** Автообновление подписок: как часто проверять истёкшие интервалы. */
private const val AUTO_UPDATE_TICK_MS = 60_000L

class AppModel(initial: Profile = Profiles.load()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val runner = XrayRunner()
    private var stats: StatsClient? = null
    private val platform: Platform get() = Platforms.current

    /** Системный прокси включён этим запуском: выключаем только то, что включили сами. */
    private var systemProxyApplied = false

    // Сторожевой таймер (watchdog): простой трафика 30 с → перезапуск ядра, не больше трёх раз.
    private var watchdogJob: Job? = null
    private var lastTrafficAt = System.currentTimeMillis()
    private var watchdogRestarts = 0

    var profile by mutableStateOf(initial)
        private set

    val settings: Settings get() = profile.settings
    val providers: List<Provider> get() = profile.providers
    val servers: List<Server> get() = profile.servers

    var sessionState by mutableStateOf(SessionState.Disconnected)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var activeServerId by mutableStateOf(initial.lastServerId)
        private set
    var traffic by mutableStateOf(TrafficStats())
        private set
    var exitIp by mutableStateOf<String?>(null)
        private set
    var updatingProviderId by mutableStateOf<String?>(null)
        private set
    var pingInProgress by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)

    /** Пинг по идентификатору узла; null — ещё не мерили. */
    val pingResults = mutableStateMapOf<String, Int?>()

    /** Автоподключение из подписки — один раз за запуск приложения. */
    private var subscriptionAutoconnectTried = false

    /** Последняя попытка автообновления провайдера, мс: не долбим сеть каждую минуту после ошибки. */
    private val autoUpdateLastAttempt = HashMap<String, Long>()

    init {
        startAutoUpdateLoop()
        reportInstallResult()
    }

    val activeServer: Server? get() = profile.servers.firstOrNull { it.id == activeServerId }
    val isConnected: Boolean get() = sessionState == SessionState.Connected

    // ------------------------------------------------------------ настройки

    fun updateSettings(transform: (Settings) -> Settings) {
        val before = profile.settings
        val next = transform(before).sanitized()
        profile = profile.copy(settings = next)
        persist()
        // «Прокси для приложений» живёт в конфиге ядра: на подключённом TUN пересобираем его сразу.
        val perAppChanged = before.perAppMode != next.perAppMode ||
            before.perAppInvert != next.perAppInvert ||
            before.perAppList != next.perAppList
        if (perAppChanged && next.useTun && isConnected) {
            val server = activeServer
            if (server != null) {
                AppLog.i(TAG, "[PER-APP] список или режим изменены — перезапуск ядра")
                scope.launch { restartCore(server) }
            }
        }
    }

    fun replaceSettings(value: Settings) {
        profile = profile.copy(settings = value.sanitized())
        persist()
    }

    // ------------------------------------------------------------ провайдеры и узлы

    fun setSelectedProvider(providerId: String?) {
        profile = profile.copy(selectedProvider = providerId.orEmpty())
        persist()
    }

    fun removeProvider(providerId: String) {
        val provider = profile.providers.firstOrNull { it.id == providerId }
        profile = profile.copy(
            providers = profile.providers.filterNot { it.id == providerId },
            servers = profile.servers.filterNot { it.providerId == providerId },
            selectedProvider = if (profile.selectedProvider == providerId) "" else profile.selectedProvider,
        )
        if (activeServer?.providerId == providerId) {
            activeServerId = null
            profile = profile.copy(lastServerId = "")
        }
        AppLog.i("Providers", "Удалён провайдер " + (provider?.title ?: providerId))
        persist()
    }

    /** Загрузить подписку по новой ссылке и добавить провайдера с её узлами. */
    fun addProvider(url: String) {
        val link = url.trim()
        if (link.isEmpty()) {
            toast = "Подписка не задана"
            return
        }
        scope.launch {
            val parsed = runCatching { SubscriptionManager().parseSubscription(link) }
            parsed.onFailure {
                AppLog.e("Providers", "Подписка не загружена", it)
                toast = it.message ?: "Не удалось загрузить подписку"
            }
            parsed.onSuccess { (loaded, metadata) ->
                if (loaded.isEmpty()) {
                    toast = "В подписке нет групп"
                    return@onSuccess
                }
                val id = UUID.randomUUID().toString().take(8)
                val provider = metadata.toProvider(link, null).copy(id = id)
                profile = profile.copy(
                    providers = profile.providers + provider,
                    servers = profile.servers + loaded.map { it.copy(providerId = id) },
                    selectedProvider = id,
                )
                persist()
                updateSettings { s -> SettingsMerge.applySubscriptionSettings(s, provider) }
                AppLog.i("Providers", "Добавлен провайдер " + provider.title + ": узлов " + loaded.size)
                toast = "Подписка сохранена"
            }
        }
    }

    /**
     * Импорт подписки из буфера обмена или файла: текст разбирается без сети,
     * метаданных у такого импорта нет — заголовок берётся из имени первой группы.
     */
    fun addProviderFromText(text: String) {
        val raw = text.trim()
        if (raw.isEmpty()) {
            toast = "Текст подписки пуст"
            return
        }
        scope.launch {
            val parsed = runCatching { SubscriptionManager().parseText(raw) }
            parsed.onFailure {
                AppLog.e("Providers", "Текст подписки не разобран", it)
                toast = it.message ?: "Не удалось разобрать подписку"
            }
            parsed.onSuccess { loaded ->
                if (loaded.isEmpty()) {
                    toast = "В подписке нет групп"
                    return@onSuccess
                }
                val id = UUID.randomUUID().toString().take(8)
                val title = loaded.firstOrNull()?.group?.takeIf { it.isNotBlank() } ?: "Импорт"
                val provider = SubscriptionMetadata(title = title).toProvider("", null).copy(id = id)
                profile = profile.copy(
                    providers = profile.providers + provider,
                    servers = profile.servers + loaded.map { it.copy(providerId = id) },
                    selectedProvider = id,
                )
                persist()
                AppLog.i("Providers", "Импортирован провайдер " + provider.title + ": узлов " + loaded.size)
                toast = "Подписка импортирована: узлов " + loaded.size
            }
        }
    }

    /** Обновить подписку: узлы и метаданные заменяются, выбор узла сохраняется по имени. */
    fun refreshProvider(providerId: String) {
        val provider = profile.providers.firstOrNull { it.id == providerId } ?: return
        if (provider.url.isBlank()) {
            toast = "Подписка не задана"
            return
        }
        if (updatingProviderId != null) return
        updatingProviderId = providerId
        scope.launch {
            val result = runCatching { SubscriptionManager().parseSubscription(provider.url) }
            result.onSuccess { (loaded, metadata) ->
                if (loaded.isEmpty()) {
                    toast = "В подписке нет групп"
                } else {
                    val updated = metadata.toProvider(provider.url, provider).copy(id = provider.id)
                    profile = profile.copy(
                        providers = profile.providers.map { if (it.id == providerId) updated else it },
                        servers = profile.servers.filterNot { it.providerId == providerId } +
                            loaded.map { it.copy(providerId = providerId) },
                    )
                    persist()
                    // Ключи подписки применяются к сохранённым настройкам при каждом обновлении
                    // (как на Android): подписка — источник истины, пропавший ключ оставляет значение.
                    updateSettings { s -> SettingsMerge.applySubscriptionSettings(s, updated) }
                    AppLog.i("Providers", "Обновлён провайдер " + updated.title + ": узлов " + loaded.size)
                    if (settings.pingOnUpdate) pingAll(providerId)
                }
            }.onFailure {
                AppLog.e("Providers", "Обновление подписки не удалось", it)
                toast = it.message ?: "Не удалось обновить подписку"
            }
            updatingProviderId = null
        }
    }

    /** Автообновление подписок: интервал — выбор пользователя > интервал подписки (как на Android). */
    private fun startAutoUpdateLoop() {
        scope.launch {
            while (isActive) {
                delay(AUTO_UPDATE_TICK_MS)
                if (updatingProviderId != null) continue
                val now = System.currentTimeMillis()
                profile.providers.toList().forEach { provider ->
                    if (provider.url.isBlank()) return@forEach
                    val subscription = if (SettingsMerge.providerAutoUpdates(provider)) {
                        provider.updateIntervalMinutes
                    } else {
                        0
                    }
                    val minutes = SettingsMerge.autoUpdateMinutes(settings.autoUpdateMinutes, subscription)
                    if (minutes <= 0) return@forEach
                    val last = autoUpdateLastAttempt[provider.id] ?: provider.updatedAt
                    if (now - last < minutes * 60_000L) return@forEach
                    if (updatingProviderId != null) return@forEach
                    autoUpdateLastAttempt[provider.id] = now
                    AppLog.i("Providers", "[AUTO-UPDATE] " + provider.title + ": интервал " + minutes + " мин, обновляю")
                    refreshProvider(provider.id)
                }
            }
        }
    }

    /** subscription-autoconnect: один раз за запуск подключаемся к выбранному узлу подписки. */
    fun autoconnectFromSubscription() {
        if (subscriptionAutoconnectTried) return
        subscriptionAutoconnectTried = true
        if (sessionState != SessionState.Disconnected) return
        val provider = profile.providers.firstOrNull {
            it.isParamEnabled(Managed.SUBSCRIPTION_AUTOCONNECT) && it.paramBool(Managed.SUBSCRIPTION_AUTOCONNECT)
        } ?: return
        val server = activeServer
            ?: profile.servers.firstOrNull { it.providerId == provider.id }
            ?: return
        AppLog.i(TAG, "[AUTOCONNECT] подписка «" + provider.title + "» → " + server.name)
        connect(server)
    }

    /** Сменить ссылку подписки и сразу обновить её. */
    fun changeProviderUrl(providerId: String, url: String) {
        profile = profile.copy(
            providers = profile.providers.map { if (it.id == providerId) it.copy(url = url.trim()) else it },
        )
        persist()
        if (url.isBlank()) {
            toast = "Ссылка на подписку очищена"
            profile = profile.copy(servers = profile.servers.filterNot { it.providerId == providerId })
            persist()
        } else {
            toast = "Ссылка сохранена, обновляю подписку…"
            refreshProvider(providerId)
        }
    }

    fun addManualServer(server: Server) {
        profile = profile.copy(servers = profile.servers + server.copy(providerId = ""))
        persist()
    }

    fun clearPendingConnect() {
        if (profile.pendingConnect.isNotEmpty()) {
            profile = profile.copy(pendingConnect = "")
            persist()
        }
    }

    fun selectServer(serverId: String?) {
        activeServerId = serverId
        profile = profile.copy(lastServerId = serverId.orEmpty())
        persist()
    }

    /** Узлы той же группы: из них собирается конфиг балансировки. */
    fun groupServers(server: Server): List<Server> =
        profile.servers.filter { it.providerId == server.providerId && it.group == server.group }
            .ifEmpty { listOf(server) }

    fun groupsOf(providerId: String): List<String> =
        profile.servers.filter { it.providerId == providerId }.map { it.group }.distinct()

    fun serversInGroup(providerId: String, group: String): List<Server> =
        profile.servers.filter { it.providerId == providerId && it.group == group }

    fun serversOf(providerId: String): List<Server> = profile.servers.filter { it.providerId == providerId }

    // ------------------------------------------------------------ подключение

    fun toggleConnection() {
        if (sessionState == SessionState.Connected || sessionState == SessionState.Connecting) {
            disconnect()
        } else {
            activeServer?.let { connect(it) }
        }
    }

    fun connect(server: Server) {
        // Ручное подключение обнуляет счётчик перезапусков сторожевого таймера.
        watchdogRestarts = 0
        scope.launch { connectInternal(server) }
    }

    internal suspend fun connectInternal(server: Server) {
        if (sessionState == SessionState.Connected || sessionState == SessionState.Connecting) {
            disconnect()
        }
        selectServer(server.id)
        // TUN без прав не поднимется: режим не подменяем молча, показываем причину от ОС.
        // getcap — внешний процесс: уводим его с EDT, чтобы UI не замирал.
        val access = withContext(Dispatchers.IO) { platform.tunAccess() }
        if (settings.useTun && access !is TunAccess.Granted) {
            val reason = when (access) {
                is TunAccess.Missing -> access.reason
                is TunAccess.Unsupported -> access.reason
                is TunAccess.Unknown -> access.reason
                TunAccess.Granted -> ""
            }
            setState(SessionState.Error, "Режим TUN недоступен: " + reason)
            return
        }
        setState(SessionState.Connecting)
        if (launchCore(server)) startWatchdog(server)
    }

    /** Сборка конфига, запуск ядра и системного прокси. false — состояние уже Error. */
    private suspend fun launchCore(server: Server): Boolean {
        val useTun = settings.useTun && withContext(Dispatchers.IO) { platform.tunAccess() } is TunAccess.Granted
        val needHttp = settings.systemProxy && !useTun
        var selection = withContext(Dispatchers.IO) {
            runCatching { LocalPorts.select(settings, needHttp) }
        }.getOrElse {
            AppLog.e("Session", "Не удалось подобрать локальный порт", it)
            setState(SessionState.Error, it.message)
            return false
        }
        selection = adoptPorts(selection)

        var attempt = 0
        while (true) {
            val config = runCatching {
                XrayConfig.buildConfig(
                    servers = groupServers(server),
                    settings = selection.settings,
                    useTun = useTun,
                    provider = profile.providers.firstOrNull { it.id == server.providerId },
                    apiPort = selection.apiPort,
                )
            }.getOrElse {
                AppLog.e("Session", "Не удалось собрать конфиг", it)
                setState(SessionState.Error, it.message)
                return false
            }

            val started = runner.start(config, selection.apiPort)
            if (started.isSuccess) break
            val error = started.exceptionOrNull()
            val raw = error?.message.orEmpty()
            if (attempt == 0 && raw.contains("failed to listen TCP on")) {
                val failed = setOf(selection.settings.socksPort, selection.settings.httpPort, selection.apiPort)
                AppLog.w("Session", "Локальные порты заняты при запуске (" + failed.joinToString(", ") + ") — подбираем другие")
                selection = withContext(Dispatchers.IO) {
                    runCatching {
                        LocalPorts.select(settings, needHttp) { port -> port !in failed && LocalPorts.canBind(port) }
                    }
                }.getOrElse {
                    AppLog.e("Session", "Не удалось подобрать локальный порт", it)
                    setState(SessionState.Error, it.message)
                    return false
                }
                selection = adoptPorts(selection)
                attempt++
                continue
            }
            AppLog.e("Session", "Ядро не запустилось", error)
            val shown = if (raw.contains("failed to listen TCP on")) {
                "Локальный порт занят другим процессом. Закройте другой X-BAR и повторите."
            } else {
                error?.message
            }
            setState(SessionState.Error, shown)
            return false
        }

        if (!useTun && settings.systemProxy) {
            // gsettings/kwriteconfig ждут появления порта до 2 с — не на EDT.
            val proxy = withContext(Dispatchers.IO) {
                runCatching { platform.setSystemProxy(true, "127.0.0.1", settings.httpPort) }
            }
            proxy
                .onSuccess { result ->
                    when {
                        !result.supported -> toast =
                            "Системный прокси не поддерживается — настройте прокси вручную: 127.0.0.1:" + settings.httpPort
                        !result.ok -> AppLog.w("Session", "Системный прокси не включён: " + (result.message ?: "неизвестная ошибка"))
                        else -> systemProxyApplied = true
                    }
                }
                .onFailure { AppLog.w("Session", "Системный прокси не включён: " + it.message) }
        }

        traffic = TrafficStats()
        exitIp = null
        lastTrafficAt = System.currentTimeMillis()
        val client = StatsClient(
            onUpdate = { up, down ->
                if (up > 0L || down > 0L) lastTrafficAt = System.currentTimeMillis()
                traffic = traffic.plus(up, down)
            },
            onExitIp = { exitIp = it },
        )
        client.start(scope)
        stats = client

        setState(SessionState.Connected)
        AppLog.i("Session", "Подключено: " + server.name + " (" + server.authority + ")")
        if (settings.pingOnConnect) pingAll()
        scope.launch { checkUrlViaProxy(server) }
        return true
    }

    /** Если настроенные порты заняты, сохраняем свободные в профиль и сообщаем пользователю. */
    private fun adoptPorts(selection: PortSelection): PortSelection {
        if (!selection.changed) return selection
        val before = settings
        updateSettings { selection.settings }
        AppLog.w(
            "Session",
            "Локальные порты " + before.socksPort + "/" + before.httpPort +
                " заменены на " + selection.settings.socksPort + "/" + selection.settings.httpPort,
        )
        toast = "Локальный порт был занят — выбран свободный: SOCKS " +
            selection.settings.socksPort + ", HTTP " + selection.settings.httpPort
        return selection.copy(settings = settings)
    }

    /**
     * Сторожевой таймер: если туннель поднят, а данных нет дольше 30 с — перезапускаем ядро.
     * После трёх попыток останавливаемся и говорим об этом в журнале и тосте.
     */
    private fun startWatchdog(server: Server) {
        watchdogJob?.cancel()
        if (!settings.watchdog) return
        lastTrafficAt = System.currentTimeMillis()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (sessionState != SessionState.Connected) return@launch
                if (System.currentTimeMillis() - lastTrafficAt < WATCHDOG_IDLE_MS) continue
                if (watchdogRestarts >= WATCHDOG_MAX_RESTARTS) {
                    AppLog.w(TAG, "[WATCHDOG] попытки исчерпаны — автоперезапуск выключен")
                    return@launch
                }
                watchdogRestarts++
                AppLog.w(TAG, "[WATCHDOG] трафика нет — перезапуск " + watchdogRestarts)
                restartCore(server)
                if (sessionState != SessionState.Connected) return@launch
                lastTrafficAt = System.currentTimeMillis()
            }
        }
    }

    /** Перезапуск ядра без выхода из состояния подключения (для сторожевого таймера). */
    private suspend fun restartCore(server: Server) {
        stats?.stop()
        stats = null
        runner.stop()
        setState(SessionState.Reconnecting)
        val ok = launchCore(server)
        if (!ok) {
            AppLog.w(TAG, "Сторожевой таймер: ядро не поднялось повторно")
            setState(SessionState.Error, errorMessage ?: "ядро не запустилось")
        }
    }

    fun disconnect() {
        watchdogJob?.cancel()
        watchdogJob = null
        stats?.stop()
        stats = null
        runner.stop()
        if (systemProxyApplied) {
            runCatching { platform.setSystemProxy(false, "127.0.0.1", settings.httpPort) }
                .onSuccess { result ->
                    if (!result.ok) AppLog.w("Session", "Прокси не выключен: " + (result.message ?: "неизвестная ошибка"))
                }
                .onFailure { AppLog.w("Session", "Прокси не выключен: " + it.message) }
            systemProxyApplied = false
        }
        setState(SessionState.Disconnected)
        AppLog.i("Session", "Отключено")
    }

    /** Остановка при выходе: туннель и системный прокси не оставляем включёнными. */
    fun shutdown() {
        watchdogJob?.cancel()
        watchdogJob = null
        stats?.stop()
        stats = null
        runner.stop()
        if (systemProxyApplied) {
            runCatching { platform.setSystemProxy(false, "127.0.0.1", settings.httpPort) }
            systemProxyApplied = false
        }
        runCatching { xbar.desktop.core.AssistantModel.stopServer() }
        scope.cancel()
    }

    private fun setState(value: SessionState, error: String? = null) {
        sessionState = value
        errorMessage = error?.replace("\r", " ")?.replace("\n", " ")?.take(120)
    }

    // ------------------------------------------------------------ пинг

    /**
     * Пинг групп: замеры идут параллельно (не больше 8 одновременно), цифры появляются
     * по мере готовности; не успевшие за 9 с группы добираются TCP-замером (1,5 с).
     * Для proxy-head/proxy-get группа меряется выборкой до 4 узлов через временный Xray.
     */
    fun pingAll(providerId: String? = null) {
        if (pingInProgress) return
        val groups = profile.providers
            .filter { providerId == null || it.id == providerId }
            .flatMap { provider ->
                profile.servers
                    .filter { it.providerId == provider.id }
                    .groupBy { it.group }
                    .values
                    .mapNotNull { nodes -> nodes.takeIf { it.isNotEmpty() }?.let { provider to it } }
            }
        if (groups.isEmpty()) return
        pingInProgress = true
        scope.launch {
            val useTunnel = sessionState == SessionState.Connected
            val results = HashMap<String, Int?>()
            // Старые значения не висят, пока идёт новый замер.
            groups.forEach { (_, nodes) -> pingResults.remove(nodes.first().id) }
            AppLog.i(TAG, "[PING] групп=" + groups.size + ", туннель поднят=" + useTunnel)
            try {
                withTimeoutOrNull(PING_BUDGET_MS) {
                    val gate = Semaphore(8)
                    coroutineScope {
                        groups.forEach { (provider, nodes) ->
                            val server = nodes.first()
                            launch {
                                gate.withPermit {
                                    val pingSettings = pingSettingsFor(provider)
                                    val value = runCatching {
                                        if (PingService.usesProxyProbe(pingSettings)) {
                                            PingService.probeGroup(nodes, pingSettings)
                                        } else {
                                            PingService.ping(server, pingSettings, useTunnel)
                                        }
                                    }.getOrNull()
                                    results[server.id] = value
                                    if (value != null) pingResults[server.id] = value
                                }
                            }
                        }
                    }
                }
                val missing = groups.filter { results[it.second.first().id] == null }
                if (missing.isNotEmpty()) {
                    AppLog.i(TAG, "[PING] быстрый замер не успел для " + missing.size + " групп — TCP-добор")
                    coroutineScope {
                        missing.map { (_, nodes) ->
                            val server = nodes.first()
                            async(Dispatchers.IO) {
                                server to runCatching {
                                    xbar.desktop.core.PingService.tcpPing(server, PING_RETRY_MS.toInt())
                                }.getOrNull()
                            }
                        }.forEach { deferred ->
                            val (server, value) = deferred.await()
                            results[server.id] = value
                            if (value != null) pingResults[server.id] = value
                        }
                    }
                }
                // Явные нули: строка показывает «н/д», а не пустоту.
                groups.forEach { (_, nodes) ->
                    val server = nodes.first()
                    pingResults[server.id] = results[server.id]?.takeIf { it > 0 }
                }
                AppLog.i(TAG, "[PING] готово: " + results.values.count { it != null } + "/" + groups.size)
            } finally {
                pingInProgress = false
            }
        }
    }

    /** Замер одного узла (кнопка «Пинг» активной строки): результат сразу в pingResults. */
    suspend fun measurePing(server: Server, viaTunnel: Boolean = true): Int? {
        val provider = profile.providers.firstOrNull { it.id == server.providerId }
        val pingSettings = pingSettingsFor(provider)
        val value = runCatching {
            if (PingService.usesProxyProbe(pingSettings)) {
                PingService.probeGroup(listOf(server), pingSettings)
            } else {
                PingService.ping(server, pingSettings, viaTunnel)
            }
        }.getOrNull()
        pingResults[server.id] = value
        return value
    }

    /** Метод пинга узла: ручной выбор > ping-type подписки > локальная настройка. */
    private fun pingSettingsFor(provider: Provider?): Settings {
        if (provider == null) return settings
        val method = SettingsMerge.pingMethod(
            settings.pingMethod.takeIf { settings.pingMethodExplicit },
            provider.param(Managed.PING_TYPE)?.takeIf { provider.isParamEnabled(Managed.PING_TYPE) },
            settings.pingMethod,
        )
        var next = settings.copy(pingMethod = method)
        if (provider.isParamEnabled(Managed.CHECK_URL)) {
            provider.param(Managed.CHECK_URL)?.trim()?.takeIf { it.isNotEmpty() }?.let {
                next = next.copy(pingUrl = it)
            }
        }
        if (provider.isParamEnabled(Managed.PROXY_PING_TIMEOUT)) {
            provider.param(Managed.PROXY_PING_TIMEOUT)?.trim()?.toIntOrNull()?.let {
                next = next.copy(pingTimeout = it.coerceIn(5, 30))
            }
        }
        return next
    }

    /**
     * check-url-via-proxy подписки: после подключения проверяем её URL через локальный SOCKS.
     * Результат только в журнал — отдельного экрана у проверки нет.
     */
    private suspend fun checkUrlViaProxy(server: Server) {
        val provider = profile.providers.firstOrNull { it.id == server.providerId } ?: return
        if (!provider.isParamEnabled(Managed.CHECK_URL)) return
        val url = provider.param(Managed.CHECK_URL) ?: return
        val code: Int? = withContext(Dispatchers.IO) {
            runCatching {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", settings.socksPort))
                val connection = URL(url).openConnection(proxy) as HttpURLConnection
                connection.connectTimeout = 8_000
                connection.readTimeout = 8_000
                connection.requestMethod = "GET"
                try {
                    connection.responseCode
                } finally {
                    connection.disconnect()
                }
            }.getOrElse {
                AppLog.w(TAG, "[CHECK] " + url + " не проверен: " + it.message)
                return@withContext null
            }
        }
        if (code != null) AppLog.i(TAG, "[CHECK] " + url + " → HTTP " + code)
    }

    // ------------------------------------------------------------ порядок провайдеров

    fun setProviderPinned(providerId: String, pinned: Boolean) {
        profile = profile.copy(providers = profile.providers.map { if (it.id == providerId) it.copy(pinned = pinned) else it })
        persist()
    }

    /** Перестановка провайдера в списке: -1 вверх, +1 вниз. */
    fun moveProvider(providerId: String, delta: Int) {
        val list = profile.providers.toMutableList()
        val from = list.indexOfFirst { it.id == providerId }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        val moved = list.removeAt(from)
        list.add(to, moved)
        profile = profile.copy(providers = list.mapIndexed { index, p -> p.copy(order = index) })
        persist()
    }

    /** Включение/выключение функции, переданной подпиской (для всех провайдеров). */
    fun setFeatureEnabled(key: String, enabled: Boolean) {
        profile = profile.copy(providers = profile.providers.map { p ->
            p.copy(disabledFeatures = if (enabled) p.disabledFeatures - key else (p.disabledFeatures + key).distinct())
        })
        persist()
    }

    /** Включение/выключение параметра управления из подписки (для всех провайдеров). */
    fun setParamEnabled(key: String, enabled: Boolean) {
        profile = profile.copy(providers = profile.providers.map { p ->
            p.copy(disabledParams = if (enabled) p.disabledParams - key else (p.disabledParams + key).distinct())
        })
        persist()
    }

    // ------------------------------------------------------------ режим туннеля

    /** TUN требует прав администратора: без них UI показывает диалог и вызывает [restartElevated]. */
    val tunNeedsElevation: Boolean get() = platform.tunAccess() !is TunAccess.Granted

    /** Состояние прав TUN: UI отличает Missing (можно выдать) от Unsupported (нельзя). */
    val tunAccessState: TunAccess get() = platform.tunAccess()

    fun setTunnelMode(tun: Boolean) = updateSettings { it.copy(useTun = tun) }

    /** true, когда запрошен перезапуск с UAC: старая копия должна освободить блокировку и выйти. */
    var exitForRestart by mutableStateOf(false)
        private set

    /**
     * Перезапуск с UAC и автоподключением к выбранному узлу (FR-015).
     * Блокировку одного экземпляра освобождаем ДО запуска: иначе новая копия сразу выходит.
     */
    fun restartElevated() {
        val name = activeServer?.name.orEmpty()
        profile = profile.copy(
            settings = profile.settings.copy(useTun = true),
            pendingConnect = name,
        )
        persist()
        InstanceLock.release()
        val result = platform.requestTunAccess(name.ifBlank { null })
        when (result.outcome) {
            TunRequestResult.Outcome.RESTARTING -> exitForRestart = true
            TunRequestResult.Outcome.GRANTED -> {
                // Linux: capabilities выданы на месте, приложение продолжает работать.
                // Блокировку возвращаем, иначе рядом сможет стартовать второй экземпляр.
                InstanceLock.acquire()
                profile = profile.copy(pendingConnect = "")
                persist()
                toast = "Права TUN выданы"
            }
            else -> {
                InstanceLock.acquire()
                profile = profile.copy(settings = profile.settings.copy(useTun = false), pendingConnect = "")
                persist()
                toast = result.message ?: "Запуск с правами администратора отменён"
            }
        }
    }

    // ------------------------------------------------------------ обслуживание

    var updateStatus by mutableStateOf("")
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateDownloading by mutableStateOf(false)
        private set
    var updateProgress by mutableStateOf(0f)
        private set
    var updateReadyFile by mutableStateOf<java.io.File?>(null)
        private set
    var updateReleaseUrl by mutableStateOf<String?>(null)
        private set

    /** Версия из последнего ответа GitHub: нужна для проверки установщика перед запуском. */
    private var updateVersion: String? = null

    /** Помощник установки запущен: приложению нужно выйти, иначе файлы заняты. */
    var exitForUpdate by mutableStateOf(false)
        private set

    private var updateJob: Job? = null

    /** При старте: если автообновление включено — проверяем сразу, без интервала. */
    fun maybeCheckUpdates() {
        if (!settings.updateCheckEnabled) return
        checkUpdates()
    }

    fun checkUpdates() {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        updateStatus = "Проверяю обновления…"
        scope.launch {
            when (val result = UpdateService.check(settings.repoUrl, AppVersion.VERSION)) {
                is UpdateService.CheckResult.Available -> {
                    updateVersion = result.latest
                    updateReleaseUrl = result.releaseUrl
                    updateStatus = "Доступна версия " + result.latest + " · установлена " + AppVersion.VERSION
                    val asset = result.asset
                    if (asset != null) {
                        downloadUpdate(asset)
                    } else {
                        updateStatus += " · в релизе нет MSI, откройте страницу релиза"
                    }
                }
                is UpdateService.CheckResult.UpToDate -> {
                    updateVersion = null
                    updateReleaseUrl = null
                    updateReadyFile = null
                    updateProgress = 0f
                    updateStatus = "Установлена последняя версия " + result.current
                }
                is UpdateService.CheckResult.Failed -> updateStatus = "Не удалось проверить: " + result.message
            }
            updateSettings { it.copy(lastUpdateCheckAt = System.currentTimeMillis()) }
            updateChecking = false
        }
    }

    private fun downloadUpdate(asset: UpdateService.Asset) {
        if (updateDownloading) return
        val target = Paths.updatesDir.resolve(asset.name)
        if (updateReadyFile?.name == asset.name && updateReadyFile?.exists() == true) {
            updateStatus = "Обновление " + asset.name + " уже скачано"
            return
        }
        updateDownloading = true
        updateProgress = 0f
        updateStatus = "Скачиваю обновление…"
        var reported = 0L
        updateJob = scope.launch {
            try {
                val file = UpdateService.download(asset, target) { received, total ->
                    // В UI пишем не чаще раза в мегабайт: состояние Compose меняется на главном потоке.
                    val done = total > 0 && received >= total
                    if (!done && received - reported < 1_000_000L) return@download
                    reported = received
                    scope.launch(Dispatchers.Main) {
                        updateProgress = if (total > 0) (received.toFloat() / total).coerceIn(0f, 1f) else 0f
                        updateStatus = if (total > 0) {
                            "Скачиваю обновление… " + (updateProgress * 100).toInt() + "%"
                        } else {
                            "Скачиваю обновление… " + formatMegabytes(received)
                        }
                    }
                }
                updateReadyFile = file.toFile()
                updateProgress = 1f
                updateStatus = "Обновление " + asset.name + " готово — нажмите «Установить»"
            } catch (e: Exception) {
                AppLog.e("Update", "Обновление не скачано", e)
                updateProgress = 0f
                updateStatus = "Не удалось скачать обновление: " + (e.message ?: "ошибка сети")
            } finally {
                updateDownloading = false
            }
        }
    }

    /**
     * Запускает установщик через Platform: Windows ставит MSI помощником PowerShell,
     * Linux — .deb через pkexec или tar.gz распаковкой. Помощник обеих ОС ждёт выхода
     * X-BAR, ставит пакет и перезапускает приложение (UAC/pkexec покажет установщик).
     */
    fun installUpdate() {
        val file = updateReadyFile
        if (file == null || !file.exists() || file.length() <= 0L) {
            updateStatus = "Установщик не найден — проверьте обновления ещё раз"
            return
        }
        // Как isStaleArchive на Android: файл прошлого релиза ставить бессмысленно.
        val version = updateVersion ?: installerVersion(file.name)
        if (isStaleInstaller(version, AppVersion.VERSION)) {
            AppLog.w("Update", "Установщик " + file.name + " не новее " + AppVersion.VERSION + " — удаляю и проверяю заново")
            runCatching { file.delete() }
            updateReadyFile = null
            updateProgress = 0f
            updateStatus = "Скачанный установщик не новее установленной версии — проверяю заново"
            checkUpdates()
            return
        }
        // Путь запущенного jpackage-приложения: Windows без него ставит MSI отдельным окном,
        // Linux — что именно перезапустить; в тестах и при запуске из jar его нет.
        val exePath = System.getProperty("jpackage.app-path")
        val targetVersion = version ?: AppVersion.VERSION
        val result = platform.installUpdate(file.toPath(), targetVersion, exePath?.let(Path::of))
        if (result.launched) {
            updateStatus = result.message ?: "Устанавливаю обновление…"
            exitForUpdate = updateExitRequired(result.launched, exePath)
            AppLog.i("Update", "Установщик запущен: " + file.name + (if (exePath == null) " (без exePath)" else ""))
        } else {
            updateStatus = result.message ?: "Не удалось запустить установщик"
            AppLog.e("Update", "Установщик не запущен: " + file.name)
        }
    }

    /** Сообщение после перезапуска: помощник пишет, установился ли пакет. */
    private fun reportInstallResult() {
        val file = Paths.updatesDir.resolve("update-result.txt")
        if (!java.nio.file.Files.exists(file)) return
        val parsed = runCatching { parseInstallResult(java.nio.file.Files.readString(file)) }.getOrNull()
        runCatching { java.nio.file.Files.deleteIfExists(file) }
        if (parsed == null) return
        val message = if (parsed.ok) {
            if (UpdateService.compareVersionNames(parsed.version, AppVersion.VERSION) <= 0) {
                "X-BAR обновлён до " + parsed.version
            } else {
                "Установщик завершён — ожидалась версия " + parsed.version
            }
        } else {
            "Обновление " + parsed.version + " не установилось (код " + parsed.code + ")" +
                if (parsed.message.isNotBlank()) ": " + parsed.message else ""
        }
        AppLog.i("Update", message)
        toast = message
    }

    private fun formatMegabytes(bytes: Long): String =
        String.format(java.util.Locale.US, "%.1f МБ", bytes / 1024.0 / 1024.0)

    fun exportBackup(file: java.io.File): Boolean = runCatching {
        file.writeText(BackupManager.export(profile), Charsets.UTF_8)
        toast = "Сохранено: " + file.name
    }.onFailure {
        AppLog.e("Backup", "Экспорт не удался", it)
        toast = "Не удалось сохранить файл"
    }.isSuccess

    fun importBackup(file: java.io.File): Boolean = runCatching {
        val (restored, info) = BackupManager.import(file.readText(Charsets.UTF_8))
        profile = restored
        activeServerId = restored.servers.firstOrNull { it.id == restored.lastServerId }?.id
        persist()
        toast = "Импортировано: " + file.name + " (" + info.providers + " провайдеров, " + info.servers + " узлов)"
    }.onFailure {
        AppLog.e("Backup", "Импорт не удался", it)
        toast = it.message ?: "Не удалось импортировать файл"
    }.isSuccess

    /** Сброс настроек: подписки и узлы остаются (как factoryReset в Android). */
    fun resetSettings() {
        profile = profile.copy(settings = Settings())
        persist()
        toast = "Настройки сброшены к значениям по умолчанию"
    }

    // ------------------------------------------------------------ сохранение
    private fun persist() {
        runCatching { Profiles.saveMerging(profile, Paths.settingsFile) }
            .onFailure { AppLog.w("Settings", "Не удалось сохранить настройки: " + it.message) }
    }
}

/**
 * Нужно ли выходить после запуска установщика. Помощник Windows (PowerShell) и Linux (sh)
 * ждёт PID приложения и перезапускает его — тогда выходим. Портативный MSI на Windows
 * открывается отдельным окном без ожидания PID, и приложение продолжает работать.
 */
internal fun updateExitRequired(launched: Boolean, exePath: String?): Boolean = launched && exePath != null

/** Прибавить дельты трафика к счётчикам сессии. */
fun TrafficStats.plus(uploadDelta: Long, downloadDelta: Long): TrafficStats = copy(
    upload = upload + uploadDelta,
    download = download + downloadDelta,
    total = total + uploadDelta + downloadDelta,
)

val Server.authority: String get() = address + ":" + port
