package xbar.desktop.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Порт Android 1.0.19: валидация ссылки из буфера обмена для кнопки «Вставить» в диалоге ссылки провайдера. */
class SubscriptionPasteTest {

    @Test
    fun validHttpAndHttpsLinksAreTrimmedAndAccepted() {
        assertEquals("https://example.com/sub", clipboardLinkOrNull("https://example.com/sub"))
        assertEquals("http://example.com/sub", clipboardLinkOrNull("  http://example.com/sub\n"))
    }

    @Test
    fun emptyClipboardYieldsNull() {
        assertNull(clipboardLinkOrNull(null))
        assertNull(clipboardLinkOrNull(""))
        assertNull(clipboardLinkOrNull("   "))
    }

    @Test
    fun nonLinkTextYieldsNull() {
        assertNull(clipboardLinkOrNull("привет"))
        assertNull(clipboardLinkOrNull("ftp://example.com/sub"))
        assertNull(clipboardLinkOrNull("https://"))
    }
}
