package xbar.desktop.platform.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** T024: прокси включается после старта ядра, поэтому порт ждём, а не проверяем один раз. */
class LinuxProxyPortWaitTest {

    @Test
    fun retriesUntilPortListens() {
        var calls = 0
        val ok = waitUntilListening("127.0.0.1", 10809, attempts = 5, delayMs = 0, probe = { _, _ ->
            calls++
            calls == 3
        }, sleep = {})

        assertTrue(ok)
        assertEquals(3, calls)
    }

    @Test
    fun givesUpAfterAttempts() {
        var calls = 0
        val ok = waitUntilListening("127.0.0.1", 10809, attempts = 4, delayMs = 0, probe = { _, _ ->
            calls++
            false
        }, sleep = {})

        assertFalse(ok)
        assertEquals(4, calls)
    }
}
