package xbar.desktop.platform

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import xbar.desktop.data.Paths
import xbar.desktop.platform.linux.LinuxPaths

/** T012: все пути берутся из Platform, а не из %APPDATA% напрямую. */
class PathsPlatformTest {

    @Test
    fun pathsFollowCurrentPlatform() {
        val fake = FakePlatform()
        try {
            Platforms.overrideForTests(fake)
            assertEquals(fake.dataDir, Paths.dataDir)
            assertEquals(fake.appRoot, Paths.appDir)
            assertEquals(fake.coreExecutable.parent, Paths.coreDir)
            assertEquals(fake.coreExecutable, Paths.xrayExe)
            assertEquals(fake.coreExecutable.parent.resolve("run.json"), Paths.runJson)
            assertEquals(fake.dataDir.resolve("updates"), Paths.updatesDir)
            assertEquals(fake.dataDir.resolve("logs"), Paths.logsDir)
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun linuxPathsHonourXdgConfigHome() {
        val paths = LinuxPaths(
            env = mapOf("HOME" to "/home/u", "XDG_CONFIG_HOME" to "/tmp/conf"),
            appPath = "/opt/x-bar/bin/x-bar",
            cwd = Path.of("/home/u"),
        )
        assertEquals(Path.of("/tmp/conf").resolve("X-BAR"), paths.dataDir)
        assertEquals(Path.of("/opt/x-bar"), paths.appRoot)
    }

    @Test
    fun linuxPathsFallBackToHomeDotConfig() {
        val home = Files.createTempDirectory("xbar-home")
        val paths = LinuxPaths(env = emptyMap(), appPath = null, cwd = home, userHome = home)
        assertEquals(home.resolve(".config").resolve("X-BAR"), paths.dataDir)
        assertEquals(home, paths.appRoot)
    }
}
