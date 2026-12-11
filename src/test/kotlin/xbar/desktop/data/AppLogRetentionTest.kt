package xbar.desktop.data

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class AppLogRetentionTest {

    private val cutoff = LocalDateTime.of(2026, 12, 10, 12, 0, 0)

    @Test
    fun dropsOldLinesAndTheirStackTraces() {
        val text = """
            2026-12-09 10:00:00.000 E/Core: старая ошибка
                at old.Call(Call.kt:1)
            2026-12-10 13:00:00.000 I/App: новая запись
                at new.Call(Call.kt:2)
        """.trimIndent() + "\n"
        val kept = AppLog.filterByRetention(text, cutoff)
        assertEquals(
            "2026-12-10 13:00:00.000 I/App: новая запись\n    at new.Call(Call.kt:2)\n",
            kept
        )
    }

    @Test
    fun keepsEverythingWhenCutoffIsPast() {
        val text = "2026-12-11 09:00:00.000 I/App: строка\n"
        assertEquals(text, AppLog.filterByRetention(text, cutoff))
    }
}
