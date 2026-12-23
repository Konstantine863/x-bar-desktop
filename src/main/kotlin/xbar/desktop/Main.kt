package xbar.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import xbar.desktop.ui.trayImage
import xbar.desktop.win.TrayApp
import xbar.desktop.win.TrayMenuItem
import xbar.desktop.win.TrayMenuWindow
import xbar.desktop.win.TrayMenuStyle
import xbar.desktop.cli.XbarCli
import xbar.desktop.core.DeepLink
import xbar.desktop.data.AppLog
import xbar.desktop.data.HwidStore
import xbar.desktop.data.InstanceLock
import xbar.desktop.data.Paths
import xbar.desktop.model.AppModel
import xbar.desktop.model.SessionState
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.screens.AddSubscriptionScreen
import xbar.desktop.ui.screens.AssistantScreen
import xbar.desktop.ui.screens.AssistantTask
import xbar.desktop.ui.screens.DevScreen
import xbar.desktop.ui.screens.LogsScreen
import xbar.desktop.ui.screens.QrShareScreen
import xbar.desktop.ui.screens.ServerListScreen
import xbar.desktop.ui.screens.SettingsScreen
import xbar.desktop.ui.theme.XbarTheme
import xbar.desktop.ui.theme.settingsTheme
import xbar.desktop.ui.blankIcon

/** Экраны приложения (навигация как в Android: servers / settings / add-subscription / logs / dev / assistant). */
private enum class Screen { Servers, QrShare, Settings, AddSubscription, Logs, Dev, Assistant }

fun main(args: Array<String>) {
    val arguments = mainArguments(args)
    // --smoke-test: проверка запуска на целевой ОС без окна, трея и ядра (FR-021).
    // Root здесь разрешён: проверяется только сборка/пути/журнал.
    if ("--smoke-test" in arguments) {
        Paths.ensureDirs()
        AppLog.i("App", "Smoke OK")
        return
    }
    // GUI на Linux — обычный пользователь: TUN-права выдаются через pkexec, root ломает профиль
    // в XDG-каталогах и запускает окно от суперпользователя (FR-030).
    val platform = Platforms.current
    if (platform.os == OsFamily.LINUX && platform.isElevated()) {
        AppLog.e("App", "X-BAR не запускается от root: TUN-права выдаются через pkexec, GUI — обычный пользователь")
        kotlin.system.exitProcess(1)
    }
    // Headless-консоль Linux: без Compose, окна и трея (ветка 003-linux-cli).
    if (arguments.firstOrNull() == "cli") {
        kotlin.system.exitProcess(XbarCli().run(arguments.drop(1)))
    }
    application { AppRoot(arguments) }
}

