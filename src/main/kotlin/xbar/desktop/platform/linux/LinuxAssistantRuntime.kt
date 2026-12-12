package xbar.desktop.platform.linux

import xbar.desktop.platform.ArchiveKind
import xbar.desktop.platform.AssistantRuntime

/** Сборка llama.cpp для Linux (data-model.md, AssistantRuntime): bin-ubuntu-x64.tar.gz + llama-server. */
class LinuxAssistantRuntime {
    fun runtime(): AssistantRuntime =
        AssistantRuntime(Regex("bin-ubuntu-x64\\.tar\\.gz$"), "llama-server", ArchiveKind.TAR_GZ)
}
