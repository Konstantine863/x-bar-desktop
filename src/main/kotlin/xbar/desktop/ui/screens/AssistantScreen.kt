package xbar.desktop.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xbar.desktop.data.AppLog
import xbar.desktop.model.AppModel
import xbar.desktop.model.Managed
import xbar.desktop.model.Provider
import xbar.desktop.model.SessionState
import xbar.desktop.core.AssistantModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.RandomAccessFile
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val TAG = "Assistant"
private const val LOG_TAIL_BYTES = 200 * 1024
private const val LOG_DIAGNOSTICS_CHARS = 6000
private const val MAX_FINDINGS = 8
private const val TRAFFIC_IDLE_MS = 30_000L
private const val SAMPLE_LIMIT = 200

private const val CONNECTED_MARK = "[CONNECT] состояние CONNECTED"

private val TRAFFIC_TOTAL =
    Regex("""\[TRAFFIC] итого upload=(\d+), download=(\d+).*?дельта (\d+)/(\d+)""")

private val HWID_PATTERN = Regex(
    "x-hwid-(?:limit|max-devices-reached)|" +
        "hwid.*(?:лимит|limit|превыш|exceed|занят|ban|block|too many)|" +
        "(?:лимит|limit|превыш|exceed|too many).*(?:устройств|device)|" +
        "устройств.*(?:лимит|превыш|макс|too many|limit)",
    RegexOption.IGNORE_CASE,
)

/** Вопросы про саму модель: отвечаем из кода, а не диагностикой. */
internal val IDENTITY_QUESTION = Regex(
    "что ты за модель|что ты за ии|кто ты|какая ты модель|какая модель|" +
        "chto ty|kto ty|what model|who are you|what are you|which model",
    RegexOption.IGNORE_CASE,
)

/** Вопрос «кто ты»: отвечаем из кода, не тратя запуск модели. */
internal const val IDENTITY_ANSWER =
    "Я помощник X-BAR: разбираю проблемы подключения по журналу и настройкам приложения. " +
        "Если локальная модель скачана и запущена, отвечаю ей; иначе работаю офлайн по правилам."

/** Находки правил + хвост лога: отвечаем по реальным данным. */
internal val TECHNICAL_QUESTION = Regex(
    "vpn|подключ|туннел|прокси|пинг|узел|сервер|групп|лог|ошибк|не работ|блокир|tls|dns|трафик",
    RegexOption.IGNORE_CASE,
)

internal const val NON_TECHNICAL_ANSWER =
    "Я разбираю только технические вопросы о подключении: VPN, узлы, подписки, журнал и ошибки."

internal const val EXPLAIN_QUESTION = "Объясни последнюю ошибку из лога простыми словами и что сделать?"
internal const val ALL_ERRORS_QUESTION = "Найди и объясни все ошибки из лога за выбранный период и что сделать?"
internal const val ALL_LOG_QUESTION = "Разбери весь лог за выбранный период: что не так и что сделать?"

private val LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
private val ERROR_LEVEL = Regex(" [WE]/")

/** Насколько находка важна: ERROR ломает подключение, WARNING — нестабильность. */
internal enum class Severity { OK, WARNING, ERROR }

internal data class Finding(
    val severity: Severity,
    val title: String,
    val detail: String,
    val hint: String,
)

internal data class LogLine(val time: Long?, val text: String)

/** Период журнала для умной проверки и вопросов (как на Android). */
internal enum class LogPeriod(val label: String, val millis: Long?) {
    HOUR("Час", 3_600_000L),
    DAY("День", 86_400_000L),
    WEEK("Неделя", 604_800_000L),
    ALL("Всё", null);

    fun cutoff(now: Long): Long? = millis?.let { now - it }
}

private class Rule(
    val title: String,
    val severity: Severity,
    val hint: String,
    val pattern: Regex,
)

/**
 * Экран «Помощник» (порт Android AssistantScreen без локальной LLM):
 * отчёт RulesAssistant по последним 200 КБ app.log, состоянию туннеля и настройкам,
 * плюс офлайн-ответы по правилам.
 */
