package xbar.desktop.cli

import xbar.desktop.data.Paths
import xbar.desktop.data.Profile
import xbar.desktop.data.Profiles
import xbar.desktop.data.Settings
import xbar.desktop.model.Provider
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server
import xbar.desktop.platform.FakePlatform
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platforms
import java.io.ByteArrayOutputStream
import java.io.PrintStream

internal data class CliRun(val code: Int, val out: String, val err: String)

internal fun runCli(args: List<String>): CliRun {
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    val cli = XbarCli(PrintStream(out, true, "UTF-8"), PrintStream(err, true, "UTF-8"))
    val code = cli.run(args)
    return CliRun(code, out.toString(Charsets.UTF_8), err.toString(Charsets.UTF_8))
}

/** FakePlatform с временным dataDir; тесты обязаны вызвать resetForTests в @AfterEach. */
internal fun linuxPlatform(): FakePlatform {
    val platform = FakePlatform(os = OsFamily.LINUX)
    Platforms.overrideForTests(platform)
    Paths.ensureDirs()
    return platform
}

internal fun sampleProfile(useTun: Boolean = false, systemProxy: Boolean = false): Profile {
    val provider = Provider(id = "p1", title = "BAR-COM")
    val server = Server(
        name = "Node",
        group = "G",
        providerId = "p1",
        protocol = Protocol.VLESS,
        address = "example.com",
        port = 443,
        uuid = "secret-uuid",
    )
    return Profile(
        providers = listOf(provider),
        servers = listOf(server),
        selectedProvider = "p1",
        settings = Settings(useTun = useTun, systemProxy = systemProxy),
    )
}

internal fun saveProfile(profile: Profile) = Profiles.save(profile, Paths.settingsFile)
