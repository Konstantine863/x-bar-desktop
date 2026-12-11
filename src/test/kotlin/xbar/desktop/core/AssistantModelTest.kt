package xbar.desktop.core

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistantModelTest {
    @TempDir
    lateinit var temp: Path

    private val savedRoot = AssistantModel.root

    @AfterEach
    fun restore() {
        AssistantModel.root = savedRoot
    }

    @Test
    fun catalogHasThreeGgufModels() {
        assertEquals(listOf("0.5b", "1.5b", "3b"), AssistantModel.models.map { it.id })
        AssistantModel.models.forEach { model ->
            assertTrue(model.file.endsWith(".gguf"), model.file)
            assertTrue(model.file.startsWith("qwen2.5-" + model.id), model.file)
            assertTrue(model.approxBytes > 0L)
        }
        assertEquals("0.5b", AssistantModel.model("unknown").id)
    }

    @Test
    fun modelPathAndReadinessFollowRoot() {
        AssistantModel.root = temp
        val path = AssistantModel.modelPath("1.5b")
        assertEquals(temp.resolve("models").resolve("qwen2.5-1.5b-instruct-q4_k_m.gguf"), path)
        assertFalse(AssistantModel.isReady("1.5b"))
        Files.createDirectories(path.parent)
        Files.writeString(path, "gguf")
        assertTrue(AssistantModel.isReady("1.5b"))
    }

    @Test
    fun picksCpuWindowsAssetFromReleases() {
        val json = """
            [
              {"tag_name": "v1.1.1", "assets": []},
              {"tag_name": "b13171", "assets": [
                {"name": "llama-b13171-bin-win-cuda-12.4-x64.zip", "browser_download_url": "https://example.com/cuda.zip"},
                {"name": "llama-b13171-bin-win-cpu-x64.zip", "browser_download_url": "https://example.com/cpu.zip"}
              ]}
            ]
        """.trimIndent()
        assertEquals("https://example.com/cpu.zip", AssistantModel.pickWindowsAsset(json))
    }

    @Test
    fun noWindowsAssetMeansNull() {
        val json = """[{"assets": [{"name": "llama-bin-win-cuda-x64.zip", "browser_download_url": "https://example.com/cuda.zip"}]}]"""
        assertNull(AssistantModel.pickWindowsAsset(json))
        assertNull(AssistantModel.pickWindowsAsset("not json"))
    }

    @Test
    fun parsesChatCompletion() {
        val json = """{"choices":[{"message":{"role":"assistant","content":"  Проверьте DNS.  "}}]}"""
        assertEquals("Проверьте DNS.", AssistantModel.parseChatCompletion(json))
    }

    @Test
    fun chatCompletionTruncatesAndRejectsBroken() {
        val long = "x".repeat(5000)
        val json = """{"choices":[{"message":{"content":"$long"}}]}"""
        assertEquals(4000, AssistantModel.parseChatCompletion(json)?.length)
        assertNull(AssistantModel.parseChatCompletion("""{"choices":[]}"""))
        assertNull(AssistantModel.parseChatCompletion("""{"choices":[{"message":{"content":"   "}}]}"""))
        assertNull(AssistantModel.parseChatCompletion("<html>"))
    }
}