@Composable
fun AssistantScreen(model: AppModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    var logPeriod by remember { mutableStateOf(LogPeriod.WEEK) }
    var question by remember { mutableStateOf("") }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var modelStatus by remember {
        mutableStateOf(AssistantModel.currentStatus(model.settings.assistantModel))
    }

    suspend fun checkNow(period: LogPeriod): List<Finding> {
        val providers = model.providers
        val servers = model.servers.size
        val socksPort = model.settings.socksPort
        val state = model.sessionState
        val error = model.errorMessage
        return withContext(Dispatchers.IO) { analyze(providers, servers, socksPort, state, error, period) }
    }

    // Запуск и состояние запросов — на уровне приложения (AssistantTask): single-flight,
    // ответ не теряется при уходе с экрана и скрытии окна.
    LaunchedEffect(Unit) { AssistantTask.runCheck(logPeriod) { period -> checkNow(period) } }

    LaunchedEffect(model.settings.assistantModel) {
        while (true) {
            modelStatus = AssistantModel.currentStatus(model.settings.assistantModel)
            delay(400)
        }
    }

    ScreenScaffold(settings = model.settings, title = "Помощник", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CheckCard(
                analyzing = AssistantTask.busy,
                period = logPeriod,
                onPeriodChange = { chosen ->
                    logPeriod = chosen
                    AssistantTask.runCheck(chosen) { period -> checkNow(period) }
                },
                onCheck = { AssistantTask.runCheck(logPeriod) { period -> checkNow(period) } },
            )

            AssistantTask.findings?.forEach { finding -> FindingCard(finding) }

            AssistantModelCard(
                selected = model.settings.assistantModel,
                status = modelStatus,
                onSelect = { id -> model.updateSettings { it.copy(assistantModel = id) } },
                onDownload = {
                    val id = model.settings.assistantModel
                    downloadJob = scope.launch { AssistantModel.download(id) }
                },
                onCancel = {
                    downloadJob?.cancel()
                    downloadJob = null
                },
                onStart = {
                    val id = model.settings.assistantModel
                    scope.launch { AssistantModel.startServer(id) }
                },
                onStop = { AssistantModel.stopServer() },
                onDelete = { AssistantModel.deleteModel(model.settings.assistantModel) },
                showModelProcess = model.settings.devMode && model.settings.devMenuEnabled &&
                    model.settings.devShowModelProcess,
            )

            TunnelCard {
                Text(
                    text = "Спросить помощника",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Без модели ответ строится по правилам: находки в журнале, состояние туннеля " +
                        "и настройки. Если локальная модель запущена, отвечает она.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = question,
                    onValueChange = { value -> question = value },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                    placeholder = { Text("Например: почему не работает YouTube через VPN?") },
                )
                Button(
                    onClick = { AssistantTask.ask(question, logPeriod) },
                    enabled = question.isNotBlank() && !AssistantTask.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Спросить")
                }
                OutlinedButton(
                    onClick = {
                        question = EXPLAIN_QUESTION
                        AssistantTask.explainLastError(logPeriod) { period -> checkNow(period) }
                    },
                    enabled = !AssistantTask.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Разобрать последнюю ошибку")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            question = ALL_ERRORS_QUESTION
                            AssistantTask.askAboutAll(errorsOnly = true, period = logPeriod) { period -> checkNow(period) }
                        },
                        enabled = !AssistantTask.busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Отправить все ошибки")
                    }
                    OutlinedButton(
                        onClick = {
                            question = ALL_LOG_QUESTION
                            AssistantTask.askAboutAll(errorsOnly = false, period = logPeriod) { period -> checkNow(period) }
                        },
                        enabled = !AssistantTask.busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Отправить весь лог")
                    }
                }
                AssistantTask.answer?.let { text ->
                    if (AssistantTask.modelAnswer) {
                        Text(
                            text = "Ответ локальной модели",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun AssistantModelCard(
    selected: String,
    status: AssistantModel.Status,
    onSelect: (String) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
    showModelProcess: Boolean = false,
) {
    val selectedModel = AssistantModel.model(selected)
    var tab by remember { mutableStateOf(ModelTab.initial(selectedModel)) }
    var processExpanded by remember { mutableStateOf(false) }
    var processLog by remember { mutableStateOf("") }
    LaunchedEffect(processExpanded) {
        if (processExpanded) processLog = AssistantModel.logTail()
    }
    TunnelCard {
        Text(
            text = "Локальная модель",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Модель и llama.cpp скачиваются при первом использовании: в сборку они не входят. " +
                "Работает офлайн, сеть нужна только для загрузки.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModelTab.entries.forEach { option ->
                FilterChip(
                    selected = tab == option,
                    onClick = { tab = option },
                    label = { Text(option.label) },
                )
            }
        }
        val visibleModels = AssistantModel.models.filter(tab::includes)
        if (visibleModels.isEmpty()) {
            Text(
                text = "Скачанных моделей пока нет. Скачайте модель на вкладках «Рекомендуемые», «Лёгкие» или «Тяжёлые».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                visibleModels.forEach { option ->
                    FilterChip(
                        selected = option.id == selected,
                        onClick = { onSelect(option.id) },
                        label = { Text(option.label) },
                    )
                }
            }
        }
        Text(
            text = selectedModel.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (status) {
            is AssistantModel.Status.Downloading -> {
                val total = status.total
                if (total != null && total > 0L) {
                    LinearProgressIndicator(
                        progress = { (status.received.toDouble() / total).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Скачиваю: " + formatBytes(status.received) + " из " + formatBytes(total),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Скачиваю: " + formatBytes(status.received),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text("Отмена")
                }
            }

            is AssistantModel.Status.Running -> {
                Text(
                    text = "Работает на 127.0.0.1:" + status.port,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStop) { Text("Остановить") }
                    OutlinedButton(onClick = onDelete) { Text("Удалить модель") }
                }
            }

            AssistantModel.Status.Ready -> {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                    Text("Запустить")
                }
                OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Удалить модель")
                }
            }

            is AssistantModel.Status.Failed -> {
                Text(
                    text = status.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Text("Скачать снова")
                }
            }

            AssistantModel.Status.NotInstalled -> {
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Text("Скачать (" + formatBytes(AssistantModel.model(selected).approxBytes) + ")")
                }
            }
        }
        if (showModelProcess) {
            TextButton(onClick = { processExpanded = !processExpanded }) {
                Text(if (processExpanded) "Скрыть процесс модели" else "Показать процесс модели")
            }
            if (processExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = if (processLog.isBlank()) "Журнал llama-server пуст" else processLog,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CheckCard(
    analyzing: Boolean,
    period: LogPeriod,
    onPeriodChange: (LogPeriod) -> Unit,
    onCheck: () -> Unit,
) {
    TunnelCard {
        Text(
            text = "Умная проверка",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Анализ журнала за выбранный период, состояния туннеля и подписок. " +
                "Работает офлайн, без модели.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LogPeriod.entries.forEach { option ->
                FilterChip(
                    selected = option == period,
                    onClick = { onPeriodChange(option) },
                    label = { Text(option.label) },
                )
            }
        }
        Button(onClick = onCheck, enabled = !analyzing, modifier = Modifier.fillMaxWidth()) {
            Text(if (analyzing) "Проверяю…" else "Проверить")
        }
        if (analyzing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun FindingCard(finding: Finding) {
    val accent = when (finding.severity) {
        Severity.ERROR -> MaterialTheme.colorScheme.error
        Severity.WARNING -> MaterialTheme.colorScheme.tertiary
        Severity.OK -> MaterialTheme.colorScheme.primary
    }
    TunnelCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(10.dp)
                    .background(accent, CircleShape),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = finding.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = finding.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = finding.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = accent,
                )
            }
        }
    }
}

/**
 * Правила Android RulesAssistant.analyze на десктопных источниках:
 * хвост app.log, провайдеры/узлы и состояние туннеля из AppModel.
 */
private fun analyze(
    providers: List<Provider>,
    servers: Int,
    socksPort: Int,
    state: SessionState,
    error: String?,
    period: LogPeriod,
): List<Finding> {
    val now = System.currentTimeMillis()
    return analyzeFindings(
        providers = providers,
        servers = servers,
        socksPort = socksPort,
        state = state,
        error = error,
        allLines = readLogTail(period.cutoff(now)),
        now = now,
    )
}

/** Тело правил без чтения лога: lines и now передаются снаружи (так его проверяет тест). */
internal fun analyzeFindings(
    providers: List<Provider>,
    servers: Int,
    socksPort: Int,
    state: SessionState,
    error: String?,
    allLines: List<LogLine>,
    now: Long,
): List<Finding> {
    val lines = allLines
        // «Повторное нажатие» — служебный UI-лог, в анализ не идёт.
        .filterNot { it.text.contains("Повторное нажатие", ignoreCase = true) }

    val findings = mutableListOf<Finding>()
    val rules = listOf(
        Rule(
            title = "Сеть или узел блокируют TLS",
            severity = Severity.ERROR,
            hint = "Смените группу или узел и проверьте ping-type. " +
                "Если ошибка повторяется на всех узлах — TLS блокирует сеть оператора.",
            pattern = Regex(
                "TLS handshake timeout|i/o timeout|connection reset",
                RegexOption.IGNORE_CASE,
            ),
        ),
        Rule(
            title = "Не хватает geo-ассетов",
            severity = Severity.ERROR,
            hint = "Обновите подписку и перезапустите подключение. " +
                "Если не помогло — переустановите приложение: geoip.dat/geosite.dat повреждены.",
            pattern = Regex(
                "(?:geoip\\.dat|geosite|initCoreEnv).*(?:error|ошибк|failed|not found|не найден|отсутств)|" +
                    "(?:error|ошибк|failed|not found|не найден|отсутств).*(?:geoip\\.dat|geosite|initCoreEnv)",
                RegexOption.IGNORE_CASE,
            ),
        ),
        Rule(
            title = "Невалидный конфиг из подписки",
            severity = Severity.ERROR,
            hint = "Обновите подписку. Если ошибка повторяется — отправьте строку из лога в поддержку провайдера.",
            pattern = Regex("config error", RegexOption.IGNORE_CASE),
        ),
        Rule(
            title = "Локальный SOCKS не поднялся",
            severity = Severity.ERROR,
            hint = "Порт " + socksPort + " может быть занят. Перезапустите подключение " +
                "или смените SOCKS-порт в настройках туннеля.",
            pattern = Regex(
                "Failed to connect|socks.*(?:занят|error|ошибк|failed|refused)",
                RegexOption.IGNORE_CASE,
            ),
        ),
        Rule(
            title = "Проблемы DNS или маршрута",
            severity = Severity.ERROR,
            hint = "Проверьте DNS в настройках туннеля (DoH/локальный DNS), переключите сеть или узел.",
            pattern = Regex(
                "no route to host|unable to resolve|getaddrinfo|" +
                    "DNS.*(?:ошибк|недоступ|error|failed)",
                RegexOption.IGNORE_CASE,
            ),
        ),
        Rule(
            title = "Нестабильный канал",
            severity = Severity.WARNING,
            hint = "Watchdog переподключается из-за отсутствия трафика. " +
                "Смените узел или группу; watchdog отключается в настройках.",
            pattern = Regex(
                "\\[WATCHDOG] трафика нет|\\[WATCHDOG] попытки исчерпаны",
                RegexOption.IGNORE_CASE,
            ),
        ),
    )

    for (rule in rules) {
        val matched = lines.filter { rule.pattern.containsMatchIn(it.text) }
        if (matched.isNotEmpty()) {
            findings += Finding(
                severity = rule.severity,
                title = rule.title,
                detail = matchDetail(matched.size, matched.last().text),
                hint = rule.hint,
            )
        }
    }

    // Лимит устройств: сообщение в логе и/или флаг x-hwid-max-devices-reached в подписке.
    val hwidProviders = providers.filter { it.isParamEnabled(Managed.X_HWID_LIMIT) }
    val hwidMatches = lines.filter { HWID_PATTERN.containsMatchIn(it.text) }
    if (hwidProviders.isNotEmpty() || hwidMatches.isNotEmpty()) {
        val parts = mutableListOf<String>()
        if (hwidProviders.isNotEmpty()) {
            val titles = hwidProviders.joinToString(", ") { it.title.ifBlank { "без названия" } }
            parts += "Провайдер сообщает о лимите устройств: " + titles + "."
        }
        if (hwidMatches.isNotEmpty()) {
            parts += matchDetail(hwidMatches.size, hwidMatches.last().text)
        }
        findings += Finding(
            severity = Severity.ERROR,
            title = "Лимит устройств у провайдера",
            detail = parts.joinToString(" "),
            hint = "Отвяжите старое устройство в кабинете провайдера или обратитесь в поддержку — " +
                "новые подключения блокируются лимитом.",
        )
    }

    // Туннель поднят, но трафик не менялся дольше 30 с.
    trafficIdleMs(lines, now, state)?.let { idle ->
        findings += Finding(
            severity = Severity.WARNING,
            title = "Туннель поднят, но данные не идут",
            detail = "Состояние CONNECTED, трафик не менялся " + (idle / 1000) + " с.",
            hint = "Откройте любой сайт для проверки. Если страницы не грузятся — " +
                "переподключитесь или смените узел.",
        )
    }

    // Ошибка последней попытки подключения.
    if (state == SessionState.Error) {
        val message = error?.takeIf { it.isNotBlank() } ?: "состояние ERROR без текста ошибки"
        findings += Finding(
            severity = Severity.ERROR,
            title = "Ошибка подключения",
            detail = "Состояние: " + truncate(message),
            hint = "Выберите другой узел и повторите подключение; подробности — в журнале.",
        )
    }

    if (findings.isEmpty()) {
        findings += Finding(
            severity = Severity.OK,
            title = "Проблем не найдено",
            detail = summary(providers.size, servers, lines, state, error),
            hint = "Всё в порядке. Если что-то не работает — смените узел или переподключитесь.",
        )
    }

    val result = findings
        .distinctBy { it.title }
        .sortedByDescending { it.severity.ordinal }
        .take(MAX_FINDINGS)
    AppLog.i(TAG, "анализ: строк " + lines.size + ", находок " + result.size)
    return result
}

/**
 * Сколько миллисекунд данные не шли, если сейчас CONNECTED.
 * null — состояние не CONNECTED или по логу невозможно понять время.
 */
private fun trafficIdleMs(lines: List<LogLine>, now: Long, state: SessionState): Long? {
    if (state != SessionState.Connected) return null

    var connectedAt: Long? = null
    var lastFlowAt: Long? = null
    var prevUp: Long? = null
    var prevDown: Long? = null

    for (line in lines) {
        val time = line.time
        if (time != null && line.text.contains(CONNECTED_MARK)) connectedAt = time

        val match = TRAFFIC_TOTAL.find(line.text) ?: continue
        val up = match.groupValues[1].toLongOrNull() ?: continue
        val down = match.groupValues[2].toLongOrNull() ?: continue
        val deltaUp = match.groupValues[3].toLongOrNull() ?: 0L
        val deltaDown = match.groupValues[4].toLongOrNull() ?: 0L
        if (time == null) continue

        // Трафик шёл: тикер пишет дельту, а на старых сборках — только растущий итог.
        if (deltaUp > 0L || deltaDown > 0L) lastFlowAt = time
        if (prevUp != null && up > prevUp) lastFlowAt = time
        if (prevDown != null && down > prevDown) lastFlowAt = time
        prevUp = up
        prevDown = down
    }

    val since = listOfNotNull(connectedAt, lastFlowAt).maxOrNull() ?: return null
    val idle = now - since
    return idle.takeIf { it > TRAFFIC_IDLE_MS }
}

internal fun severityLabel(severity: Severity): String = when (severity) {
    Severity.ERROR -> "Ошибка"
    Severity.WARNING -> "Внимание"
    Severity.OK -> "OK"
}

private fun matchDetail(count: Int, lastLine: String): String =
    "Совпадений в логе: " + count + ". Последняя запись: " + truncate(lastLine)

private fun summary(
    providers: Int,
    servers: Int,
    lines: List<LogLine>,
    state: SessionState,
    error: String?,
): String {
    val stateText = when (state) {
        SessionState.Disconnected -> "отключено"
        SessionState.Connecting -> "подключение…"
        SessionState.Connected -> "подключено"
        SessionState.Reconnecting -> "переподключение…"
        SessionState.Error -> "ошибка"
    }
    val lastError = error?.takeIf { it.isNotBlank() }
        ?: lines.lastOrNull { it.text.contains(" E/") }?.text
    return buildString {
        append("Состояние: " + stateText + ". Узлов: " + servers + ", провайдеров: " + providers + ".")
        if (lastError != null) append(" Последняя ошибка: " + truncate(lastError, 160))
    }
}

/**
 * Находки правил + хвост лога в бюджете AssistantDiagnostics: лог читается с запасом,
 * итоговое усечение делает только AssistantDiagnostics и только с явным маркером.
 */
internal fun diagnosticsText(
    findings: List<Finding>?,
    budgetChars: Int = AssistantDiagnostics.ASK_BUDGET_CHARS,
    period: LogPeriod = LogPeriod.ALL,
    errorsOnly: Boolean = false,
): String {
    val log = runCatching { logTextFor(period, errorsOnly, LOG_DIAGNOSTICS_CHARS) }.getOrNull()
    val logText = when {
        log != null && log.isNotBlank() -> log
        errorsOnly && log != null -> "Ошибок в журнале за выбранный период не найдено."
        else -> ""
    }
    return AssistantDiagnostics.build(findings.orEmpty(), logText, budgetChars)
}

private fun truncate(text: String, limit: Int = SAMPLE_LIMIT): String {
    val oneLine = text.replace('\n', ' ').trim()
    return if (oneLine.length <= limit) oneLine else oneLine.take(limit - 1) + "…"
}

/** Строки журнала за период: без времени в строке — это продолжение (stacktrace) и остаётся. */
internal fun linesWithinPeriod(lines: List<LogLine>, cutoff: Long?): List<LogLine> =
    if (cutoff == null) lines else lines.filter { it.time == null || it.time >= cutoff }

/** Только строки уровня W/E и следующие за ними строки stacktrace. */
internal fun errorLines(lines: List<LogLine>): List<LogLine> {
    var inError = false
    return lines.filter { line ->
        if (line.time != null) inError = ERROR_LEVEL.containsMatchIn(line.text)
        inError
    }
}

/** Текст журнала за период (все строки или только ошибки), не длиннее maxChars с конца. */
internal fun logTextFor(
    period: LogPeriod,
    errorsOnly: Boolean,
    maxChars: Int = LOG_DIAGNOSTICS_CHARS,
): String {
    val lines = readLogTail(period.cutoff(System.currentTimeMillis()))
    val selected = if (errorsOnly) errorLines(lines) else lines
    return selected.joinToString("\n") { it.text }.takeLast(maxChars)
}

/** Читает последние ~200 КБ app.log; первая (обрезанная) строка отбрасывается. */
private fun readLogTail(cutoff: Long? = null): List<LogLine> {
    val file = AppLog.file().toFile()
    val length = if (file.isFile) file.length() else 0L
    if (length <= 0L) return emptyList()

    val start = (length - LOG_TAIL_BYTES).coerceAtLeast(0L)
    val bytes = try {
        val buffer = ByteArray((length - start).toInt())
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            raf.readFully(buffer)
        }
        buffer
    } catch (t: Throwable) {
        AppLog.w(TAG, "не удалось прочитать хвост лога: " + t.message)
        return emptyList()
    }

    var text = String(bytes, Charsets.UTF_8)
    if (start > 0L) text = text.substringAfter('\n', "")

    val lines = text.lineSequence()
        .filter { it.isNotBlank() }
        .map { line -> LogLine(parseTime(line), line) }
        .toList()
    return linesWithinPeriod(lines, cutoff)
}

private fun parseTime(line: String): Long? {
    if (line.length < 23) return null
    return runCatching {
        LocalDateTime.parse(line.substring(0, 23), LOG_TIME)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    }.getOrNull()
}

/** Вкладки каталога моделей: рекомендуемые, лёгкие, тяжёлые и реально скачанные. */
internal enum class ModelTab(val label: String) {
    RECOMMENDED("Рекомендуемые"),
    LIGHT("Лёгкие"),
    HEAVY("Тяжёлые"),
    DOWNLOADED("Скачанные");

    fun includes(model: AssistantModel.Model): Boolean = when (this) {
        RECOMMENDED -> model.recommended
        LIGHT -> model.tier == AssistantModel.Tier.LIGHT
        HEAVY -> model.tier == AssistantModel.Tier.HEAVY
        DOWNLOADED -> AssistantModel.isReady(model.id)
    }

    companion object {
        fun initial(model: AssistantModel.Model): ModelTab = when {
            model.recommended -> RECOMMENDED
            model.tier == AssistantModel.Tier.LIGHT -> LIGHT
            else -> HEAVY
        }
    }
}
