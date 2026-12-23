package xbar.desktop.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.model.AppModel
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.screens.AppProxyScreen
import xbar.desktop.ui.theme.XbarTheme

/** T051: на Linux «Прокси для приложений» — карточка-объяснение без InstalledApps/режимов. */
@OptIn(ExperimentalTestApi::class)
class AppProxyGateTest {

    @Test
    fun linuxHidesModeListAndSearch() = runComposeUiTest {
        val fake = FakePlatform()
        Platforms.overrideForTests(fake)
        try {
            val model = AppModel(Profile(settings = Settings(perAppVpnList = listOf("chrome"))))
            setContent {
                XbarTheme(model.settings) {
                    AppProxyScreen(model = model, onBack = {})
                }
            }

            onNodeWithText("Прокси для приложений пока поддерживается только в Windows", substring = true)
                .assertIsDisplayed()
            onNodeWithText("Поиск приложения").assertDoesNotExist()
            onNodeWithText("Через VPN").assertDoesNotExist()
            onNodeWithText("Напрямую").assertDoesNotExist()
        } finally {
            Platforms.resetForTests()
        }
    }
}
