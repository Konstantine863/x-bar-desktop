package xbar.desktop.platform

import java.awt.Window
import java.nio.file.Path
import xbar.desktop.platform.linux.LinuxPlatform
import xbar.desktop.platform.windows.WindowsPlatform

/** Выбор реализации Platform по os.name один раз; в тестах подменяется overrideForTests. */
object Platforms {
    @Volatile
    private var override: Platform? = null

    private val detected: Platform by lazy { detect() }

    val current: Platform get() = override ?: detected

    fun overrideForTests(platform: Platform) {
        override = platform
    }

    fun resetForTests() {
        override = null
    }

    internal fun osFamily(name: String): OsFamily = when {
        name.contains("win", ignoreCase = true) -> OsFamily.WINDOWS
        name.contains("linux", ignoreCase = true) -> OsFamily.LINUX
        else -> OsFamily.UNSUPPORTED
    }

    private fun detect(): Platform = when (osFamily(System.getProperty("os.name").orEmpty())) {
        OsFamily.WINDOWS -> WindowsPlatform()
        OsFamily.LINUX -> LinuxPlatform()
        OsFamily.UNSUPPORTED -> UnsupportedPlatform()
    }
}

/** Неизвестная ОС: приложение стартует без падения, но ничего платформенного не умеет. */
private class UnsupportedPlatform : Platform {
    private val home: Path = Path.of(System.getProperty("user.home"))

    override val os: OsFamily = OsFamily.UNSUPPORTED
    override val arch: Arch = Arch.OTHER
    override val osLabel: String = System.getProperty("os.name").orEmpty()
    override val dataDir: Path = home.resolve(".x-bar")
    override val appRoot: Path = Path.of("").toAbsolutePath()
    override val coreExecutable: Path = appRoot.resolve("core").resolve("xray")
    override val installKind: InstallKind = InstallKind.PORTABLE

    override fun isElevated(): Boolean = false
    override fun tunAccess(): TunAccess = TunAccess.Unsupported("ОС не поддерживается")
    override fun requestTunAccess(connectTo: String?): TunRequestResult =
        TunRequestResult(TunRequestResult.Outcome.FAILED, "ОС не поддерживается")

    override fun restartElevated(connectTo: String?) = Unit

    override val systemProxySupported: Boolean = false
    override fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult =
        ProxyResult(false, false, "ОС не поддерживается")

    override fun autostartEnabled(): Boolean = false
    override fun setAutostart(enabled: Boolean): OperationResult =
        OperationResult(false, "ОС не поддерживается")

    override fun applyTitleBar(window: Window, dark: Boolean): Boolean = false
    override fun traySupported(): Boolean = false
    override fun hwid(): String = ""
    override fun installedApps(selected: Set<String>): List<InstalledApp> = emptyList()
    override fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset? = null
    override fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult =
        UpdateLaunchResult(false, "ОС не поддерживается")
    override fun assistantRuntime(): AssistantRuntime =
        AssistantRuntime(Regex("^$"), "", ArchiveKind.ZIP)
}
