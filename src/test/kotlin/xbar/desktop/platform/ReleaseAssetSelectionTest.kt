package xbar.desktop.platform

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform
import xbar.desktop.platform.windows.WindowsPlatform

/** T052: ассет обновления выбирается под способ установки (MSI/zip на Windows, deb/tar.gz на Linux). */
class ReleaseAssetSelectionTest {

    private fun asset(name: String, kind: AssetKind, url: String = "https://example.com/" + name) =
        ReleaseAsset(name = name, url = url, size = 1024L, sha256 = null, kind = kind)

    private val msi = asset("X-BAR-1.1.0-x64.msi", AssetKind.MSI)
    private val zip = asset("X-BAR-1.1.0-win-x64.zip", AssetKind.WINDOWS_ZIP)
    private val deb = asset("x-bar_1.1.0_amd64.deb", AssetKind.LINUX_DEB)
    private val tar = asset("X-BAR-1.1.0-linux-x64.tar.gz", AssetKind.LINUX_TAR_GZ)

    @Test
    fun windowsMsiInstallPrefersMsi() {
        val platform = WindowsPlatform(InstallKind.WINDOWS_MSI)
        assertEquals(msi, platform.chooseUpdateAsset(listOf(zip, msi)))
    }

    @Test
    fun windowsPortablePrefersMsiThenZip() {
        val platform = WindowsPlatform(InstallKind.PORTABLE)
        assertEquals(msi, platform.chooseUpdateAsset(listOf(zip, msi)))
        assertEquals(zip, platform.chooseUpdateAsset(listOf(zip)))
    }

    @Test
    fun windowsIgnoresInsecureUrls() {
        val platform = WindowsPlatform(InstallKind.WINDOWS_MSI)
        val insecure = asset("X-BAR-1.1.0-x64.msi", AssetKind.MSI, "http://example.com/x.msi")
        assertNull(platform.chooseUpdateAsset(listOf(insecure)))
    }

    @Test
    fun linuxTarGzForPortable() {
        val tmp = Files.createTempDirectory("xbar-linux-assets")
        val platform = LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp),
            FakeCommandRunner { CommandResult(1, "", "") },
            Arch.X64,
        )
        assertEquals(InstallKind.PORTABLE, platform.installKind)
        assertEquals(tar, platform.chooseUpdateAsset(listOf(deb, tar)))
    }

    @Test
    fun linuxDebForDebInstall() {
        val tmp = Files.createTempDirectory("xbar-linux-assets-deb")
        val platform = LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), appPath = "/opt/x-bar/bin/x-bar", cwd = tmp),
            FakeCommandRunner { CommandResult(0, "", "") },
            Arch.X64,
        )
        assertEquals(InstallKind.LINUX_DEB, platform.installKind)
        assertEquals(deb, platform.chooseUpdateAsset(listOf(deb, tar)))
    }

    @Test
    fun windowsNeverPicksLinuxPackages() {
        val platform = WindowsPlatform(InstallKind.PORTABLE)
        assertNull(platform.chooseUpdateAsset(listOf(deb, tar)))
    }

    @Test
    fun linuxNeverPicksWindowsPackages() {
        val tmp = Files.createTempDirectory("xbar-linux-assets-foreign")
        val platform = LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp),
            FakeCommandRunner { CommandResult(1, "", "") },
            Arch.X64,
        )
        assertNull(platform.chooseUpdateAsset(listOf(msi, zip)))
    }

    @Test
    fun emptyAssetListHasNoChoice() {
        assertNull(WindowsPlatform(InstallKind.PORTABLE).chooseUpdateAsset(emptyList()))
    }

    @Test
    fun debWithDebianRevisionNameIsChosen() {
        val tmp = Files.createTempDirectory("xbar-linux-assets-revision")
        val platform = LinuxPlatform(
            LinuxPaths(env = mapOf("HOME" to tmp.toString()), appPath = "/opt/x-bar/bin/x-bar", cwd = tmp),
            FakeCommandRunner { CommandResult(0, "", "") },
            Arch.X64,
        )
        val revision = asset("x-bar_1.1.0-1_amd64.deb", AssetKind.LINUX_DEB)
        assertEquals(revision, platform.chooseUpdateAsset(listOf(tar, revision)))
    }
}
