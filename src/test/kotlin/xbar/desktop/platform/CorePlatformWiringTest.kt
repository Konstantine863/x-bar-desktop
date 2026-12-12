package xbar.desktop.platform

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.core.XrayConfig
import xbar.desktop.core.XrayRunner
import xbar.desktop.data.Settings
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

/** T014/T015: команда запуска ядра — списком, а системный прокси включает http-inbound. */
class CorePlatformWiringTest {

    private val server = Server(
        name = "n",
        address = "example.com",
        port = 443,
        uuid = "11111111-2222-3333-4444-555555555555",
        protocol = Protocol.VLESS,
    )

    @Test
    fun systemProxyAddsHttpInbound() {
        val json = XrayConfig.buildConfig(
            listOf(server),
            Settings(systemProxy = true, httpInbound = false, socksPort = 10808, httpPort = 10809),
            useTun = false,
        )
        assertTrue(json.contains("http-in"), "системному прокси нужен http-inbound")
        assertTrue(json.contains("10809"), "нет порта http-inbound")
        assertTrue(json.contains("10808"), "нет socks-inbound")
    }

    @Test
    fun tunDoesNotAddHttpInbound() {
        val json = XrayConfig.buildConfig(
            listOf(server),
            Settings(systemProxy = true, httpInbound = false, socksPort = 10808, httpPort = 10809),
            useTun = true,
        )
        assertFalse(json.contains("\"http-in\""), "в TUN-режиме http-inbound не нужен")
    }

    @Test
    fun runnerCommandUsesBareExecutableAndAbsoluteConfig() {
        val exe = Path.of("/x/xray")
        val config = Path.of("/home/u/.config/X-BAR/run.json")
        assertEquals(
            listOf(exe.toString(), "run", "-c", config.toAbsolutePath().toString()),
            XrayRunner.command(exe, config),
        )
    }
}
