package xbar.desktop.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import xbar.desktop.platform.Arch
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform

/** T061: неудачная проверка/скачивание/установка оставляют старую версию работать. */
class UpdateFlowTest {

    private fun linuxPortable(): LinuxPlatform {
        val tmp = Files.createTempDirectory("xbar-flow-linux")
        return LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp),
            FakeCommandRunner { CommandResult(1, "", "") },
            Arch.X64,
        )
    }

    @Test
    fun shaMismatchDeletesPackageAndKeepsOldVersion() = runBlocking {
        val payload = "new build payload".toByteArray()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/update.tar.gz") { exchange ->
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val dir = Files.createTempDirectory("xbar-flow-download")
            val target = dir.resolve("update.tar.gz")
            val asset = UpdateService.Asset(
                "update.tar.gz",
                "http://127.0.0.1:" + server.address.port + "/update.tar.gz",
                payload.size.toLong(),
                "0".repeat(64),
            )
            assertFailsWith<IllegalStateException> {
                UpdateService.download(asset, target) { _, _ -> }
            }
            assertFalse(Files.exists(target), "битый пакет не должен заменить старый")
            assertFalse(Files.exists(dir.resolve("update.tar.gz.part")))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun noLinuxAssetMeansNoUpdate() {
        val body = """{"tag_name":"v1.2.0","assets":[{"name":"X-BAR-1.2.0.msi","browser_download_url":"https://example.test/x.msi","size":10}]}"""
        val failed = assertIs<UpdateService.CheckResult.Failed>(
            UpdateService.parseRelease(body, "1.0.0", linuxPortable())
        )
        assertTrue(failed.message.contains("Linux"))
    }

    @Test
    fun stalePackageIsRejected() {
        assertTrue(isStaleInstaller("1.1.0", "1.1.0"))
        assertTrue(isStaleInstaller("1.0.9", "1.1.0"))
        assertFalse(isStaleInstaller("1.2.0", "1.1.0"))
        assertFalse(isStaleInstaller(null, "1.1.0"))

        val upToDate = assertIs<UpdateService.CheckResult.UpToDate>(
            UpdateService.parseRelease("""{"tag_name":"v1.0.9","assets":[]}""", "1.1.0", linuxPortable())
        )
        assertEquals("1.1.0", upToDate.current)
    }

    @Test
    fun helperCodes126And127KeepOldVersion() {
        for (code in listOf(126, 127)) {
            val result = parseInstallResult("code=$code\nok=true\nversion=1.2.0")
            assertEquals(false, result?.ok, "код " + code + " не должен считаться успехом")
            assertEquals(code, result?.code)
            assertEquals("1.2.0", result?.version)
        }
        assertEquals(true, parseInstallResult("code=0\nok=true\nversion=1.2.0")?.ok)
        assertEquals(true, parseInstallResult("code=3010\nok=true\nversion=1.2.0")?.ok)
        assertEquals(false, parseInstallResult("code=0\nok=false\nversion=1.2.0")?.ok)
        assertEquals(false, parseInstallResult("code=1\nok=true\nversion=1.2.0")?.ok)
    }
}
