package xbar.desktop.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeepLinkTest {

    @Test
    fun parsesSubscriptionUrlAndKeepsPlusInBase64() {
        val parsed = DeepLink.parse("xbar://import?url=https%3A%2F%2Fexample.com%2Fsub%3Ftoken%3Dabc%2Bdef")
        assertEquals("https://example.com/sub?token=abc+def", parsed?.subscriptionUrl)
    }

    @Test
    fun rejectsNonHttpSubscriptionAndUnknownLinkStillOpensApp() {
        assertNull(DeepLink.parse("xbar://import?url=ftp%3A%2F%2Fexample.com%2Fsub")?.subscriptionUrl)
        val open = DeepLink.parse("xbar://open")
        assertEquals("xbar://open", open?.raw)
        assertNull(open?.subscriptionUrl)
        assertNull(DeepLink.parse("https://example.com"))
    }

    @Test
    fun parsesSubscriptionFromImportPathAsIsOrPercentEncoded() {
        assertEquals(
            "https://example.com/sub?token=abc+def&x=1",
            DeepLink.parse("xbar://import/https://example.com/sub?token=abc+def&x=1")?.subscriptionUrl,
        )
        assertEquals(
            "https://example.com/sub?token=abc+def",
            DeepLink.parse("XBAR://import/https%3A%2F%2Fexample.com%2Fsub%3Ftoken%3Dabc%2Bdef")?.subscriptionUrl,
        )
        assertNull(DeepLink.parse("xbar://import/ftp%3A%2F%2Fexample.com")?.subscriptionUrl)
        assertNull(DeepLink.parse("xbar://import/")?.subscriptionUrl)
    }

    @Test
    fun findsDeepLinkAmongStartupArguments() {
        assertEquals(
            "XBAR://import?url=https%3A%2F%2Fexample.com",
            DeepLink.find(listOf("--tray", "XBAR://import?url=https%3A%2F%2Fexample.com", "--settings")),
        )
        assertNull(DeepLink.find(listOf("--tray", "--settings")))
    }

    @Test
    fun pendingLinkIsWrittenConsumedAndDeleted() {
        val dir = Files.createTempDirectory("xbar-deeplink")
        DeepLink.sendToRunningInstance(dir, "xbar://import?url=https%3A%2F%2Fexample.com%2Fsub")
        assertEquals("xbar://import?url=https%3A%2F%2Fexample.com%2Fsub", DeepLink.consumePending(dir))
        assertNull(DeepLink.consumePending(dir))
        assertNull(DeepLink.consumePending(dir.resolve("missing")))
    }
}