@Composable
private fun ApplicationScope.AppRoot(arguments: List<String>) {
    Paths.ensureDirs()
    HwidStore.load()
    if (!InstanceLock.acquire()) {
        DeepLink.find(arguments)?.let { DeepLink.sendToRunningInstance(Paths.dataDir, it) }
        AppLog.w("App", "Второй экземпляр не запущен")
        kotlin.system.exitProcess(0)
    }
    AppLog.i("App", "Запуск X-BAR")
    AppLog.logPlatformInfo()

    val model = remember { AppModel() }
    AppLog.verbose = model.settings.verboseLogging
    AppLog.setRetentionDays(model.settings.logRetentionDays)

    // --settings открывает настройки сразу: так снимаются скриншоты без кликов.
    var screen by remember { mutableStateOf(if ("--settings" in arguments) Screen.Settings else Screen.Servers) }
    var windowVisible by remember { mutableStateOf(!("--tray" in arguments && Platforms.current.traySupported())) }
    var exitRequested by remember { mutableStateOf(false) }
    var pendingConnectApplied by remember { mutableStateOf(false) }
    var autostart by remember { mutableStateOf(Platforms.current.autostartEnabled()) }

    // Новое окно создаётся после переключения windowVisible — поднимаем его уже показанным.
    LaunchedEffect(windowVisible) {
        if (windowVisible) {
            delay(150)
            bringWindowToFront()
        }
    }

    // После запроса UAC старая копия выходит, чтобы новая заняла единственный экземпляр.
    LaunchedEffect(model.exitForRestart) {
        if (model.exitForRestart) {
            model.shutdown()
            TrayApp.remove()
            InstanceLock.release()
            exitApplication()
        }
    }

    // --autoconnect <имя узла>: новая копия после UAC подключается к тому же узлу.
    LaunchedEffect(Unit) {
        if (!pendingConnectApplied) {
            pendingConnectApplied = true
            runCatching { Platforms.current.registerUriScheme() }
                .onSuccess { if (!it.ok) AppLog.w("App", "xbar://: " + it.message) }
                .onFailure { AppLog.w("App", "xbar://: " + it.message) }
            val target = mainArgumentsPendingConnect(arguments)
                ?: model.profile.pendingConnect.takeIf { it.isNotBlank() }
            if (!target.isNullOrBlank()) {
                val server = model.servers.firstOrNull { it.name == target }
                if (server != null) {
                    model.connect(server)
                    model.clearPendingConnect()
                }
            }
            if (model.settings.pingOnStartup) model.pingAll()
            model.maybeCheckUpdates()
            DeepLink.find(arguments)?.let { raw ->
                val link = DeepLink.parse(raw)
                windowVisible = true
                if (link?.subscriptionUrl != null) {
                    screen = Screen.Servers
                    model.addProvider(link.subscriptionUrl)
                } else {
                    bringWindowToFront()
                }
            }
        }
    }

    // Ссылка из второго экземпляра (xbar://): показываем окно и импортируем подписку, если она в ссылке.
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val raw = DeepLink.consumePending(Paths.dataDir) ?: continue
            val link = DeepLink.parse(raw)
            windowVisible = true
            if (link?.subscriptionUrl != null) {
                screen = Screen.Servers
                model.addProvider(link.subscriptionUrl)
            }
            bringWindowToFront()
        }
    }

    // Размер окна из настроек: маленькое/среднее/большое (ширина одна — как в Android-эталоне).
    val windowSize = when (model.settings.windowSize) {
        "small" -> DpSize(420.dp, 470.dp)
        "large" -> DpSize(420.dp, 820.dp)
        else -> DpSize(420.dp, 585.dp)
    }
    val windowState = rememberWindowState(
        size = windowSize,
        position = WindowPosition(Alignment.TopEnd),
    )
    LaunchedEffect(model.settings.windowSize) {
        windowState.size = windowSize
    }

    if (windowVisible) {
        Window(
            onCloseRequest = {
                when (TrayApp.closeAction(TrayApp.available, model.settings.closeToTray)) {
                    // Трей есть — окно прячется, процесс живёт в значке (Windows-поведение сохранено).
                    TrayApp.CloseAction.HIDE -> windowVisible = false
                    // Трея нет — выход, иначе процесс остался бы без окна и без значка.
                    TrayApp.CloseAction.EXIT -> exitRequested = true
                }
            },
            state = windowState,
            title = "X-BAR",
            // «Фиксация окна»: держим окно поверх остальных, пока пользователь не выключит.
            alwaysOnTop = model.settings.windowPinned,
            // Иконка в заголовке AWT-окна не нужна: значок продукта живёт в exe и трее (просьба 10.12.2026).
            icon = blankIcon(),
        ) {
            // Тёмная шапка нативного окна: Windows иначе рисует белый заголовок поверх тёмной темы.
            val titleBarDark = settingsTheme(model.settings).isDark
            LaunchedEffect(titleBarDark) {
                repeat(10) {
                    if (Platforms.current.applyTitleBar(window, titleBarDark)) return@LaunchedEffect
                    delay(100)
                }
            }
            XbarTheme(model.settings) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    AnimatedContent(
                        targetState = screen,
                        modifier = Modifier.fillMaxSize(),
                        transitionSpec = {
                            // Вперёд — новый экран въезжает справа, назад — слева.
                            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(tween(240)) { direction * it / 6 } + fadeIn(tween(240)))
                                .togetherWith(slideOutHorizontally(tween(180)) { -direction * it / 10 } + fadeOut(tween(180)))
                        },
                        label = "screen",
                    ) { current ->
                    when (current) {
                        Screen.Servers -> ServerListScreen(
                            model = model,
                            onAddProvider = { screen = Screen.AddSubscription },
                            onOpenQrShare = { screen = Screen.QrShare },
                            onOpenSettings = { screen = Screen.Settings },
                        )

                        Screen.QrShare -> QrShareScreen(
                            model = model,
                            onBack = { screen = Screen.Servers },
                        )

                        Screen.Settings -> SettingsScreen(
                            model = model,
                            onBack = { screen = Screen.Servers },
                            onOpenLogs = { screen = Screen.Logs },
                            onOpenDev = { screen = Screen.Dev },
                            onOpenAssistant = { screen = Screen.Assistant },
                        )

                        Screen.AddSubscription -> AddSubscriptionScreen(
                            model = model,
                            onBack = { screen = Screen.Servers },
                            onSave = { url ->
                                model.addProvider(url)
                                screen = Screen.Servers
                            },
                        )

                        Screen.Logs -> LogsScreen(model = model, onBack = { screen = Screen.Settings })
                        Screen.Dev -> DevScreen(model = model, onBack = { screen = Screen.Settings })
                        Screen.Assistant -> AssistantScreen(model = model, onBack = { screen = Screen.Settings })
                    }
                    }
                    ToastHost(model)
                }
            }
        }
    }

    // Трей на AWT (а не Compose Tray): Windows-уведомления доступны только у java.awt.TrayIcon.
    LaunchedEffect(Unit) {
        if (!Platforms.current.traySupported()) {
            AppLog.w("App", "Трей недоступен: нет SystemTray")
            windowVisible = true
            model.toast = "Системный трей недоступен — окно открыто"
            return@LaunchedEffect
        }
        val installed = TrayApp.install(
            image = trayImage(),
            tooltip = "X-BAR",
            onOpen = { windowVisible = true },
            // Пункты собираются в момент открытия: AWT-трей не перерисовывает меню сам.
            onMenu = { x, y ->
                TrayMenuWindow.show(
                    x,
                    y,
                    trayMenuItems(
                        model = model,
                        autostart = autostart,
                        onAutostart = { value ->
                            autostart = value
                            model.updateSettings { s -> s.copy(autoStart = value) }
                            val result = Platforms.current.setAutostart(value)
                            if (!result.ok) model.toast = result.message ?: "Автозапуск не изменён"
                        },
                        onOpen = { windowVisible = true },
                        onAssistant = { screen = Screen.Assistant; windowVisible = true },
                        onExit = { exitRequested = true },
                    ),
                    TrayMenuStyle(
                        textColor = model.settings.textColorMenu?.toLongOrNull(16)?.toInt(),
                        fontScale = model.settings.fontScale,
                    ),
                )
            },
        )
        if (installed) {
            AppLog.i("App", "Трей установлен")
        } else {
            // TrayApp.install мог упасть не только из-за отсутствия SystemTray: --tray оставил бы окно скрытым.
            AppLog.w("App", "Трей не установлен — окно открыто")
            windowVisible = true
            model.toast = "Системный трей недоступен — окно открыто"
        }
    }

    LaunchedEffect(model.isConnected) {
        TrayApp.setTooltip(if (model.isConnected) "X-BAR — подключено" else "X-BAR — выключено")
    }

    // Ответ помощника готов: если окно скрыто или открыт другой экран — уведомляем через трей.
    var lastCompletedAnswers by remember { mutableStateOf(AssistantTask.completedCount) }
    LaunchedEffect(AssistantTask.completedCount) {
        val count = AssistantTask.completedCount
        if (count > lastCompletedAnswers && (!windowVisible || screen != Screen.Assistant)) {
            runCatching { TrayApp.showMessage("Помощник", "Ответ готов") }
        }
        lastCompletedAnswers = count
    }

    LaunchedEffect(exitRequested) {
        if (exitRequested) {
            model.shutdown()
            TrayApp.remove()
            InstanceLock.release()
            exitApplication()
        }
    }

    // Установка обновления: выходим, помощник ждёт PID и запускает msiexec.
    LaunchedEffect(model.exitForUpdate) {
        if (model.exitForUpdate) {
            model.shutdown()
            TrayApp.remove()
            InstanceLock.release()
            exitApplication()
        }
    }
}

