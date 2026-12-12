package xbar.desktop.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import xbar.desktop.platform.Arch
import xbar.desktop.platform.CommandResult
import xbar.desktop.platform.FakeCommandRunner
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform

/**
 * T053: ответ GitHub разбирается в пакет под Linux — deb для deb-установки,
 * tar.gz для portable; MSI/zip на Linux не подставляются.
 */
class UpdateServiceLinuxTest {

    private val sha = "a".repeat(64)

    private fun asset(
        name: String,
        size: Long = 1024,
        url: String = "https://example.test/" + name,
        digest: String? = "a".repeat(64),
    ): String = if (digest == null) {
        """{"name":"$name","browser_download_url":"$url","size":$size}"""
    } else {
        """{"name":"$name","browser_download_url":"$url","size":$size,"digest":"sha256:$digest"}"""
    }

    private fun release(assets: String, tag: String = "v1.1.0"): String = """
        {
          "tag_name": "$tag",
          "html_url": "https://github.com/Konstantine863/x-bar-desktop/releases/tag/$tag",
          "assets": [$assets]
        }
    """.trimIndent()

    private fun portable(): LinuxPlatform {
        val tmp = Files.createTempDirectory("xbar-update-linux")
        return LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp),
            FakeCommandRunner { CommandResult(1, "", "") },
            Arch.X64,
        )
    }

    private fun debInstall(): LinuxPlatform {
        val tmp = Files.createTempDirectory("xbar-update-linux-deb")
        return LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), appPath = "/opt/x-bar/bin/x-bar", cwd = tmp),
            FakeCommandRunner { CommandResult(0, "", "") },
            Arch.X64,
        )
    }

    @Test
    fun debInstallPicksDebWithSizeAndDigest() {
        val assets = listOf(
            asset("X-BAR-1.1.0.msi"),
            asset("X-BAR-1.1.0-linux-x64-portable.tar.gz", size = 4096),
            asset("x-bar_1.1.0_amd64.deb", size = 2048),
        ).joinToString(",")
        val available = assertIs<UpdateService.CheckResult.Available>(
            UpdateService.parseRelease(release(assets), "1.0.0", debInstall())
        )
        assertEquals("1.1.0", available.latest)
        assertEquals("x-bar_1.1.0_amd64.deb", available.asset?.name)
        assertEquals(2048L, available.asset?.size)
        assertEquals(sha, available.asset?.sha256)
    }

    @Test
    fun portableInstallPicksTarGzAndIgnoresMsi() {
        val assets = listOf(
            asset("X-BAR-1.1.0.msi"),
            asset("x-bar_1.1.0_amd64.deb"),
            asset("X-BAR-1.1.0-linux-x64-portable.tar.gz", size = 4096, digest = null),
        ).joinToString(",")
        val available = assertIs<UpdateService.CheckResult.Available>(
            UpdateService.parseRelease(release(assets), "1.0.0", portable())
        )
        assertEquals("X-BAR-1.1.0-linux-x64-portable.tar.gz", available.asset?.name)
        assertEquals(4096L, available.asset?.size)
        assertNull(available.asset?.sha256)
    }

    @Test
    fun releaseWithoutLinuxPackageFails() {
        val assets = listOf(asset("X-BAR-1.1.0.msi"), asset("X-BAR-1.1.0-win-x64-portable.zip"))
            .joinToString(",")
        val failed = assertIs<UpdateService.CheckResult.Failed>(
            UpdateService.parseRelease(release(assets), "1.0.0", portable())
        )
        assertTrue(failed.message.contains("Linux"))
        assertTrue(failed.message.contains(".deb"))
        assertTrue(failed.message.contains(".tar.gz"))
    }

    @Test
    fun checksumsZeroSizeAndInsecureUrlAreIgnored() {
        val assets = listOf(
            asset("SHA256SUMS.txt"),
            asset("x-bar_1.1.0_amd64.deb", size = 0),
            asset("x-bar_1.1.0_amd64.deb", url = "http://example.test/x-bar.deb"),
        ).joinToString(",")
        val failed = assertIs<UpdateService.CheckResult.Failed>(
            UpdateService.parseRelease(release(assets), "1.0.0", portable())
        )
        assertTrue(failed.message.contains("Linux"))
    }

    @Test
    fun sameVersionIsUpToDateEvenWithoutPackage() {
        val upToDate = assertIs<UpdateService.CheckResult.UpToDate>(
            UpdateService.parseRelease(release(""), "1.1.0", portable())
        )
        assertEquals("1.1.0", upToDate.current)
    }
}
