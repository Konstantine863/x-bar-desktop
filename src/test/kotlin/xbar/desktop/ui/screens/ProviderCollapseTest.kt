package xbar.desktop.ui.screens

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import xbar.desktop.data.Settings
import xbar.desktop.model.Managed
import xbar.desktop.model.Provider

class ProviderCollapseTest {

    private fun provider(vararg params: Pair<String, String>) = Provider(params = params.toMap())

    @Test
    fun subscriptionZeroExpands() {
        assertFalse(computeProvidersCollapsed(Settings(), listOf(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "0"))))
    }

    @Test
    fun subscriptionOneCollapses() {
        assertTrue(computeProvidersCollapsed(Settings(), listOf(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "1"))))
    }

    @Test
    fun missingKeyUsesAppSetting() {
        assertTrue(computeProvidersCollapsed(Settings(), listOf(provider())))
        assertFalse(computeProvidersCollapsed(Settings(collapseProviders = false), listOf(provider())))
    }

    @Test
    fun expandNowWins() {
        assertFalse(
            computeProvidersCollapsed(
                Settings(),
                listOf(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "1", Managed.SUBSCRIPTIONS_EXPAND_NOW to "1")),
            )
        )
    }

    @Test
    fun subscriptionZeroWinsOverExplicitChoice() {
        // Lock из подписки: шеврон скрыт, список раскрыт независимо от локальной настройки.
        val settings = Settings(collapseProviders = true, collapseProvidersExplicit = true)
        assertFalse(computeProvidersCollapsed(settings, listOf(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "0"))))
    }

    @Test
    fun collapseLockOnlyForZeroParam() {
        assertTrue(isCollapseLocked(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "0")))
        assertFalse(isCollapseLocked(provider(Managed.SUBSCRIPTIONS_COLLAPSE to "1")))
    }

    @Test
    fun pinLockedWhenSubscriptionPins() {
        assertTrue(isPinLocked(provider(Managed.SUBSCRIPTION_PIN to "1")))
        assertFalse(isPinLocked(provider(Managed.SUBSCRIPTION_PIN to "0")))
        assertFalse(isPinLocked(provider()))
    }

    @Test
    fun disabledKeyIsIgnored() {
        val p = Provider(
            params = mapOf(Managed.SUBSCRIPTIONS_COLLAPSE to "0"),
            disabledParams = listOf(Managed.SUBSCRIPTIONS_COLLAPSE),
        )
        assertTrue(computeProvidersCollapsed(Settings(), listOf(p)))
    }
}
