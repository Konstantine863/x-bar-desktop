package xbar.desktop.core

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** T065: tar.gz распаковывается системным tar, небезопасные пути отбрасываются. */
class AssistantExtractTest {
    @TempDir
    lateinit var temp: Path

    private val savedRoot = AssistantModel.root

    @AfterEach
    fun restore() {
        AssistantModel.root = savedRoot
    }

    @Test
    fun rejectsPathTraversalAndAbsoluteEntries() {
        AssistantModel.validateTarEntries(listOf("nested/llama-server", "./bin/libggml.so"))
        listOf("../evil", "nested/../../evil", "/etc/passwd", "..\\evil", "C:/evil").forEach { unsafe ->
            val error = assertFailsWith<IOException>(unsafe) {
                AssistantModel.validateTarEntries(listOf(unsafe))
            }
            assertTrue(error.message!!.contains("небезопасный путь"), error.message)
        }
    }

    @Test
    fun extractsArchiveAndFindsServerBinary() {
        val src = temp.resolve("src")
        Files.createDirectories(src.resolve("build").resolve("bin"))
        Files.writeString(src.resolve("build").resolve("bin").resolve("llama-server"), "#!/bin/sh\n")
        val archive = tar(src, "build")

        AssistantModel.root = temp.resolve("root")
        val into = AssistantModel.root.resolve("bin")
        AssistantModel.extractTarGz(archive, into)

        val exe = AssistantModel.findServerBinary("llama-server")
        assertEquals(into.resolve("build").resolve("bin").resolve("llama-server"), exe)
        assertTrue(Files.isRegularFile(exe))
        assertTrue(Files.size(exe) > 0L)
    }

    @Test
    fun archiveWithoutServerBinaryMeansNull() {
        val src = temp.resolve("plain")
        Files.createDirectories(src.resolve("build"))
        Files.writeString(src.resolve("build").resolve("README.md"), "no binary")
        val archive = tar(src, "build")

        AssistantModel.root = temp.resolve("plain-root")
        AssistantModel.extractTarGz(archive, AssistantModel.root.resolve("bin"))

        assertNull(AssistantModel.findServerBinary("llama-server"))
    }

    /** Собирает tar.gz из готового каталога dir относительно src. */
    private fun tar(src: Path, dir: String): Path {
        val archive = src.resolve("llama.tar.gz")
        val process = ProcessBuilder("tar", "-czf", archive.toString(), "-C", src.toString(), dir)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()
        assertEquals(0, process.waitFor(), "tar не смог собрать архив")
        return archive
    }
}