/** Пункты меню трея — собираются в момент открытия, поэтому состояние всегда актуально. */
private fun trayMenuItems(
    model: AppModel,
    autostart: Boolean,
    onAutostart: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onAssistant: () -> Unit,
    onExit: () -> Unit,
): List<TrayMenuItem> {
    val status = when {
        model.isConnected -> model.activeServer?.name ?: "Подключено"
        model.sessionState == SessionState.Connecting -> "Подключение…"
        model.sessionState == SessionState.Error -> "Ошибка"
        else -> "Выключено"
    }
    return listOf(
        TrayMenuItem(label = "X-BAR", hint = status, header = true),
        TrayMenuItem(
            label = if (model.isConnected) "Отключиться" else "Подключиться",
            separatorBefore = true,
            onClick = { model.toggleConnection() },
        ),
        TrayMenuItem(
            label = "Пинг узла",
            enabled = model.providers.isNotEmpty(),
            onClick = { model.pingAll(model.activeServer?.providerId) },
        ),
        TrayMenuItem(label = "Открыть X-BAR", separatorBefore = true, onClick = onOpen),
        TrayMenuItem(label = "Помощник", onClick = onAssistant),
        TrayMenuItem(
            label = "Автозапуск",
            checked = autostart,
            checkable = true,
            onClick = { onAutostart(!autostart) },
        ),
        TrayMenuItem(
            label = "Режим: " + if (model.settings.useTun) "TUN" else "Прокси",
            hint = if (model.settings.useTun) "→ Прокси" else "→ TUN",
            onClick = { toggleModeFromTray(model) },
        ),
        TrayMenuItem(label = "Выход", danger = true, separatorBefore = true, onClick = onExit),
    )
}

