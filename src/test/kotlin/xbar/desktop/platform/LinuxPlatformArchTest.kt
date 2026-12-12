package xbar.desktop.platform

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import xbar.desktop.platform.linux.LinuxPaths
import xbar.desktop.platform.linux.LinuxPlatform

/** FR-030: LinuxPlatform отказывается работать на не-x86_64 и без ядра, а не падает молча. */
class LinuxPlatformArchTest {

    private inline fun <T> withFakeLog(block: () -> T): T {
        Platforms.overrideForTests(FakePlatform())
        return try {
            block()
        } finally {
            Platforms.resetForTests()
        }
    }

    private fun appRootWithCore(tmp: Path): Path {
        val appRoot = tmp.resolve("app")
        val core = appRoot.resolve("lib").resolve("app").resolve("resources").resolve("core")
        Files.createDirectories(core)
        val exe = core.resolve("xray")
        Files.writeString(exe, "")
        runCatching { exe.toFile().setExecutable(true) }
        return appRoot
    }

    private fun linuxPaths(appRoot: Path, tmp: Path): LinuxPaths = LinuxPaths(
        env = mapOf("HOME" to tmp.toString()),
        appPath = appRoot.resolve("bin").resolve("x-bar").toString(),
        cwd = tmp,
    )

    @Test
    fun x64CoreFoundAndExecutable() = withFakeLog {
        val tmp = Files.createTempDirectory("xbar-linux")
        val appRoot = appRootWithCore(tmp)
        val paths = linuxPaths(appRoot, tmp)
        val platform = LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.X64)

        assertNull(platform.coreError)
        assertEquals("xray", platform.coreExecutable.fileName.toString())
        assertEquals(paths.coreDir, platform.identity.coreDir)
    }

    @Test
    fun arm64IsUnsupportedWithReason() = withFakeLog {
        val tmp = Files.createTempDirectory("xbar-linux-arm")
        val appRoot = appRootWithCore(tmp)
        val paths = linuxPaths(appRoot, tmp)
        val platform = LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.ARM64)

        assertTrue(platform.coreError.orEmpty().contains("Архитектура"), platform.coreError.orEmpty())
        assertIs<TunAccess.Unsupported>(platform.tunAccess())
    }

    @Test
    fun missingCoreIsReported() = withFakeLog {
        val tmp = Files.createTempDirectory("xbar-linux-nocore")
        val appRoot = tmp.resolve("app")
        val paths = linuxPaths(appRoot, tmp)
        val platform = LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.X64)

        assertTrue(platform.coreError.orEmpty().contains("не найдено"), platform.coreError.orEmpty())
        assertIs<TunAccess.Unsupported>(platform.tunAccess())
    }

    @Test
    fun debInstallKindWhenInstalledUnderOpt() = withFakeLog {
        val tmp = Files.createTempDirectory("xbar-linux-deb")
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.toString()),
            appPath = "/opt/x-bar/bin/x-bar",
            cwd = tmp,
        )
        val platform = LinuxPlatform(paths, FakeCommandRunner { CommandResult(0, "", "") }, Arch.X64)
        assertEquals(InstallKind.LINUX_DEB, platform.installKind)
    }

    @Test
    fun portableWhenDpkgSaysNo() = withFakeLog {
        val tmp = Files.createTempDirectory("xbar-linux-portable")
        val paths = LinuxPaths(
            env = mapOf("HOME" to tmp.toString()),
            appPath = "/opt/x-bar/bin/x-bar",
            cwd = tmp,
        )
        val platform = LinuxPlatform(paths, FakeCommandRunner { CommandResult(1, "", "") }, Arch.X64)
        assertEquals(InstallKind.PORTABLE, platform.installKind)
    }
}
