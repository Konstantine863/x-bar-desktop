package xbar.desktop.ui.screens

/**
 * Бюджеты контекста помощника (задача A1): молчаливое усечение заменено явным маркером.
 * Находки в приоритете; лог отдаёт начало и держит самый свежий хвост.
 */
object AssistantDiagnostics {
    /** Бюджет контекста для обычного вопроса. */
    const val ASK_BUDGET_CHARS = 1200

    /** Бюджет контекста для разбора последней ошибки и всего лога. */
    const val ANALYSIS_BUDGET_CHARS = 6000

    /** Явный маркер: контекст обрезан, показан только самый свежий фрагмент. */
    const val TRUNCATION_MARKER = "[контекст усечён: показан только самый свежий фрагмент]"

    private const val LOG_HEADER = "Лог:\n"

    /**
     * Собирает контекст: находки + лог. Всё помещается в budgetChars — возвращается
     * без изменений и без маркера. Иначе находки сохраняются целиком (если помещаются),
     * лог отдаёт начало и держит хвост, усечение помечено явно. Если не помещается сам
     * блок находок — сохраняется сколько помещается, с той же явной пометкой.
     */
    internal fun build(findings: List<Finding>, log: String, budgetChars: Int): String {
        val findingsText = findings.joinToString("\n") { finding ->
            "[" + severityLabel(finding.severity) + "] " + finding.title + ": " +
                finding.detail + ". " + finding.hint
        }
        val full = buildString {
            if (findingsText.isNotEmpty()) append(findingsText)
            if (log.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(LOG_HEADER).append(log)
            }
        }
        if (full.length <= budgetChars) return full

        val marker = TRUNCATION_MARKER
        if (findingsText.length <= budgetChars - marker.length - 1) {
            // Находки целы: лог отдаёт начало и держит самый свежий хвост.
            val tailRoom = budgetChars - findingsText.length - marker.length - 2 - LOG_HEADER.length
            val tail = if (tailRoom > 0) log.takeLast(tailRoom) else ""
            return buildString {
                if (findingsText.isNotEmpty()) append(findingsText).append("\n")
                append(marker)
                if (tail.isNotEmpty()) append("\n").append(LOG_HEADER).append(tail)
            }
        }
        // Сам блок находок не помещается: сохраняем сколько входит, усечение явно.
        val kept = (budgetChars - marker.length - 1).coerceAtLeast(0)
        return findingsText.take(kept) + "\n" + marker
    }
}
