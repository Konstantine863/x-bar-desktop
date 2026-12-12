package xbar.desktop.core

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** XRAY_LOCATION_ASSET: geoip.dat после разделения core лежит отдельно от xray.exe. */
class XrayRunnerAssetDirTest {

    private val roots = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        roots.forEach { it.toFile().deleteRecursively() }
    }

    private fun root(): Path = createTempDirectory("xbar-asset").also { roots.add(it) }

    private fun touch(dir: Path, name: String) {
        Files.createDirectories(dir)
        Files.createFile(dir.resolve(name))
    }

    @Test
    fun devLayoutUsesCoreCommon() {
        val appRoot = root()
        val common = appRoot.resolve("core").resolve("common")
        touch(common, "geoip.dat")
        val coreDir = appRoot.resolve("core").resolve("windows")
        touch(coreDir, "xray.exe")

        assertEquals(common, XrayRunner.geoAssetDir(coreDir, appRoot))
    }

    @Test
    fun assetNextToCoreNeedsNoVariable() {
        val appRoot = root()
        val coreDir = appRoot.resolve("resources").resolve("core")
        touch(coreDir, "xray.exe")
        touch(coreDir, "geoip.dat")

        assertNull(XrayRunner.geoAssetDir(coreDir, appRoot))
    }

    @Test
    fun packagedSplitLayoutUsesResourcesCommonCore() {
        val appRoot = root()
        val common = appRoot.resolve("app").resolve("resources").resolve("common").resolve("core")
        touch(common, "geoip.dat")
        val coreDir = appRoot.resolve("app").resolve("resources").resolve("windows").resolve("core")
        touch(coreDir, "xray.exe")

        assertEquals(common, XrayRunner.geoAssetDir(coreDir, appRoot))
    }

    @Test
    fun missingAssetLeavesVariableUnset() {
        val appRoot = root()

        assertNull(XrayRunner.geoAssetDir(appRoot.resolve("core"), appRoot))
    }
}
