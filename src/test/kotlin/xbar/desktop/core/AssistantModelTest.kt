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
import kotlinx.serialization.json.jsonPrimitive

class AssistantModelTest {
    @TempDir
    lateinit var temp: Path

    private val savedRoot = AssistantModel.root

    @AfterEach
    fun restore() {
        AssistantModel.root = savedRoot
    }

    @Test
    fun catalogHasEightGgufModels() {
        assertEquals(
            listOf("0.5b", "0.5b-coder", "1.5b", "1.5b-coder", "3b", "3b-coder", "7b", "7b-coder"),
            AssistantModel.models.map { it.id },
        )
        AssistantModel.models.forEach { model ->
            assertTrue(model.file.endsWith(".gguf"), model.file)
            assertTrue(model.approxBytes > 0L)
            assertTrue(model.repo.isNotBlank(), model.id)
            assertTrue(model.note.isNotBlank(), model.id)
        }
        assertEquals(listOf("1.5b", "1.5b-coder", "3b", "7b"), AssistantModel.models.filter { it.recommended }.map { it.id })
        assertEquals("0.5b", AssistantModel.model("unknown").id)
    }

    @Test
    fun modelUrlsUseCorrectHuggingFaceRepos() {
        assertEquals(
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            AssistantModel.modelUrl(AssistantModel.model("0.5b")),
        )
        assertEquals(
            "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
            AssistantModel.modelUrl(AssistantModel.model("1.5b-coder")),
        )
        assertEquals(
            "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf",
            AssistantModel.modelUrl(AssistantModel.model("7b")),
        )
        assertEquals(
            "https://huggingface.co/bartowski/Qwen2.5-Coder-7B-Instruct-GGUF/resolve/main/Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf",
            AssistantModel.modelUrl(AssistantModel.model("7b-coder")),
        )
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
    fun systemPromptNamesPlatformInsteadOfWindows() {
        val prompt = AssistantModel.systemPrompt("DNS не отвечает", osLabel = "Linux")
        assertTrue(prompt.contains("X-BAR на Linux"), prompt)
        assertFalse(prompt.contains("на Windows"), prompt)
        assertTrue(prompt.contains("DNS не отвечает"), prompt)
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
        assertEquals(5000, AssistantModel.parseChatCompletion(json)?.length)
        assertNull(AssistantModel.parseChatCompletion("""{"choices":[]}"""))
        assertNull(AssistantModel.parseChatCompletion("""{"choices":[{"message":{"content":"   "}}]}"""))
        assertNull(AssistantModel.parseChatCompletion("<html>"))
    }

    @Test
    fun resolveInferenceThreadsCapsToHalfCores() {
        assertEquals(4, AssistantModel.resolveInferenceThreads(8, 8))
        assertEquals(2, AssistantModel.resolveInferenceThreads(8, 2))
        assertEquals(1, AssistantModel.resolveInferenceThreads(1, 8))
        assertEquals(1, AssistantModel.resolveInferenceThreads(2, 8))
        assertTrue(AssistantModel.resolveInferenceThreads(0, 8) >= 1)
        assertTrue(AssistantModel.resolveInferenceThreads(-4, 8) >= 1)
        assertTrue(AssistantModel.resolveInferenceThreads(8, -2) >= 1)
        assertTrue(AssistantModel.resolveInferenceThreads(8, 0) >= 1)
    }

    @Test
    fun chatRequestCarriesMaxTokens() {
        assertEquals(
            "768",
            AssistantModel.buildChatRequest("system", "question", 768).getValue("max_tokens").jsonPrimitive.content,
        )
        assertEquals(
            "512",
            AssistantModel.buildChatRequest("system", "question").getValue("max_tokens").jsonPrimitive.content,
        )
    }

    @Test
    fun systemPromptKeepsLongContextUntruncated() {
        val context = "c".repeat(5000)
        val prompt = AssistantModel.systemPrompt(context, osLabel = "Linux")
        assertTrue(prompt.endsWith(context))
    }

    @Test
    fun serverCommandHasLargeContextAndThreadCap() {
        val cores = Runtime.getRuntime().availableProcessors()
        val command = AssistantModel.serverCommand(Path.of("llama-server"), Path.of("model.gguf"), 18081)
        assertEquals("8192", command[command.indexOf("-c") + 1])
        val t = command.indexOf("-t")
        assertTrue(t >= 0, "no -t in command")
        val threads = command[t + 1].toInt()
        assertTrue(threads >= 1, "threads=" + threads)
        assertTrue(threads <= maxOf(1, cores / 2), "threads=" + threads)
    }

    @Test
    fun logTailReadsEndOfFileAndHandlesMissing() {
        AssistantModel.root = temp
        // Файла журнала нет — пустая строка.
        assertEquals("", AssistantModel.logTail())
        val log = temp.resolve("llama-server.log")
        Files.writeString(log, "abcdefghij")
        assertEquals("abcdefghij", AssistantModel.logTail())
        // maxChars меньше длины — возвращается именно конец файла.
        assertEquals("fghij", AssistantModel.logTail(5))
        Files.writeString(log, "")
        assertEquals("", AssistantModel.logTail())
    }
}
