package xbar.desktop.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import xbar.desktop.data.Profile
import xbar.desktop.data.Settings
import xbar.desktop.model.AppModel
import xbar.desktop.model.Provider
import xbar.desktop.model.Server
import xbar.desktop.platform.Platforms
import xbar.desktop.ui.screens.AddSubscriptionScreen
import xbar.desktop.ui.screens.ConnectionScreen
import xbar.desktop.ui.screens.ServerListScreen
import xbar.desktop.ui.screens.SettingsScreen
import xbar.desktop.ui.theme.XbarTheme

/** Сквозные проверки экранов без сети и без записи профиля на диск. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    @Test
    fun emptyServerListShowsOnboarding() = runComposeUiTest {
        val model = AppModel(Profile())
        setContent {
            XbarTheme(Settings()) {
                ServerListScreen(model = model, onAddProvider = {}, onOpenSettings = {})
            }
        }
        onNodeWithText("Нет провайдеров. Добавьте подписку.").assertIsDisplayed()
        onNodeWithText("Добавить провайдера").assertIsDisplayed()
    }

    @Test
    fun serverListHeaderButtonsCallNavigation() = runComposeUiTest {
        val model = AppModel(Profile())
        var addClicks = 0
        var settingsClicks = 0
        setContent {
            XbarTheme(Settings()) {
                ServerListScreen(
                    model = model,
                    onAddProvider = { addClicks++ },
                    onOpenSettings = { settingsClicks++ },
                )
            }
        }
        onNodeWithContentDescription("Добавить провайдера").performClick()
        onNodeWithContentDescription("Настройки").performClick()
        assertEquals(1, addClicks)
        assertEquals(1, settingsClicks)
    }

    @Test
    fun providerCardShowsGroupsAndConnectState() = runComposeUiTest {
        val provider = Provider(id = "provider-1", title = "BAR-COM")
        val server = Server(
            id = "server-1",
            name = "Тестовый узел",
            group = "ОСНОВНЫЕ",
            providerId = provider.id,
        )
        // Выбор узла — публичный сценарий (lastServerId при создании модели), без записи профиля.
        val selection = mutableStateOf<String?>(null)
        setContent {
            val current = remember(selection.value) {
                AppModel(
                    Profile(
                        providers = listOf(provider),
                        servers = listOf(server),
                        settings = Settings(collapseProviders = false),
                        lastServerId = selection.value,
                    ),
                )
            }
            XbarTheme(current.settings) {
                ServerListScreen(model = current, onAddProvider = {}, onOpenSettings = {})
            }
        }
        onNodeWithText("BAR-COM").assertIsDisplayed()
        onNodeWithText("ОСНОВНЫЕ").assertIsDisplayed()
        // Надпись есть, но кнопка ещё не активна: сравнение текста — единственный
        // доступный признак без записи в приватное состояние модели.
        onNodeWithText("Выберите сервер").assertIsDisplayed()

        runOnIdle { selection.value = server.id }
        onNodeWithText("Подключиться").assertIsDisplayed()
    }

    @Test
    fun addSubscriptionRejectsInvalidLinkAndSavesValidOne() = runComposeUiTest {
        val model = AppModel(Profile())
        var saved: String? = null
        setContent {
            XbarTheme(model.settings) {
                AddSubscriptionScreen(model = model, onBack = {}, onSave = { saved = it })
            }
        }
        onNode(hasSetTextAction()).performTextInput("not-a-subscription-url")
        onNodeWithText("Сохранить").performClick()
        onNodeWithText("Некорректная ссылка").assertIsDisplayed()
        assertNull(saved)

        onNode(hasSetTextAction()).performTextClearance()
        onNode(hasSetTextAction()).performTextInput("https://example.com/sub")
        onNodeWithText("Сохранить").performClick()
        assertEquals("https://example.com/sub", saved)
    }

    @Test
    fun settingsScreenExpandsApplicationSection() = runComposeUiTest {
        val model = AppModel(Profile())
        setContent {
            XbarTheme(model.settings) {
                SettingsScreen(
                    model = model,
                    onBack = {},
                    onOpenLogs = {},
                    onOpenDev = {},
                    onOpenAssistant = {},
                )
            }
        }
        onNodeWithText("Настройки приложения").performClick()
        onNodeWithText("Тёмная тема").assertIsDisplayed()
        onNodeWithText("Размер шрифта").assertIsDisplayed()
    }

    @Test
    fun settingsAboutShowsOsNeutralTitle() = runComposeUiTest {
        val model = AppModel(Profile())
        setContent {
            XbarTheme(model.settings) {
                SettingsScreen(
                    model = model,
                    onBack = {},
                    onOpenLogs = {},
                    onOpenDev = {},
                    onOpenAssistant = {},
                )
            }
        }
        onNodeWithText("О приложении").performClick()
        onNodeWithText("X-BAR для " + Platforms.current.osLabel).assertIsDisplayed()
    }

    @Test
    fun connectionScreenShowsSelectedServer() = runComposeUiTest {
        val server = Server(
            id = "server-1",
            name = "Тестовый узел",
            address = "example.com",
            providerId = "",
        )
        val model = AppModel(Profile(servers = listOf(server), lastServerId = server.id))
        setContent {
            XbarTheme(model.settings) {
                ConnectionScreen(model = model, onBack = {})
            }
        }
        onNodeWithText("Тестовый узел").assertIsDisplayed()
        onNodeWithText("Отключено").assertIsDisplayed()
        onNodeWithText("Подключить").assertIsDisplayed()
    }
}
