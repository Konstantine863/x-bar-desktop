package xbar.desktop.ui.screens

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A1: бюджеты контекста — без молчаливого усечения, явный маркер, самый свежий хвост лога. */
class AssistantDiagnosticsTest {

    private fun finding(title: String, detail: String = "узел не отвечает", hint: String = "переподключитесь") =
        Finding(Severity.ERROR, title, detail, hint)

    @Test
    fun budgetsAreDefined() {
        assertEquals(1200, AssistantDiagnostics.ASK_BUDGET_CHARS)
        assertEquals(6000, AssistantDiagnostics.ANALYSIS_BUDGET_CHARS)
    }

    @Test
    fun shortContextFitsWithoutMarker() {
        val findings = listOf(finding("Проверка выполнена"))
        val log = "2026-12-21 00:00:00.000 I/App: старт"
        val result = AssistantDiagnostics.build(findings, log, AssistantDiagnostics.ANALYSIS_BUDGET_CHARS)
        assertTrue(result.contains("[Ошибка] Проверка выполнена: узел не отвечает. переподключитесь"), result)
        assertTrue(result.contains(log), result)
        assertFalse(result.contains(AssistantDiagnostics.TRUNCATION_MARKER), result)
    }

    @Test
    fun longLogKeepsFindingsAndFreshTail() {
        val findings = listOf(finding("Ошибка соединения"))
        val log = (1..2000).joinToString("\n") { "строка $it: " + "x".repeat(30) }
        val result = AssistantDiagnostics.build(findings, log, AssistantDiagnostics.ANALYSIS_BUDGET_CHARS)
        assertTrue(result.length <= AssistantDiagnostics.ANALYSIS_BUDGET_CHARS, "len=" + result.length)
        assertTrue(result.contains("[Ошибка] Ошибка соединения"), result)
        assertTrue(result.contains(AssistantDiagnostics.TRUNCATION_MARKER), result)
        assertTrue(result.contains("строка 2000:"), result)
        assertFalse(result.contains("строка 1:"), result)
        assertTrue(result.endsWith("x".repeat(30)), result)
    }

    @Test
    fun oversizedFindingsBlockIsMarkedAndStartsWithFindings() {
        val findings = (1..10).map { finding("Находка $it", "d".repeat(200)) }
        val result = AssistantDiagnostics.build(findings, "лог", AssistantDiagnostics.ASK_BUDGET_CHARS)
        assertTrue(result.length <= AssistantDiagnostics.ASK_BUDGET_CHARS, "len=" + result.length)
        assertTrue(result.contains(AssistantDiagnostics.TRUNCATION_MARKER), result)
        assertTrue(result.startsWith("[Ошибка] Находка 1:"), result)
    }

    @Test
    fun emptyLogProducesNoArtifacts() {
        val f = finding("Проверка выполнена")
        val result = AssistantDiagnostics.build(listOf(f), "", AssistantDiagnostics.ASK_BUDGET_CHARS)
        assertEquals(
            "[" + severityLabel(f.severity) + "] " + f.title + ": " + f.detail + ". " + f.hint,
            result,
        )
        assertFalse(result.contains("Лог:"), result)
        assertFalse(result.contains(AssistantDiagnostics.TRUNCATION_MARKER), result)
        assertEquals("", AssistantDiagnostics.build(emptyList(), "", AssistantDiagnostics.ASK_BUDGET_CHARS))
    }
}
