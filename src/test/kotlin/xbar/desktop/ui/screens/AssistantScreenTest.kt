package xbar.desktop.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import xbar.desktop.core.AssistantModel
import xbar.desktop.data.Settings
import xbar.desktop.ui.theme.XbarTheme

/** T066: понятные ошибки загрузки llama.cpp и кнопка повторного скачивания. */
@OptIn(ExperimentalTestApi::class)
class AssistantScreenTest {
    @Test
    fun linuxBuildMissingShowsMessageAndRetry() = runComposeUiTest {
        var downloads = 0
        setContent {
            XbarTheme(Settings()) {
                AssistantModelCard(
                    selected = "0.5b",
                    status = AssistantModel.Status.Failed("Linux-сборка не найдена"),
                    onSelect = {},
                    onDownload = { downloads++ },
                    onCancel = {},
                    onStart = {},
                    onStop = {},
                    onDelete = {},
                )
            }
        }
        onNodeWithText("Linux-сборка не найдена").assertIsDisplayed()
        onNodeWithText("Скачать снова").performClick()
        assertEquals(1, downloads)
    }

    @Test
    fun archiveWithoutServerBinaryShowsMessageAndRetry() = runComposeUiTest {
        var downloads = 0
        setContent {
            XbarTheme(Settings()) {
                AssistantModelCard(
                    selected = "0.5b",
                    status = AssistantModel.Status.Failed("В архиве нет llama-server"),
                    onSelect = {},
                    onDownload = { downloads++ },
                    onCancel = {},
                    onStart = {},
                    onStop = {},
                    onDelete = {},
                )
            }
        }
        onNodeWithText("В архиве нет llama-server").assertIsDisplayed()
        onNodeWithText("Скачать снова").performClick()
        assertEquals(1, downloads)
    }
}