/** Переключение прокси/TUN из трея: TUN требует прав (диалог и pkexec — в главном окне). */
private fun toggleModeFromTray(model: AppModel) {
    if (model.settings.useTun) {
        model.setTunnelMode(false)
        return
    }
    if (model.tunNeedsElevation) {
        model.toast = "Режим TUN требует прав администратора — включите его в окне X-BAR"
    } else {
        model.setTunnelMode(true)
    }
}

/** Короткие сообщения модели (подписка сохранена, прокси не включился и т.п.). */
@androidx.compose.runtime.Composable
private fun BoxScope.ToastHost(model: AppModel) {
    val text = model.toast
    LaunchedEffect(text) {
        if (text != null) {
            delay(2400)
            model.toast = null
        }
    }
    if (text != null) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

private fun mainArguments(args: Array<String> = emptyArray()): List<String> {
    // Launcher jpackage может не отдать аргументы через ProcessHandle — берём ещё и sun.java.command.
    val fromProcess = runCatching {
        ProcessHandle.current().info().arguments().orElse(emptyArray()).toList()
    }.getOrNull().orEmpty()
    val fromCommand = System.getProperty("sun.java.command")
        ?.split(' ')
        ?.drop(1)
        .orEmpty()
    return (args.toList() + fromProcess + fromCommand).distinct()
}

private fun mainArgumentsPendingConnect(arguments: List<String>): String? {
    val index = arguments.indexOf("--autoconnect")
    return if (index >= 0 && index + 1 < arguments.size) arguments[index + 1] else null
}

/** Окно могло быть свёрнуто или спрятано в трей — поднимаем его поверх остальных. */
private fun bringWindowToFront() {
    runCatching {
        for (window in java.awt.Window.getWindows()) {
            if (window is java.awt.Frame && window.isShowing && window.title == "X-BAR") {
                window.toFront()
                window.requestFocus()
            }
        }
    }
}
