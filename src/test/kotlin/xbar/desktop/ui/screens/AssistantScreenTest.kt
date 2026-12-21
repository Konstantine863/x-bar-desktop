package xbar.desktop.ui.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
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

    @Test
    fun modelTabsGroupRecommendedLightAndHeavy() {
        val models = AssistantModel.models
        assertEquals(
            listOf("1.5b", "1.5b-coder", "3b", "7b"),
            models.filter(ModelTab.RECOMMENDED::includes).map { it.id },
        )
        assertEquals(
            listOf("0.5b", "0.5b-coder", "1.5b", "1.5b-coder"),
            models.filter(ModelTab.LIGHT::includes).map { it.id },
        )
        assertEquals(
            listOf("3b", "3b-coder", "7b", "7b-coder"),
            models.filter(ModelTab.HEAVY::includes).map { it.id },
        )
        assertEquals(ModelTab.LIGHT, ModelTab.initial(AssistantModel.model("0.5b")))
        assertEquals(ModelTab.HEAVY, ModelTab.initial(AssistantModel.model("7b-coder")))
        assertEquals(ModelTab.RECOMMENDED, ModelTab.initial(AssistantModel.model("3b")))
        // Вкладка «Скачанные» не может быть вкладкой по умолчанию.
        AssistantModel.models.forEach {
            assertNotEquals(ModelTab.DOWNLOADED, ModelTab.initial(it))
        }
    }

    @Test
    fun downloadedTabIncludesOnlyActuallyDownloadedFiles() {
        val savedRoot = AssistantModel.root
        val temp = Files.createTempDirectory("xbar-model-tab")
        try {
            AssistantModel.root = temp
            val downloaded = AssistantModel.models.first { it.tier == AssistantModel.Tier.HEAVY && !it.recommended }
            val modelsDir = temp.resolve("models")
            Files.createDirectories(modelsDir)
            Files.write(modelsDir.resolve(downloaded.file), byteArrayOf(1, 2, 3))
            assertEquals(
                listOf(downloaded.id),
                AssistantModel.models.filter(ModelTab.DOWNLOADED::includes).map { it.id },
            )
            // Файл нулевого размера скачанной моделью не считается.
            val empty = AssistantModel.models.first { it.id == "7b" }
            Files.write(modelsDir.resolve(empty.file), ByteArray(0))
            assertFalse(ModelTab.DOWNLOADED.includes(empty))
        } finally {
            AssistantModel.root = savedRoot
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun downloadedTabEmptyStateShowsHint() = runComposeUiTest {
        val savedRoot = AssistantModel.root
        val temp = Files.createTempDirectory("xbar-model-tab-empty")
        try {
            AssistantModel.root = temp
            setContent {
                XbarTheme(Settings()) {
                    AssistantModelCard(
                        selected = "0.5b",
                        status = AssistantModel.Status.NotInstalled,
                        onSelect = {},
                        onDownload = {},
                        onCancel = {},
                        onStart = {},
                        onStop = {},
                        onDelete = {},
                    )
                }
            }
            onNodeWithText("Скачанные").performClick()
            onNodeWithText("Скачанных моделей пока нет", substring = true).assertIsDisplayed()
        } finally {
            AssistantModel.root = savedRoot
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun modelProcessToggleShowsLogTail() = runComposeUiTest {
        val savedRoot = AssistantModel.root
        val temp = Files.createTempDirectory("xbar-model-process")
        try {
            AssistantModel.root = temp
            Files.writeString(temp.resolve("llama-server.log"), "llama server started on port 18080")
            setContent {
                XbarTheme(Settings()) {
                    AssistantModelCard(
                        selected = "0.5b",
                        status = AssistantModel.Status.NotInstalled,
                        onSelect = {},
                        onDownload = {},
                        onCancel = {},
                        onStart = {},
                        onStop = {},
                        onDelete = {},
                        showModelProcess = true,
                    )
                }
            }
            onNodeWithText("Показать процесс модели").performClick()
            onNodeWithText("llama server started on port 18080", substring = true).assertIsDisplayed()
        } finally {
            AssistantModel.root = savedRoot
            temp.toFile().deleteRecursively()
        }
    }

    @Test
    fun modelProcessHiddenWithoutFlag() = runComposeUiTest {
        setContent {
            XbarTheme(Settings()) {
                AssistantModelCard(
                    selected = "0.5b",
                    status = AssistantModel.Status.NotInstalled,
                    onSelect = {},
                    onDownload = {},
                    onCancel = {},
                    onStart = {},
                    onStop = {},
                    onDelete = {},
                )
            }
        }
        onNodeWithText("Показать процесс модели").assertDoesNotExist()
    }
}
