package xbar.desktop.core

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import xbar.desktop.data.Settings

class LocalPortsTest {

    private fun Settings.ensure(needHttp: Boolean, free: (Int) -> Boolean) =
        LocalPorts.select(this, needHttp, preferredApi = 10085, isFree = free)

    @Test
    fun freePortsKeepSettingsAndDefaultApi() {
        val settings = Settings(socksPort = 10808, httpPort = 10809)
        val selected = settings.ensure(needHttp = true) { true }

        assertEquals(settings, selected.settings)
        assertEquals(10085, selected.apiPort)
        assertFalse(selected.changed)
    }

    @Test
    fun busySocksMovesAndKeepsFreeHttp() {
        val settings = Settings(socksPort = 10808, httpPort = 10809)
        val selected = settings.ensure(needHttp = true) { it != 10808 }

        assertNotEquals(10808, selected.settings.socksPort)
        assertEquals(10809, selected.settings.httpPort,"свободный HTTP-порт нужно сохранить")
        assertNotEquals(selected.settings.socksPort, selected.settings.httpPort)
        assertTrue(selected.changed)
    }

    @Test
    fun busyHttpMovesHttpPort() {
        val settings = Settings(socksPort = 10808, httpPort = 10809)
        val selected = settings.ensure(needHttp = true) { it != 10809 }

        assertEquals(10808, selected.settings.socksPort)
        assertNotEquals(10809, selected.settings.httpPort)
        assertTrue(selected.changed)
    }

    @Test
    fun unusedHttpPortIsNotProbedOrChanged() {
        val settings = Settings(socksPort = 10808, httpPort = 10809, httpInbound = false)
        val selected = settings.ensure(needHttp = false) { it != 10809 }

        assertEquals(settings, selected.settings)
        assertFalse(selected.changed)
    }

    @Test
    fun explicitHttpInboundIsCheckedWithoutSystemProxy() {
        val settings = Settings(socksPort = 10808, httpPort = 10809, httpInbound = true)
        val selected = settings.ensure(needHttp = false) { it != 10809 }

        assertNotEquals(10809, selected.settings.httpPort)
        assertTrue(selected.changed)
    }

    @Test
    fun busyApiPortPicksAnotherWithoutChangingSettings() {
        val settings = Settings(socksPort = 10808, httpPort = 10809)
        val selected = settings.ensure(needHttp = true) { it != 10085 }

        assertNotEquals(10085, selected.apiPort)
        assertEquals(settings, selected.settings)
        assertFalse(selected.changed)
    }

    @Test
    fun occupiedSocketIsDetectedAndReplaced() {
        ServerSocket().use { busy ->
            busy.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
            val port = busy.localPort
            assertFalse(LocalPorts.canBind(port), "занятый порт должен определяться")

            val selected = Settings(socksPort = port, httpPort = 10809).ensure(needHttp = true) { LocalPorts.canBind(it) }
            assertNotEquals(port, selected.settings.socksPort)
            assertTrue(LocalPorts.canBind(selected.settings.socksPort), "выбранный порт должен быть свободен")
        }
    }

    @Test
    fun noFreePortFailsExplicitly() {
        assertFailsWith<IllegalStateException> {
            Settings().ensure(needHttp = true) { false }
        }
    }
}
