package xbar.desktop.platform.linux

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.platform.FakeCommandRunner

/** T054: helper установки Linux — отдельные аргументы, staging+rollback, общий update-result.txt. */
class LinuxUpdateScriptTest {

    @Test
    fun debScriptUsesPkexecAndWritesResult() {
        val script = buildLinuxDebUpdateScript()
        assertTrue(script.startsWith("#!/bin/sh\n"))
        assertTrue(script.contains("set -eu"))
        assertTrue(script.contains("pkexec dpkg -i"))
        assertTrue(script.contains("write_result"))
        assertTrue(script.contains("printf 'code=%s"))
        assertTrue(script.contains("trap"))
        assertTrue(script.contains("kill -0"))
        assertTrue(script.contains("sleep 0.5"))
        assertTrue(script.contains("nohup"))
        assertTrue(script.contains("command -v pkexec"), "без pkexec помощник сообщает об ошибке")
        assertTrue(script.contains("write_result 127 false"))
        assertTrue(script.contains("pkexec libcap2-bin"))
    }

    @Test
    fun tarScriptStagesChecksAndRollsBack() {
        val script = buildLinuxTarUpdateScript()
        assertTrue(script.startsWith("#!/bin/sh\n"))
        assertTrue(script.contains("set -eu"))
        assertTrue(script.contains("tar -xzf"))
        // T076: до распаковки список проверяется на абсолютные пути и '..'.
        assertTrue(script.contains("tar -tzf"))
        assertTrue(script.contains("UNSAFE archive path"))
        assertTrue(script.contains("staging-"))
        assertTrue(script.contains("chmod 0755"))
        assertTrue(script.contains("rollback ok"))
        assertTrue(script.contains("write_result"))
        // Замена каталога атомарна: старый app_root уезжает в .old до mv нового.
        assertTrue(script.contains(".old."))
    }

    @Test
    fun scriptsNeverEvalOrJoinCommandLine() {
        for (script in listOf(buildLinuxDebUpdateScript(), buildLinuxTarUpdateScript())) {
            assertFalse(script.contains("eval "))
            assertFalse(script.contains("sh -c"))
        }
    }

    @Test
    fun debCommandKeepsArgumentsSeparate() {
        val root = Path.of("/tmp/x-bar-test")
        val helper = root.resolve("updates/install-update.sh")
        val deb = root.resolve("x-bar_1.1.0_amd64.deb")
        val result = root.resolve("updates/update-result.txt")
        val log = root.resolve("updates/install-update.log")
        val command = linuxDebUpdateCommand(helper, 42, deb, "1.1.0", result, log)
        assertEquals(
            listOf("/bin/sh", helper.toString(), "42", deb.toString(), "1.1.0", result.toString(), log.toString()),
            command,
        )
    }

    @Test
    fun tarCommandKeepsPathWithSpaceAsOneArgument() {
        val root = Path.of("/home/user with space/X-BAR")
        val helper = root.resolve("updates/install-update.sh")
        val archive = root.resolve("updates/X-BAR-1.1.0-linux-x64.tar.gz")
        val appRoot = root.resolve("app root")
        val launch = appRoot.resolve("bin/x-bar")
        val result = root.resolve("updates/update-result.txt")
        val log = root.resolve("updates/install-update.log")

        val command = linuxTarUpdateCommand(helper, 7, archive, "1.1.0", appRoot, launch, result, log)

        assertEquals("/bin/sh", command[0])
        assertEquals(9, command.size)
        assertEquals(archive.toString(), command[3])
        assertEquals(appRoot.toString(), command[5])
        assertEquals(launch.toString(), command[6])
        assertTrue(command[3].contains(" "))
        assertTrue(command[5].contains(" "))
    }

    @Test
    fun installRejectsForeignPackageAndUnsafeVersion() {
        val tmp = Files.createTempDirectory("xbar-linux-update")
        val paths = LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp)
        val installer = LinuxUpdateInstaller(paths, FakeCommandRunner())

        val foreign = Files.writeString(tmp.resolve("update.zip"), "x")
        assertFalse(installer.install(foreign, "1.1.0", null).launched)

        val deb = Files.writeString(tmp.resolve("x-bar_1.1.0_amd64.deb"), "x")
        // Версия попадает в имя staging-каталога — слэши и выход из каталога запрещены.
        assertFalse(installer.install(deb, "../../tmp", null).launched)
        assertFalse(installer.install(tmp.resolve("missing.deb"), "1.1.0", null).launched)
    }

    @Test
    fun debUpdateWithoutPkexecExplainsHowToInstall() {
        val tmp = Files.createTempDirectory("xbar-linux-update")
        val paths = LinuxPaths(env = mapOf("HOME" to tmp.toString()), cwd = tmp)
        val installer = LinuxUpdateInstaller(paths, FakeCommandRunner(), pkexecMissing = { true })
        val deb = Files.writeString(tmp.resolve("x-bar_1.1.1_amd64.deb"), "x")
        val result = installer.install(deb, "1.1.1", null)
        assertFalse(result.launched)
        assertTrue(result.message.orEmpty().contains("pkexec"), result.message.orEmpty())
        assertTrue(result.message.orEmpty().contains("libcap2-bin"), result.message.orEmpty())
        assertFalse(Files.exists(paths.dataDir.resolve("updates/install-update.sh")))
        assertFalse(Files.exists(paths.dataDir.resolve("updates/update-result.txt")), "результат не пишется в обход помощника")

        // tar.gz не требует pkexec: guard его не блокирует.
        val tar = Files.writeString(tmp.resolve("X-BAR-1.1.1-linux-x64.tar.gz"), "x")
        val tarResult = installer.install(tar, "1.1.1", null)
        assertFalse(tarResult.message.orEmpty().contains("pkexec"), tarResult.message.orEmpty())
    }
}
