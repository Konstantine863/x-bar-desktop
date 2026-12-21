package xbar.desktop.ui.screens

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

class AnnouncementDecodeTest {
    @Test
    fun announcementKeepsLinesAndDropsIndent() {
        val announce = "📌 Если не работает:\n   1. Нажмите 3 точки в правом верхнем углу\n" +
            "   2. Выберите «Обновить»\n   3. Используйте INCY\n💎 Статус подписки: ✅ Активна\n"
        val raw = "base64:" + Base64.getEncoder().encodeToString(announce.toByteArray(Charsets.UTF_8))
        val expected = "📌 Если не работает:\n1. Нажмите 3 точки в правом верхнем углу\n" +
            "2. Выберите «Обновить»\n3. Используйте INCY\n💎 Статус подписки: ✅ Активна"
        assertEquals(expected, decodeBase64Value(raw))
    }
}
