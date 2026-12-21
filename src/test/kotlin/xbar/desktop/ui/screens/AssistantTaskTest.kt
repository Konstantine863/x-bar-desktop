package xbar.desktop.ui.screens

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A4: single-flight запросов помощника и состояние уровня приложения (ответ, находки, completedCount). */
class AssistantTaskTest {
    private val savedScope = AssistantTask.scope

    /** Детерминированный scope: запуски идут на потоке теста, исключения гасятся. */
    private fun useTestScope() {
        AssistantTask.scope = CoroutineScope(
            SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, _ -> },
        )
    }

    private fun restore() {
        AssistantTask.scope = savedScope
        AssistantTask.resetForTests()
    }

    private suspend fun waitUntilIdle() = withTimeout(10_000) {
        while (AssistantTask.busy) delay(5)
    }

    @Test
    fun secondRequestWhileBusyIsIgnored() = runBlocking {
        useTestScope()
        AssistantTask.resetForTests()
        try {
            val gate = CompletableDeferred<Unit>()
            var secondStarted = false
            AssistantTask.runCheck(LogPeriod.WEEK) { gate.await(); emptyList() }
            assertTrue(AssistantTask.busy)
            AssistantTask.runCheck(LogPeriod.DAY) { secondStarted = true; emptyList() }
            assertFalse(secondStarted)
            gate.complete(Unit)
            waitUntilIdle()
            assertFalse(AssistantTask.busy)
        } finally {
            restore()
        }
    }

    @Test
    fun busyClearedWhenCheckFails() = runBlocking {
        useTestScope()
        AssistantTask.resetForTests()
        try {
            AssistantTask.runCheck(LogPeriod.WEEK) { throw IllegalStateException("boom") }
            waitUntilIdle()
            assertFalse(AssistantTask.busy)
        } finally {
            restore()
        }
    }

    @Test
    fun answerKeptAfterCompletionAndCounted() = runBlocking {
        useTestScope()
        AssistantTask.resetForTests()
        try {
            // Нетехнический вопрос: детерминированный ответ по правилам, без чтения лога.
            AssistantTask.ask("какая погода", LogPeriod.WEEK)
            waitUntilIdle()
            assertFalse(AssistantTask.busy)
            assertEquals(NON_TECHNICAL_ANSWER, AssistantTask.answer)
            assertFalse(AssistantTask.modelAnswer)
            assertEquals(1, AssistantTask.completedCount)
            // Пустой вопрос игнорируется: ответ и счётчик не меняются.
            AssistantTask.ask("   ", LogPeriod.WEEK)
            waitUntilIdle()
            assertEquals(1, AssistantTask.completedCount)
        } finally {
            restore()
        }
    }

    @Test
    fun completedCountOnlyForFinishedAnswers() = runBlocking {
        useTestScope()
        AssistantTask.resetForTests()
        try {
            AssistantTask.runCheck(LogPeriod.WEEK) { emptyList() }
            waitUntilIdle()
            assertEquals(0, AssistantTask.completedCount)
            AssistantTask.ask("кто ты", LogPeriod.WEEK)
            assertEquals(1, AssistantTask.completedCount)
        } finally {
            restore()
        }
    }
}
