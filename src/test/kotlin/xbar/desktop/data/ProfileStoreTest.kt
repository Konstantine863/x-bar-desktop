package xbar.desktop.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.model.Protocol
import xbar.desktop.model.Server

class ProfileStoreTest {

    private fun tempFile(): Path = Files.createTempFile("xbar-settings", ".json").also { Files.deleteIfExists(it) }

    @Test
    fun missingFileGivesDefaults() {
        val file = tempFile()
        val profile = Profiles.load(file)
        assertEquals(1, profile.version)
        assertEquals(10808, profile.settings.socksPort)
        assertEquals("Фиолетовый", profile.settings.theme)
        assertTrue(profile.providers.isEmpty())
        assertTrue(profile.servers.isEmpty())
        assertTrue(profile.settings.closeToTray)
    }

    @Test
    fun closeToTraySettingIsSaved() {
        val file = tempFile()
        Profiles.save(Profiles.load(file).copy(settings = Settings(closeToTray = false)), file)
        assertFalse(Profiles.load(file).settings.closeToTray)
    }

    @Test
    fun roundTripKeepsProvidersServersAndSelection() {
        val file = tempFile()
        val server = Server(id = "s1", name = "Узел", group = "Группа", providerId = "p1", protocol = Protocol.VLESS, address = "example.org", port = 443)
        val profile = Profiles.load(file).copy(
            selectedProvider = "p1",
            lastServerId = "s1",
            servers = listOf(server),
        )
        Profiles.save(profile, file)
        val back = Profiles.load(file)
        assertEquals("p1", back.selectedProvider)
        assertEquals("s1", back.lastServerId)
        assertEquals(1, back.servers.size)
        assertEquals("example.org", back.servers[0].address)
        assertEquals(Protocol.VLESS, back.servers[0].protocol)
    }

    @Test
    fun outOfRangeValuesAreSanitized() {
        val file = tempFile()
        Profiles.save(Profiles.load(file).copy(settings = Settings(socksPort = 70000, muxTcp = 9000, pingTimeout = 1, fontScale = 3.0f)), file)
        val back = Profiles.load(file).settings
        assertEquals(65535, back.socksPort)
        assertEquals(1024, back.muxTcp)
        assertEquals(5, back.pingTimeout)
        assertEquals(1.35f, back.fontScale)
    }

    @Test
    fun assistantModelIsValidated() {
        val file = tempFile()
        Profiles.save(Profiles.load(file).copy(settings = Settings(assistantModel = "99b")), file)
        assertEquals("0.5b", Profiles.load(file).settings.assistantModel)
        Profiles.save(Profiles.load(file).copy(settings = Settings(assistantModel = "7b")), file)
        assertEquals("7b", Profiles.load(file).settings.assistantModel)
        Profiles.save(Profiles.load(file).copy(settings = Settings(assistantModel = "1.5b-coder")), file)
        assertEquals("1.5b-coder", Profiles.load(file).settings.assistantModel)
    }

    @Test
    fun legacyAndroidRepoUrlMovesToDesktopRepo() {
        val file = tempFile()
        Files.writeString(file, """{"version":1,"settings":{"repo_url":"${Settings.LEGACY_REPO_URL}"},"providers":[],"servers":[]}""")
        assertEquals(Settings.DEFAULT_REPO_URL, Profiles.load(file).settings.repoUrl)
        Profiles.save(Profiles.load(file).copy(settings = Settings(repoUrl = "https://example.org/releases")), file)
        assertEquals("https://example.org/releases", Profiles.load(file).settings.repoUrl)
    }

    @Test
    fun oldProfileWithoutExplicitFlagKeepsCollapseButNotExplicit() {
        val file = tempFile()
        Files.writeString(file, """{"version":1,"settings":{"collapse_providers":true},"providers":[],"servers":[]}""")
        val settings = Profiles.load(file).settings
        assertTrue(settings.collapseProviders)
        assertFalse(settings.collapseProvidersExplicit)
    }

