package xbar.desktop.core

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import xbar.desktop.platform.linux.LinuxAssistantRuntime
import xbar.desktop.platform.windows.WindowsPlatform
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** T064: ассет llama.cpp выбирается по платформенному AssistantRuntime, а не по «Windows». */
class AssistantAssetTest {
    private val savedRuntime = AssistantModel.runtimeOverride

    @AfterEach
    fun restore() {
        AssistantModel.runtimeOverride = savedRuntime
    }

    private val releases = """
        [
          {"tag_name": "v1.1.1", "assets": []},
          {"tag_name": "b13171", "assets": [
            {"name": "llama-b13171-bin-win-cuda-12.4-x64.zip", "browser_download_url": "https://example.com/cuda.zip"},
            {"name": "llama-b13171-bin-win-cpu-x64.zip", "browser_download_url": "https://example.com/cpu.zip"},
            {"name": "llama-b13171-bin-ubuntu-x64.tar.gz", "browser_download_url": "https://example.com/ubuntu.tar.gz"}
          ]}
        ]
    """.trimIndent()

    @Test
    fun windowsRuntimePicksWindowsCpuAsset() {
        val windows = WindowsPlatform().assistantRuntime()
        AssistantModel.runtimeOverride = windows
        assertEquals("https://example.com/cpu.zip", AssistantModel.pickAsset(releases, windows))
    }

    @Test
    fun linuxRuntimePicksUbuntuAsset() {
        val linux = LinuxAssistantRuntime().runtime()
        AssistantModel.runtimeOverride = linux
        assertEquals("https://example.com/ubuntu.tar.gz", AssistantModel.pickAsset(releases, linux))
    }

    @Test
    fun missingAssetMeansNull() {
        val linux = LinuxAssistantRuntime().runtime()
        val windowsOnly = """[{"assets": [{"name": "llama-bin-win-cpu-x64.zip", "browser_download_url": "https://example.com/cpu.zip"}]}]"""
        assertNull(AssistantModel.pickAsset(windowsOnly, linux))
        assertNull(AssistantModel.pickAsset("not json", linux))
    }
}
