package xbar.desktop.ui.screens

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import xbar.desktop.model.Managed
import xbar.desktop.model.Provider
import xbar.desktop.model.SessionState

/**
 * Правила помощника: разбор хвоста журнала и состояния туннеля без сети и файлов.
 * Те же находки, что в Android RulesAssistant.analyze.
 */
class RulesAssistantTest {

    private fun line(text: String, time: Long? = null) = LogLine(time, text)

    private fun run(
        lines: List<String>,
        state: SessionState = SessionState.Disconnected,
        error: String? = null,
        providers: List<Provider> = emptyList(),
        now: Long = 1_000_000L,
    ) = analyzeFindings(
        providers = providers,
        servers = 2,
        socksPort = 10808,
        state = state,
        error = error,
        allLines = lines.map { line(it) },
        now = now,
    )

    @Test
    fun tlsFailureBecomesErrorFinding() {
        val findings = run(listOf("2026-12-10 10:00:00.000 E/Xray: TLS handshake timeout"))
        val tls = findings.firstOrNull { it.title == "Сеть или узел блокируют TLS" }
        assertTrue(tls != null, "правило TLS должно сработать, получено: " + findings.map { it.title })
        assertEquals(Severity.ERROR, tls!!.severity)
        assertTrue(tls.detail.contains("TLS handshake timeout"))
    }

    @Test
    fun cleanLogOnDisconnectedGivesOkSummary() {
        val findings = run(listOf("2026-12-10 10:00:00.000 I/App: Запуск X-BAR"))
        assertEquals(1, findings.size)
        assertEquals(Severity.OK, findings[0].severity)
        assertEquals("Проблем не найдено", findings[0].title)
        assertTrue(findings[0].detail.contains("Узлов: 2"), findings[0].detail)
    }

    @Test
    fun errorStateIsReportedWithItsText() {
        val findings = run(emptyList(), state = SessionState.Error, error = "xray упал")
        val problem = findings.firstOrNull { it.title == "Ошибка подключения" }
        assertTrue(problem != null, findings.map { it.title }.toString())
        assertTrue(problem!!.detail.contains("xray упал"))
    }

    @Test
    fun hwidLimitIsReportedEvenWithoutLogLines() {
        val provider = Provider(title = "Bar-Com", params = mapOf(Managed.X_HWID_LIMIT to "true"))
        val findings = run(emptyList(), providers = listOf(provider))
        val limit = findings.firstOrNull { it.title == "Лимит устройств у провайдера" }
        assertTrue(limit != null, findings.map { it.title }.toString())
        assertTrue(limit!!.detail.contains("Bar-Com"))
    }

    @Test
    fun repeatedTapNoiseIsIgnored() {
        val findings = run(listOf("2026-12-10 10:00:00.000 I/Ui: Повторное нажатие — ждём"))
        assertEquals(listOf("Проблем не найдено"), findings.map { it.title })
    }

    @Test
    fun findingsAreLimitedAndOrderedBySeverity() {
        val lines = listOf(
            "TLS handshake timeout",
            "config error",
            "[WATCHDOG] трафика нет",
        )
        val findings = run(lines)
        assertEquals(Severity.ERROR, findings.first().severity)
        assertTrue(findings.size <= 8)
    }
}
