package xbar.desktop.platform

import java.awt.Window
import java.nio.file.Files
import java.nio.file.Path

/**
 * Platform для тестов: ничего не делает с ОС, все ответы задаются полями.
 * Пути — во временных каталогах, чтобы журнал и профиль не трогали настоящий %APPDATA%.
 */
class FakePlatform(
    override val os: OsFamily = OsFamily.LINUX,
    override val arch: Arch = Arch.X64,
    override val osLabel: String = "Linux",
    override val dataDir: Path = Files.createTempDirectory("xbar-fake"),
    override val appRoot: Path = Files.createTempDirectory("xbar-app"),
    override val coreExecutable: Path = appRoot.resolve("core").resolve("xray"),
    override val installKind: InstallKind = InstallKind.PORTABLE,
) : Platform {

    var elevated: Boolean = false
    var tun: TunAccess = TunAccess.Granted
    var requestResult: TunRequestResult = TunRequestResult(TunRequestResult.Outcome.GRANTED)
    var proxyResult: ProxyResult = ProxyResult(true, true)
    var proxySupported: Boolean = true
    var autostart: Boolean = false
    var autostartResult: OperationResult = OperationResult(true)
    var tray: Boolean = false
    var hwidValue: String = "test-hwid"
    var apps: List<InstalledApp> = emptyList()
    var installResult: UpdateLaunchResult = UpdateLaunchResult(true)
    var runtime: AssistantRuntime = AssistantRuntime(Regex("x"), "llama-server", ArchiveKind.ZIP)

    val proxyCalls = mutableListOf<Triple<Boolean, String, Int>>()
    var requestTunCalls: Int = 0
    var restartCalls: Int = 0
    var titleBarCalls: Int = 0

    override fun isElevated(): Boolean = elevated

    override fun tunAccess(): TunAccess = tun

    override fun requestTunAccess(connectTo: String?): TunRequestResult {
        requestTunCalls++
        return requestResult
    }

    override fun restartElevated(connectTo: String?) {
        restartCalls++
    }

    override val systemProxySupported: Boolean get() = proxySupported

    override fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult {
        proxyCalls += Triple(enabled, host, port)
        return proxyResult
    }

    override fun autostartEnabled(): Boolean = autostart

    override fun setAutostart(enabled: Boolean): OperationResult {
        if (autostartResult.ok) autostart = enabled
        return autostartResult
    }

    override fun applyTitleBar(window: Window, dark: Boolean): Boolean {
        titleBarCalls++
        return true
    }

    override fun traySupported(): Boolean = tray

    override fun hwid(): String = hwidValue

    override fun installedApps(selected: Set<String>): List<InstalledApp> = apps

    override fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset? = assets.firstOrNull()

    override fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult = installResult

    override fun assistantRuntime(): AssistantRuntime = runtime
}
