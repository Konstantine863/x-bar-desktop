package xbar.desktop.platform.linux

import java.awt.Window
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import xbar.desktop.data.AppLog
import xbar.desktop.platform.Arch
import xbar.desktop.platform.AssistantRuntime
import xbar.desktop.platform.CommandRunner
import xbar.desktop.platform.InstallKind
import xbar.desktop.platform.InstalledApp
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.OperationResult
import xbar.desktop.platform.Platform
import xbar.desktop.platform.ProcessCommandRunner
import xbar.desktop.platform.ProxyResult
import xbar.desktop.platform.ReleaseAsset
import xbar.desktop.platform.TunAccess
import xbar.desktop.platform.TunRequestResult
import xbar.desktop.platform.UpdateLaunchResult

/**
 * Linux-реализация Platform (FR-030). Здесь только выбор ветки и проверка архитектуры/ядра;
 * TUN, системный прокси, автозапуск, HWID и установка обновлений делегируются классам рядом
 * (LinuxTunAccess, LinuxSystemProxy и т.д.), чтобы их можно было заполнять независимо.
 */
class LinuxPlatform(
    val paths: LinuxPaths = LinuxPaths(),
    private val runner: CommandRunner = ProcessCommandRunner,
    override val arch: Arch = detectArch(),
) : Platform {

    override val os: OsFamily = OsFamily.LINUX
    override val osLabel: String = "Linux"

    override val dataDir: Path = paths.dataDir
    override val appRoot: Path = paths.appRoot
    override val coreExecutable: Path = paths.coreExecutable

    override val installKind: InstallKind by lazy {
        // Сравниваем пути, а не строки: на Linux /opt/x-bar, на тестовой машине путь
        // приводится к тому же абсолютному виду, и ветка deb проверяема.
        val root = paths.appRoot.toAbsolutePath().normalize()
        val debRoot = Path.of("/opt/x-bar").toAbsolutePath().normalize()
        val deb = root == debRoot &&
            runner.run(listOf("dpkg-query", "-W", "x-bar")).code == 0
        if (deb) InstallKind.LINUX_DEB else InstallKind.PORTABLE
    }

    private val tun = LinuxTunAccess(
        paths,
        runner,
        privilegeCheck = LinuxPrivilegeCheck { LinuxPrivilegeTools.missingReason() },
    )
    private val proxy = LinuxSystemProxy(paths, runner)
    private val autostart = LinuxAutostart(paths)
    private val uriScheme = LinuxUriScheme(paths, runner)
    private val hwidStore = LinuxHwid()
    private val releaseAssets = LinuxReleaseAssets()
    private val assistant = LinuxAssistantRuntime()
    private val updateInstaller = LinuxUpdateInstaller(paths, runner, pkexecMissing = LinuxPrivilegeTools::pkexecMissing)

    /**
     * Причина, по которой ядро на этой машине не запустится (FR-030): не та архитектура,
     * файла нет или он не исполняемый. null — можно запускать.
     */
    internal val coreError: String? by lazy {
        AppLog.i(TAG, "Каталог ядра: " + paths.coreDir)
        val error = when {
            arch != Arch.X64 ->
                "Архитектура " + arch.name + " не поддерживается: нужна x86_64"
            !Files.isRegularFile(coreExecutable) ->
                "Ядро не найдено: " + coreExecutable
            !Files.isExecutable(coreExecutable) ->
                "Ядро не исполняемое: " + coreExecutable
            else -> null
        }
        if (error != null) AppLog.w(TAG, error)
        error
    }

    override fun isElevated(): Boolean =
        ProcessHandle.current().info().user().orElse("") == "root"

    override fun tunAccess(): TunAccess {
        val error = coreError
        return if (error != null) TunAccess.Unsupported(error) else tun.status()
    }

    override fun requestTunAccess(connectTo: String?): TunRequestResult = tun.request(connectTo)

    override fun restartElevated(connectTo: String?) = tun.restart(connectTo)

    override val systemProxySupported: Boolean get() = proxy.supported

    override fun setSystemProxy(enabled: Boolean, host: String, port: Int): ProxyResult {
        // Прокси на закрытый порт ломает выход в сеть: сначала проверяем, что inbound слушает.
        if (enabled && !waitForPort(host, port)) {
            val message = "Системный прокси не включён: " + host + ":" + port + " не слушает"
            AppLog.w(TAG, message)
            return ProxyResult(false, proxy.supported, message)
        }
        return proxy.apply(enabled, host, port)
    }

    /**
     * Ядро поднимает inbound не мгновенно; одна проба 500 мс слишком рано и молча
     * оставила бы прокси выключенным. Ждём до 2 с, проверяя соединение каждые 200 мс.
     */
    private fun waitForPort(host: String, port: Int): Boolean =
        waitUntilListening(host, port, probe = ::isPortListening)

    private fun isPortListening(host: String, port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(host, port), PORT_CHECK_TIMEOUT_MS) }
    }.isSuccess

    override fun autostartEnabled(): Boolean = autostart.enabled()

    override fun setAutostart(enabled: Boolean): OperationResult = autostart.set(enabled)

    override fun registerUriScheme(): OperationResult = uriScheme.register()

    override fun applyTitleBar(window: Window, dark: Boolean): Boolean = false

    override fun traySupported(): Boolean =
        runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false)

    override fun hwid(): String = hwidStore.read()

    override fun installedApps(selected: Set<String>): List<InstalledApp> = emptyList()

    override fun chooseUpdateAsset(assets: List<ReleaseAsset>): ReleaseAsset? =
        releaseAssets.choose(installKind, assets)

    override fun installUpdate(file: Path, version: String, exePath: Path?): UpdateLaunchResult =
        updateInstaller.install(file, version, exePath)

    override fun assistantRuntime(): AssistantRuntime = assistant.runtime()

    companion object {
        private const val TAG = "PlatformLinux"
        private const val PORT_CHECK_TIMEOUT_MS = 500

        internal fun detectArch(raw: String = System.getProperty("os.arch").orEmpty()): Arch =
            when (raw.lowercase()) {
                "x86_64", "amd64", "x64" -> Arch.X64
                "aarch64", "arm64" -> Arch.ARM64
                else -> Arch.OTHER
            }
    }
}

/**
 * Ожидание слушающего порта с тестовым швом: без него отказ при закрытом порте
 * в тесте занимал бы столько же, сколько реальный запуск ядра.
 */
internal fun waitUntilListening(
    host: String,
    port: Int,
    attempts: Int = 10,
    delayMs: Long = 200,
    probe: (String, Int) -> Boolean,
    sleep: (Long) -> Unit = { Thread.sleep(it) },
): Boolean {
    repeat(attempts) { index ->
        if (probe(host, port)) return true
        if (index < attempts - 1) sleep(delayMs)
    }
    return false
}
