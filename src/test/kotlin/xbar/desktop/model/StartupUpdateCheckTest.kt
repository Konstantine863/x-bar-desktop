package xbar.desktop.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms

/** Проверка обновлений при старте: включённое автообновление проверяет сразу, выключенное — молча ничего не делает. */
class StartupUpdateCheckTest {

    private fun model(settings: Settings): AppModel {
        Platforms.overrideForTests(FakePlatform())
        return AppModel(Profile(settings = settings))
    }

    @Test
    fun enabledChecksImmediatelyEvenWithFreshLastCheck() {
        val settings = Settings(
            updateCheckEnabled = true,
            lastUpdateCheckAt = System.currentTimeMillis(),
            repoUrl = "http://127.0.0.1:9/",
        )
        val model = model(settings)
        try {
            model.maybeCheckUpdates()
            // Свежий lastUpdateCheckAt больше не блокирует проверку: 6-часовой гейт удалён.
            assertTrue(model.updateChecking, "проверка должна стартовать сразу при включённом автообновлении")
            assertEquals("Проверяю обновления…", model.updateStatus)
        } finally {
            model.shutdown()
            Platforms.resetForTests()
        }
    }

    @Test
    fun disabledDoesNotCheck() {
        val settings = Settings(
            updateCheckEnabled = false,
            lastUpdateCheckAt = 1L,
            repoUrl = "http://127.0.0.1:9/",
        )
        val model = model(settings)
        try {
            model.maybeCheckUpdates()
            assertFalse(model.updateChecking, "при выключенном автообновлении проверка не запускается")
            assertEquals("", model.updateStatus)
        } finally {
            model.shutdown()
            Platforms.resetForTests()
        }
    }
}
