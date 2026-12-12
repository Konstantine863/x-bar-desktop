package xbar.desktop.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import xbar.desktop.platform.InstallKind
import xbar.desktop.platform.windows.WindowsPlatform

class UpdateServiceTest {

    private val release = """
        {
          "tag_name": "v1.1.0",
          "html_url": "https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.1.0",
          "assets": [
            {"name": "X-BAR-1.1.0.msi", "browser_download_url": "https://example.test/X-BAR-1.1.0.msi", "size": 125000000,
             "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"},
            {"name": "X-BAR-1.1.0-portable.zip", "browser_download_url": "https://example.test/portable.zip", "size": 1}
          ]
        }
    """.trimIndent()

    @Test
    fun newerReleasePicksMsiAndDigest() {
        val result = UpdateService.parseRelease(release, "1.0.0", WindowsPlatform(InstallKind.WINDOWS_MSI))
        val available = assertIs<UpdateService.CheckResult.Available>(result)
        assertEquals("1.1.0", available.latest)
        assertEquals("https://github.com/Konstantine863/x-bar-desktop/releases/tag/v1.1.0", available.releaseUrl)
        val asset = available.asset
        assertEquals("X-BAR-1.1.0.msi", asset?.name)
        assertEquals(125000000L, asset?.size)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", asset?.sha256)
    }

    @Test
    fun sameVersionIsUpToDate() {
        val result = UpdateService.parseRelease(release, "1.1.0", WindowsPlatform(InstallKind.WINDOWS_MSI))
        val upToDate = assertIs<UpdateService.CheckResult.UpToDate>(result)
        assertEquals("1.1.0", upToDate.current)
    }

    @Test
    fun portableInstallFallsBackToZipWhenNoMsi() {
        val body = """{"tag_name":"1.2.0","assets":[{"name":"X-BAR-1.2.0-win-x64-portable.zip","browser_download_url":"https://example.test/p.zip","size":1024}]}"""
        val available = assertIs<UpdateService.CheckResult.Available>(
            UpdateService.parseRelease(body, "1.0.0", WindowsPlatform(InstallKind.PORTABLE))
        )
        assertEquals("https://github.com/Konstantine863/x-bar-desktop/releases/latest", available.releaseUrl)
        assertEquals("X-BAR-1.2.0-win-x64-portable.zip", available.asset?.name)
    }

    @Test
    fun releaseWithoutPackageFails() {
        val body = """{"tag_name":"1.2.0","assets":[]}"""
        val failed = assertIs<UpdateService.CheckResult.Failed>(
            UpdateService.parseRelease(body, "1.0.0", WindowsPlatform(InstallKind.WINDOWS_MSI))
        )
        assertTrue(failed.message.contains("Windows"))
    }

    @Test
    fun downloadChecksDigestAndRemovesBrokenPart() = runBlocking {
        val payload = "X-BAR update payload".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(payload)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/installer.msi") { exchange ->
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val dir = Files.createTempDirectory("xbar-update-test")
            val target = dir.resolve("installer.msi")
            val good = UpdateService.Asset(
                "installer.msi",
                "http://127.0.0.1:" + server.address.port + "/installer.msi",
                payload.size.toLong(),
                digest,
            )
            UpdateService.download(good, target) { _, _ -> }
            assertEquals("X-BAR update payload", Files.readString(target))

            val rejected = dir.resolve("rejected.msi")
            val bad = good.copy(sha256 = "0".repeat(64))
            runCatching { UpdateService.download(bad, rejected) { _, _ -> } }
            assertFalse(Files.exists(rejected))
            assertFalse(Files.exists(dir.resolve("rejected.msi.part")))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun brokenJsonFails() {
        val failed = assertIs<UpdateService.CheckResult.Failed>(UpdateService.parseRelease("<html>", "1.0.0"))
        assertTrue(failed.message.isNotBlank())
    }
}
