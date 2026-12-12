package xbar.desktop.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** T044/T047: возможности TUN и «прокси для приложений» — свойства платформы, а не проверки ОС в UI. */
class PlatformCapabilityTest {

    @Test
    fun windowsRestartsAppAndSupportsPerAppProxy() {
        val platform = FakePlatform(os = OsFamily.WINDOWS, osLabel = "Windows")
        assertEquals(TunElevationMode.RESTART_APP, platform.tunElevationMode)
        assertTrue(platform.perAppProxySupported)
    }

    @Test
    fun linuxGrantsCapabilitiesAndHidesPerAppProxy() {
        val platform = FakePlatform()
        assertEquals(OsFamily.LINUX, platform.os)
        assertEquals(TunElevationMode.GRANT_CAPABILITIES, platform.tunElevationMode)
        assertFalse(platform.perAppProxySupported)
    }
}
