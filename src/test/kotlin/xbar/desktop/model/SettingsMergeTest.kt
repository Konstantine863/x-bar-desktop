package xbar.desktop.model

import xbar.desktop.data.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Приоритет «выбор пользователя > параметр подписки > умолчание» — как SettingsMerge на Android. */
class SettingsMergeTest {

    private fun provider(vararg params: Pair<String, String>, interval: Int = 0, features: Map<String, Boolean> = emptyMap()) =
        Provider(params = params.toMap(), updateIntervalMinutes = interval, features = features)

    @Test
    fun userSortWinsOverSubscription() {
        assertEquals("without", SettingsMerge.sortType("without", "alphabet"))
        assertEquals("ping", SettingsMerge.sortType("ping", "alphabet"))
    }

    @Test
    fun subscriptionSortAppliesWithoutUserChoice() {
        assertEquals("alphabet", SettingsMerge.sortType(null, "Alphabet"))
        assertEquals("ping", SettingsMerge.sortType(null, "ping"))
        assertEquals("without", SettingsMerge.sortType(null, "without"))
        assertNull(SettingsMerge.subscriptionSort("without"))
    }

    @Test
    fun pingTypeMappingMatchesAndroid() {
        assertEquals("tcp", SettingsMerge.subscriptionPingMethod("direct"))
        assertEquals("tcp", SettingsMerge.subscriptionPingMethod("TCP"))
        assertEquals("icmp", SettingsMerge.subscriptionPingMethod("icmp"))
        assertEquals("tunnel", SettingsMerge.subscriptionPingMethod("tunnel"))
        assertEquals("proxy-get", SettingsMerge.subscriptionPingMethod("get"))
        assertEquals("proxy-head", SettingsMerge.subscriptionPingMethod("proxy"))
        assertEquals("proxy-head", SettingsMerge.subscriptionPingMethod("head"))
        assertNull(SettingsMerge.subscriptionPingMethod("nonsense"))
        assertEquals("icmp", SettingsMerge.pingMethod(null, "icmp", "proxy-head"))
        assertEquals("proxy-head", SettingsMerge.pingMethod("proxy-head", "icmp", "proxy-head"))
    }

    @Test
    fun pingResultSubscriptionAppliesWithoutUserChoice() {
        assertEquals("icon", SettingsMerge.pingResult(null, "icon", "time"))
        assertEquals("time", SettingsMerge.pingResult("time", "icon", "time"))
        assertEquals("time", SettingsMerge.pingResult(null, null, "time"))
    }

    @Test
    fun autoUpdateNeedsPositiveIntervalAndEnabledFeature() {
        assertFalse(SettingsMerge.providerAutoUpdates(provider()))
        assertTrue(SettingsMerge.providerAutoUpdates(provider(interval = 30)))
        assertFalse(
            SettingsMerge.providerAutoUpdates(
                provider(interval = 30, features = mapOf(Features.AUTO_UPDATE to false)),
            ),
        )
        assertTrue(
            SettingsMerge.providerAutoUpdates(
                provider(interval = 30, features = mapOf(Features.AUTO_UPDATE to true)),
            ),
        )
    }

    @Test
    fun userAutoUpdateMinutesWinOverSubscription() {
        assertEquals(15, SettingsMerge.autoUpdateMinutes(15, 30))
        assertEquals(30, SettingsMerge.autoUpdateMinutes(0, 30))
        assertEquals(0, SettingsMerge.autoUpdateMinutes(0, 0))
    }

    @Test
    fun perAppPlanFromSubscription() {
        val plan = SettingsMerge.perAppFromSubscription(
            provider(
                Managed.PER_APP_MODE to "on",
                Managed.PER_APP_LIST to "chrome, telegram; chrome",
            ),
        )
        assertEquals("on", plan?.mode)
        assertEquals(listOf("chrome", "telegram"), plan?.list)
        assertEquals(false, plan?.invert)
    }

    @Test
    fun perAppBypassAndInvert() {
        val plan = SettingsMerge.perAppFromSubscription(
            provider(
                Managed.PER_APP_MODE to "bypass",
                Managed.PER_APP_LIST to "firefox",
                Managed.PER_APP_BYPASS to "1",
            ),
        )
        assertEquals("bypass", plan?.mode)
        assertEquals(true, plan?.invert)
    }

    @Test
    fun perAppMissingOrDisabledGivesNull() {
        assertNull(SettingsMerge.perAppFromSubscription(provider()))
        assertNull(SettingsMerge.perAppFromSubscription(provider(Managed.PER_APP_MODE to "on")))
        assertNull(
            SettingsMerge.perAppFromSubscription(
                provider(Managed.PER_APP_MODE to "on", Managed.PER_APP_LIST to "chrome")
                    .copy(disabledParams = listOf(Managed.PER_APP_MODE)),
            ),
        )
        assertNull(SettingsMerge.perAppFromSubscription(provider(Managed.PER_APP_MODE to "weird", Managed.PER_APP_LIST to "chrome")))
    }


    @Test
    fun applySubscriptionSettingsWritesTransmittedKeys() {
        val provider = provider(
            Managed.SUBSCRIPTIONS_SORT_TYPE to "alphabet",
            Managed.PING_TYPE to "icmp",
            Managed.PING_RESULT to "icon",
            Managed.SUBSCRIPTIONS_COLLAPSE to "0",
            Managed.SUBSCRIPTION_PING_ON_OPEN to "1",
            Managed.PER_APP_MODE to "on",
            Managed.PER_APP_LIST to "chrome, telegram",
            Managed.PER_APP_BYPASS to "1",
            interval = 30,
        )
        val next = SettingsMerge.applySubscriptionSettings(Settings(), provider)
        assertEquals("alphabet", next.sortType)
        assertTrue(next.sortTypeExplicit)
        assertEquals("icmp", next.pingMethod)
        assertTrue(next.pingMethodExplicit)
        assertEquals("icon", next.pingResult)
        assertTrue(next.pingResultExplicit)
        assertFalse(next.collapseProviders)
        assertTrue(next.collapseProvidersExplicit)
        assertTrue(next.pingOnOpen)
        assertEquals("on", next.perAppMode)
        assertEquals(listOf("chrome", "telegram"), next.perAppList)
        assertTrue(next.perAppInvert)
        assertTrue(next.perAppChosen)
        assertEquals(30, next.autoUpdateMinutes)
    }

    @Test
    fun applySubscriptionSettingsKeepsLastValueWhenKeyDisappears() {
        val stored = Settings(
            sortType = "ping",
            sortTypeExplicit = true,
            pingMethod = "tcp",
            pingMethodExplicit = true,
            autoUpdateMinutes = 60,
        )
        assertEquals(stored, SettingsMerge.applySubscriptionSettings(stored, provider()))
    }

    @Test
    fun applySubscriptionAcceptsWithoutAndSkipsDisabledKeys() {
        val next = SettingsMerge.applySubscriptionSettings(
            Settings(),
            provider(
                Managed.SUBSCRIPTIONS_SORT_TYPE to "without",
                Managed.PING_RESULT to "icon",
            ).copy(disabledParams = listOf(Managed.PING_RESULT)),
        )
        assertEquals("without", next.sortType)
        assertTrue(next.sortTypeExplicit)
        assertEquals("time", next.pingResult)
        assertFalse(next.pingResultExplicit)
    }

    @Test
    fun splitCsvTrimsAndDedups() {
        assertEquals(listOf("a", "b"), SettingsMerge.splitCsv(" a ;b,,a "))
        assertTrue(SettingsMerge.splitCsv(null).isEmpty())
    }
}