    @Test
    fun legacySortPingAndPerAppChoicesBecomeExplicit() {
        val file = tempFile()
        Files.writeString(
            file,
            """{"version":1,"settings":{"sort_type":"ping","ping_result":"icon","per_app_mode":"on","per_app_list":["chrome"]},"providers":[],"servers":[]}""",
        )
        val settings = Profiles.load(file).settings
        assertEquals("ping", settings.sortType)
        assertTrue(settings.sortTypeExplicit)
        assertEquals("icon", settings.pingResult)
        assertTrue(settings.pingResultExplicit)
        assertEquals(listOf("chrome"), settings.perAppVpnList)
        assertEquals(emptyList<String>(), settings.perAppDirectList)
        assertTrue(settings.perAppChosen)
        assertFalse(settings.pingMethodExplicit)
    }

    @Test
    fun legacyPerAppModeMigratesIntoTwoLists() {
        val bypass = tempFile()
        Files.writeString(
            bypass,
            """{"version":1,"settings":{"per_app_mode":"bypass","per_app_list":["firefox"]},"providers":[],"servers":[]}""",
        )
        val directSettings = Profiles.load(bypass).settings
        assertEquals(emptyList<String>(), directSettings.perAppVpnList)
        assertEquals(listOf("firefox"), directSettings.perAppDirectList)
        assertTrue(directSettings.perAppChosen)

        val inverted = tempFile()
        Files.writeString(
            inverted,
            """{"version":1,"settings":{"per_app_mode":"bypass","per_app_invert":true,"per_app_list":["firefox"]},"providers":[],"servers":[]}""",
        )
        val vpnSettings = Profiles.load(inverted).settings
        assertEquals(listOf("firefox"), vpnSettings.perAppVpnList)
        assertEquals(emptyList<String>(), vpnSettings.perAppDirectList)
    }

    @Test
    fun defaultValuesDoNotBecomeExplicitChoices() {
        val file = tempFile()
        Files.writeString(file, """{"version":1,"settings":{},"providers":[],"servers":[]}""")
        val settings = Profiles.load(file).settings
        assertFalse(settings.sortTypeExplicit)
        assertFalse(settings.pingResultExplicit)
        assertFalse(settings.pingMethodExplicit)
        assertFalse(settings.perAppChosen)
    }

    @Test
    fun brokenFileFallsBackToDefaultsAndIsKeptAside() {
        val file = tempFile()
        Files.writeString(file, "{ not json")
        val profile = Profiles.load(file)
        assertEquals(10808, profile.settings.socksPort)
        assertTrue(Files.exists(file.resolveSibling("settings.broken.json")) || !Files.exists(file))
    }

    @Test
    fun saveMergingKeepsUnknownKeys() {
        val file = tempFile()
        Files.writeString(file, """{"version":1,"future_root":"x","settings":{"future_key":"keep"},"providers":[],"servers":[]}""")
        Profiles.saveMerging(Profiles.load(file), file)
        val text = Files.readString(file)
        assertTrue(text.contains("future_key"))
        assertTrue(text.contains("future_root"))
    }

    @Test
    fun devShowModelProcessDefaultsToFalseAndRoundTrips() {
        val file = tempFile()
        assertFalse(Profiles.load(file).settings.devShowModelProcess)
        Profiles.save(Profiles.load(file).copy(settings = Settings(devShowModelProcess = true)), file)
        assertTrue(Profiles.load(file).settings.devShowModelProcess)
    }

    @Test
    fun oldProfileWithoutDevShowModelProcessGetsFalse() {
        val file = tempFile()
        Files.writeString(file, """{"version":1,"settings":{"dev_mode":true},"providers":[],"servers":[]}""")
        assertFalse(Profiles.load(file).settings.devShowModelProcess)
    }
}
