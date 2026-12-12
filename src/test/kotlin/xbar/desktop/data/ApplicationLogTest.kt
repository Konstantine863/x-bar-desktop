package xbar.desktop.data

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/** T013: строка окружения при старте и маскирование секретов в журнале. */
class ApplicationLogTest {

    @Test
    fun writesPlatformLineAndMasksSecrets() {
        val fake = FakePlatform()
        Platforms.overrideForTests(fake)
        try {
            AppLog.logPlatformInfo(fake)
            AppLog.i("Test", "token=SECRET123&x=1")

            val text = Files.readString(Paths.appLog)
            assertTrue(text.contains("platform=Linux"), text)
            assertTrue(text.contains("install=PORTABLE"), text)
            assertTrue(text.contains("core="), text)
            assertFalse(text.contains("SECRET123"), "секрет не должен попасть в журнал: " + text)
        } finally {
            Platforms.resetForTests()
        }
    }
}
