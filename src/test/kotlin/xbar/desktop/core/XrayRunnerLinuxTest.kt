package xbar.desktop.core

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import xbar.desktop.data.Paths
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/**
 * T023 / FR-013: запуск и остановка ядра на Linux-раскладке — команда run -c run.json,
 * рабочий каталог core, отсутствие ядра не оставляет run.json и процесс.
 * На Windows реальный запуск Linux-ядра не проверить: сценарий с шелл-скриптом
 * пропускается, пока Linux-пакеты не соберутся на Ubuntu (T027/T028).
 */
class XrayRunnerLinuxTest {

    @Test
    fun missingCoreFailsWithoutStartingProcessAndWithoutRunJson() = runBlocking {
        val tmp = Files.createTempDirectory("xbar-runner-missing")
        val exe = tmp.resolve("nocore").resolve("xray")
        Platforms.overrideForTests(FakePlatform(dataDir = tmp, appRoot = tmp, coreExecutable = exe))
        val runner = XrayRunner()
        try {
            assertFalse(runner.isRunning())
            val result = runner.start("{ }")
            assertTrue(result.isFailure, "без xray start должен вернуть failure")
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("Ядро не найдено"), message)
            assertFalse(Files.exists(Paths.runJson), "run.json не должен создаваться без ядра")
            assertFalse(runner.isRunning())
            runner.stop()
        } finally {
            runner.stop()
            Platforms.resetForTests()
        }
    }

    @Test
    fun commandMatchesCoreContract() {
        val exe = Path.of("/opt/x-bar/lib/app/resources/core/xray")
        val config = Path.of("/home/u/.config/X-BAR/run.json")
        assertEquals(
            listOf(exe.toString(), "run", "-c", config.toAbsolutePath().toString()),
            XrayRunner.command(exe, config),
        )
    }

    @Test
    fun startAndStopFakeCoreOnPosix() = runBlocking {
        // ponytail: на Windows-хосте живой Linux-процесс недоступен; проверено на POSIX-хосте.
        if (File.separatorChar != '/') return@runBlocking
        val tmp = Files.createTempDirectory("xbar-runner-posix")
        val coreDir = tmp.resolve("core")
        Files.createDirectories(coreDir)
        val exe = coreDir.resolve("xray")
        Files.writeString(exe, "#!/bin/sh\nsleep 10\n")
        assertTrue(exe.toFile().setExecutable(true), "не удалось выставить +x на " + exe)

        Platforms.overrideForTests(FakePlatform(dataDir = tmp, appRoot = tmp, coreExecutable = exe))
        val runner = XrayRunner()
        try {
            val config = "{\"inbounds\":[]}"
            val result = runner.start(config)
            assertTrue(result.isSuccess, "start вернул: " + result.exceptionOrNull())
            assertTrue(runner.isRunning(), "после успешного start процесс должен быть жив")
            assertEquals(config, Files.readString(Paths.runJson))
            assertEquals(coreDir, Paths.coreDir)
        } finally {
            runner.stop()
            Platforms.resetForTests()
        }
        assertFalse(runner.isRunning(), "после stop ядро не запущено")
    }
}
