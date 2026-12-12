package xbar.desktop.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.model.AppModel
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.OperationResult
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.screens.SettingsScreen
import xbar.desktop.ui.theme.XbarTheme

/** T045: «Автозапуск» показывает состояние ОС и применяет его через Platform, откатываясь при отказе. */
@OptIn(ExperimentalTestApi::class)
class SettingsAutostartTest {

    // В карточке «Поведение» три Switch одного уровня — автозапуск идёт первым.
    private val toggle = isToggleable() and hasAnySibling(hasText("Запускать прокси при загрузке устройства"))

    private fun openSettingsPanel(platform: FakePlatform, body: () -> Unit) {
        Platforms.overrideForTests(platform)
        try {
            body()
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun initialValueComesFromPlatform() = runComposeUiTest {
        val fake = FakePlatform().apply { autostart = true }
        openSettingsPanel(fake) {
            val model = AppModel(Profile(settings = Settings(autoStart = false)))
            setContent {
                XbarTheme(model.settings) {
                    SettingsScreen(model, onBack = {}, onOpenLogs = {}, onOpenDev = {}, onOpenAssistant = {})
                }
            }
            onNodeWithText("Настройки приложения").performClick()
            onNodeWithText("Автозапуск").performScrollTo().assertIsDisplayed()
            onAllNodes(toggle)[0].performScrollTo().assertIsOn()
        }
    }

    @Test
    fun toggleAppliesToPlatformAndSettings() = runComposeUiTest {
        val fake = FakePlatform().apply { autostart = false }
        openSettingsPanel(fake) {
            val model = AppModel(Profile(settings = Settings(autoStart = false)))
            setContent {
                XbarTheme(model.settings) {
                    SettingsScreen(model, onBack = {}, onOpenLogs = {}, onOpenDev = {}, onOpenAssistant = {})
                }
            }
            onNodeWithText("Настройки приложения").performClick()
            onAllNodes(toggle)[0].performScrollTo().assertIsOff()

            onAllNodes(toggle)[0].performScrollTo().performClick()
            waitForIdle()

            assertTrue(fake.autostart, "автозапуск должен создаваться в ОС")
            assertTrue(model.settings.autoStart)
            onAllNodes(toggle)[0].performScrollTo().assertIsOn()
        }
    }

    @Test
    fun failureRollsBackAndShowsToast() = runComposeUiTest {
        val fake = FakePlatform().apply {
            autostart = false
            autostartResult = OperationResult(false, "Автозапуск запрещён политикой")
        }
        openSettingsPanel(fake) {
            val model = AppModel(Profile(settings = Settings(autoStart = false)))
            setContent {
                XbarTheme(model.settings) {
                    SettingsScreen(model, onBack = {}, onOpenLogs = {}, onOpenDev = {}, onOpenAssistant = {})
                }
            }
            onNodeWithText("Настройки приложения").performClick()
            onAllNodes(toggle)[0].performScrollTo().performClick()
            waitForIdle()

            assertFalse(fake.autostart)
            assertFalse(model.settings.autoStart, "настройка возвращается вместе с переключателем")
            assertEquals("Автозапуск запрещён политикой", model.toast)
            onAllNodes(toggle)[0].performScrollTo().assertIsOff()
        }
    }
}