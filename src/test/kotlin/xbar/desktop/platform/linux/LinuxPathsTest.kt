package xbar.desktop.platform.linux

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * T021 / FR-002: каталоги Linux берутся из XDG, относительный XDG_CONFIG_HOME
 * по спецификации игнорируется. appRoot — каталог с bin/ рядом с лаунчером.
 */
class LinuxPathsTest {

    private val tmp: Path = Files.createTempDirectory("xbar-paths")

    private fun paths(
        env: Map<String, String> = mapOf("HOME" to tmp.resolve("home").toString()),
        appPath: String? = null,
        cwd: Path = tmp,
        userHome: Path = tmp.resolve("home"),
    ) = LinuxPaths(env = env, appPath = appPath, cwd = cwd, userHome = userHome)

    private fun xdg() = tmp.resolve("xdg-config")

    @Test
    fun absoluteXdgConfigHomeIsUsed() {
        val p = paths(
            mapOf(
                "HOME" to tmp.resolve("home").toString(),
                "XDG_CONFIG_HOME" to xdg().toString(),
            ),
        )
        assertEquals(xdg().resolve("X-BAR"), p.dataDir)
    }

    @Test
    fun relativeXdgConfigHomeIsIgnored() {
        val home = tmp.resolve("home")
        val p = paths(
            mapOf(
                "HOME" to home.toString(),
                "XDG_CONFIG_HOME" to "relative/config",
            ),
        )
        assertEquals(home.resolve(".config").resolve("X-BAR"), p.dataDir, p.dataDir.toString())
    }

    @Test
    fun blankXdgConfigHomeFallsBackToDotConfig() {
        val home = tmp.resolve("home")
        val p = paths(mapOf("HOME" to home.toString(), "XDG_CONFIG_HOME" to "   "))
        assertEquals(home.resolve(".config").resolve("X-BAR"), p.dataDir)
    }

    @Test
    fun blankHomeFallsBackToUserHome() {
        val userHome = tmp.resolve("passwd-home")
        val p = paths(mapOf("HOME" to " "), userHome = userHome)
        assertEquals(userHome.resolve(".config").resolve("X-BAR"), p.dataDir)
    }

    @Test
    fun appRootIsParentOfBinDirectory() {
        val root = tmp.resolve("X-BAR")
        val p = paths(appPath = root.resolve("bin").resolve("x-bar").toString())
        assertEquals(root, p.appRoot)
    }

    @Test
    fun appRootResolvesSymlinkedLauncher() {
        // POSIX symlink semantics; Windows temp paths resolve through 8.3/\?\ and are not the target of this test.
        assumeTrue(File.separatorChar == '/', "POSIX symlink semantics")
        // deb: /usr/bin/x-bar -> /opt/x-bar/bin/x-bar; appRoot обязан быть /opt/x-bar.
        val optRoot = tmp.resolve("opt-x-bar")
        val launcher = optRoot.resolve("bin").resolve("x-bar")
        Files.createDirectories(launcher.parent)
        Files.writeString(launcher, "")
        val usrBin = tmp.resolve("usr-bin")
        Files.createDirectories(usrBin)
        val symlink = usrBin.resolve("x-bar")
        try {
            Files.createSymbolicLink(symlink, launcher)
        } catch (_: UnsupportedOperationException) {
            return // Windows без прав на симлинки — сценарий проверяется на Ubuntu (T027)
        } catch (_: java.io.IOException) {
            return
        }
        assertEquals(optRoot, paths(appPath = symlink.toString()).appRoot)
    }

    @Test
    fun missingAppPathFallsBackToCurrentDirectory() {
        assertEquals(tmp, paths(appPath = null).appRoot)
        assertEquals(tmp, paths(appPath = "  ").appRoot)
    }

    @Test
    fun coreCandidatesFollowContractOrder() {
        val root = tmp.resolve("X-BAR")
        val p = paths(appPath = root.resolve("bin").resolve("x-bar").toString())
        assertEquals(
            listOf(
                root.resolve("lib").resolve("app").resolve("resources").resolve("core"),
                root.resolve("lib").resolve("app").resolve("core"),
                root.resolve("resources").resolve("core"),
            ),
            p.candidateCoreDirs,
        )
        assertEquals(3, p.candidateCoreDirs.size)
    }

    @Test
    fun autostartLivesInConfigDirectory() {
        val home = tmp.resolve("home")
        assertEquals(home.resolve(".config").resolve("autostart"), paths().autostartDir)
    }

    @Test
    fun autostartFollowsXdgConfigHome() {
        val home = tmp.resolve("home")
        val p = paths(
            mapOf(
                "HOME" to home.toString(),
                "XDG_CONFIG_HOME" to xdg().toString(),
            ),
        )
        assertEquals(xdg().resolve("autostart"), p.autostartDir)
        assertEquals(xdg().resolve("X-BAR"), p.dataDir)
    }

    @Test
    fun relativeXdgDoesNotMoveAutostart() {
        val home = tmp.resolve("home")
        val p = paths(mapOf("HOME" to home.toString(), "XDG_CONFIG_HOME" to "relative/config"))
        assertEquals(home.resolve(".config").resolve("autostart"), p.autostartDir)
    }
}
