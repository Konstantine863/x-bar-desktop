package xbar.desktop.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xbar.desktop.core.AssistantModel

/**
 * Состояние запросов помощника на уровне приложения (A4): single-flight — пока busy, повторный
 * запуск любого запроса игнорируется. Ответы и находки живут здесь, поэтому уход с экрана
 * «Помощник» и скрытие окна не отменяют запрос и не теряют ответ. Экран передаёт замыкания,
 * захватывающие AppModel (check); выполнение запросов происходит в этом scope.
 */
internal object AssistantTask {
    /** App-scope: запросы переживают экран. Тесты могут подменить на детерминированный. */
    internal var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** True, пока идёт любой запрос/анализ: кнопки запуска disabled, повторные запуски игнорируются. */
    var busy by mutableStateOf(false)
        private set

    var answer by mutableStateOf<String?>(null)
        private set

    /** True, если ответ пришёл от локальной модели; false — собран по правилам/диагностике. */
    var modelAnswer by mutableStateOf(false)
        private set

    var findings by mutableStateOf<List<Finding>?>(null)
        private set

    /** Число готовых ответов: растёт на каждый завершённый ответ — основа уведомления из трея. */
    var completedCount by mutableStateOf(0)
        private set

    /** Умная проверка: находки за период. При busy — игнорируется. */
    fun runCheck(period: LogPeriod, check: suspend (LogPeriod) -> List<Finding>) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                findings = check(period)
            } finally {
                busy = false
            }
        }
    }

    /** Вопрос помощнику: локальная модель, если запущена, иначе правила/диагностика. */
    fun ask(question: String, period: LogPeriod) {
        val q = question.trim()
        if (q.isEmpty() || busy) return
        if (IDENTITY_QUESTION.containsMatchIn(q)) {
            answer = IDENTITY_ANSWER
            modelAnswer = false
            completedCount++
            return
        }
        val snapshot = findings
        busy = true
        scope.launch {
            try {
                val context = withContext(Dispatchers.IO) {
                    diagnosticsText(snapshot, period = period)
                }
                val llm = if (AssistantModel.running) {
                    withContext(Dispatchers.IO) { AssistantModel.chat(q, context) }
                } else {
                    null
                }
                if (llm != null) {
                    answer = llm
                    modelAnswer = true
                } else {
                    modelAnswer = false
                    answer = if (TECHNICAL_QUESTION.containsMatchIn(q)) {
                        diagnosticsText(snapshot, period = period)
                    } else {
                        NON_TECHNICAL_ANSWER
                    }
                }
                completedCount++
            } finally {
                busy = false
            }
        }
    }

    /** Разбор последней ошибки из лога. */
    fun explainLastError(period: LogPeriod, check: suspend (LogPeriod) -> List<Finding>) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val snapshot = check(period)
                findings = snapshot
                val context = withContext(Dispatchers.IO) {
                    diagnosticsText(
                        findings = snapshot,
                        budgetChars = AssistantDiagnostics.ANALYSIS_BUDGET_CHARS,
                        period = period,
                    )
                }
                val llm = if (AssistantModel.running) {
                    withContext(Dispatchers.IO) { AssistantModel.chat(EXPLAIN_QUESTION, context, maxTokens = 768) }
                } else {
                    null
                }
                answer = llm ?: context
                modelAnswer = llm != null
                completedCount++
            } finally {
                busy = false
            }
        }
    }

    /** Отправка всех ошибок или всего лога за выбранный период. */
    fun askAboutAll(errorsOnly: Boolean, period: LogPeriod, check: suspend (LogPeriod) -> List<Finding>) {
        if (busy) return
        busy = true
        val prompt = if (errorsOnly) ALL_ERRORS_QUESTION else ALL_LOG_QUESTION
        scope.launch {
            try {
                val snapshot = check(period)
                findings = snapshot
                val context = withContext(Dispatchers.IO) {
                    diagnosticsText(
                        findings = snapshot,
                        budgetChars = AssistantDiagnostics.ANALYSIS_BUDGET_CHARS,
                        period = period,
                        errorsOnly = errorsOnly,
                    )
                }
                val llm = if (AssistantModel.running) {
                    withContext(Dispatchers.IO) { AssistantModel.chat(prompt, context, maxTokens = 768) }
                } else {
                    null
                }
                answer = llm ?: context
                modelAnswer = llm != null
                completedCount++
            } finally {
                busy = false
            }
        }
    }

    /** Изоляция тестов: сброс состояния. Вызывать в finally. */
    internal fun resetForTests() {
        busy = false
        answer = null
        modelAnswer = false
        findings = null
        completedCount = 0
    }
}
