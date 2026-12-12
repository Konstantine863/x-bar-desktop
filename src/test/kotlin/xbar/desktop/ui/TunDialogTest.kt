package xbar.desktop.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import xbar.desktop.data.Profile
import xbar.desktop.model.AppModel
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.TunAccess
import xbar.desktop.ui.screens.ServerListScreen
import xbar.desktop.ui.theme.XbarTheme

/** T047: диалог TUN говорит про pkexec на Linux, про перезапуск — на Windows, про причину — если нельзя. */
@OptIn(ExperimentalTestApi::class)
class TunDialogTest {

    private fun render(platform: FakePlatform, body: () -> Unit) {
        Platforms.overrideForTests(platform)
        try {
            body()
        } finally {
            Platforms.resetForTests()
        }
    }

    @Test
    fun linuxOffersPkexecCapabilities() = runComposeUiTest {
        val fake = FakePlatform().apply {
            tun = TunAccess.Missing(listOf("pkexec"), "нет capabilities")
        }
        render(fake) {
            val model = AppModel(Profile())
            setContent {
                XbarTheme(model.settings) {
                    ServerListScreen(model = model, onAddProvider = {}, onOpenSettings = {})
                }
            }
            onNodeWithText("TUN").performClick()

            onNodeWithText("Режим TUN создаёт сетевой адаптер", substring = true).assertIsDisplayed()
            onNodeWithText("Выдать права").assertIsDisplayed()
            onNodeWithText("Остаться на прокси").assertIsDisplayed()
            onNodeWithText("Перезапустить").assertDoesNotExist()
        }
    }

    @Test
    fun windowsKeepsRestartDialog() = runComposeUiTest {
        val fake = FakePlatform(os = OsFamily.WINDOWS, osLabel = "Windows").apply {
            tun = TunAccess.Missing(emptyList(), "Требуются права администратора (UAC)")
        }
        render(fake) {
            val model = AppModel(Profile())
            setContent {
                XbarTheme(model.settings) {
                    ServerListScreen(model = model, onAddProvider = {}, onOpenSettings = {})
                }
            }
            onNodeWithText("TUN").performClick()

            onNodeWithText("Перезапустить").assertIsDisplayed()
            onNodeWithText("Перезапустить X-BAR с правами администратора", substring = true).assertIsDisplayed()
            onNodeWithText("Выдать права").assertDoesNotExist()
        }
    }

    @Test
    fun unsupportedTunShowsReasonWithoutGrant() = runComposeUiTest {
        val fake = FakePlatform().apply {
            tun = TunAccess.Unsupported("нет /dev/net/tun")
        }
        render(fake) {
            val model = AppModel(Profile())
            setContent {
                XbarTheme(model.settings) {
                    ServerListScreen(model = model, onAddProvider = {}, onOpenSettings = {})
                }
            }
            onNodeWithText("TUN").performClick()

            onNodeWithText("нет /dev/net/tun").assertIsDisplayed()
            onNodeWithText("Остаться на прокси").assertIsDisplayed()
            onNodeWithText("Выдать права").assertDoesNotExist()
            onNodeWithText("Перезапустить").assertDoesNotExist()
        }
    }
}
