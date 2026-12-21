package xbar.desktop.ui.screens

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Ресурс /THIRD_PARTY_NOTICES.txt есть в сборке и содержит ключевые компоненты; при отсутствии — fallback. */
class ThirdPartyNoticesTest {

    @Test
    fun resourceContainsKeyComponents() {
        val stream = ThirdPartyNoticesTest::class.java.getResourceAsStream("/THIRD_PARTY_NOTICES.txt")
        assertTrue(stream != null, "ресурс /THIRD_PARTY_NOTICES.txt не найден в classpath")
        val text = thirdPartyNoticesText(stream)
        assertTrue(text.isNotBlank())
        assertTrue(text.contains("Xray-core"), "в уведомлениях нет Xray-core")
        assertTrue(text.contains("Wintun"), "в уведомлениях нет Wintun")
        assertTrue(text.contains("Kotlin"), "в уведомлениях нет Kotlin")
        assertTrue(text.contains("Compose"), "в уведомлениях нет Compose")
        assertTrue(text.contains("Apache License 2.0"), "в уведомлениях нет Apache License 2.0")
    }

    @Test
    fun missingResourceFallsBack() {
        assertEquals(THIRD_PARTY_NOTICES_FALLBACK, thirdPartyNoticesText(null))
        assertEquals(THIRD_PARTY_NOTICES_FALLBACK, thirdPartyNoticesText(ByteArrayInputStream("   ".toByteArray())))
    }
}
