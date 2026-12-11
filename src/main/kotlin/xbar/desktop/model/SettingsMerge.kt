package xbar.desktop.model

import xbar.desktop.data.Settings

/**
 * Слияние локальных настроек с параметрами подписки — как SettingsMerge на Android.
 * Правило везде одно: явный выбор пользователя важнее подписки, подписка важнее умолчания.
 * Явность выбора хранят флаги *_explicit в Settings (старые профили доопределяются при чтении).
 */
object SettingsMerge {
    const val SORT_WITHOUT = "without"
    const val SORT_ALPHABET = "alphabet"
    const val SORT_PING = "ping"

    const val PING_RESULT_TIME = "time"
    const val PING_RESULT_ICON = "icon"

    const val PER_APP_OFF = "off"
    const val PER_APP_ON = "on"
    const val PER_APP_BYPASS = "bypass"

    /** Значения subscriptions-sort-type, которые понимает клиент (как на Android). */
    fun subscriptionSort(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        SORT_ALPHABET -> SORT_ALPHABET
        SORT_PING -> SORT_PING
        else -> null
    }

    /**
     * Значение для сохранения: служебный `without` — тоже значение подписки
     * (переключатель встаёт на «Без сортировки»), но в строке «из подписки» не показывается.
     */
    fun subscriptionSortValue(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        SORT_WITHOUT -> SORT_WITHOUT
        SORT_ALPHABET -> SORT_ALPHABET
        SORT_PING -> SORT_PING
        else -> null
    }

    fun sortType(userChoice: String?, subscription: String?): String =
        userChoice ?: subscriptionSort(subscription) ?: SORT_WITHOUT

    /** Сортировка, навязанная подпиской; null — пользователь выбрал сам или подписка молчит. */
    fun sortFromSubscription(userChoice: String?, subscription: String?): String? =
        if (userChoice == null) subscriptionSort(subscription) else null

    fun subscriptionPingMethod(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        "tcp", "direct" -> "tcp"
        "icmp" -> "icmp"
        "tunnel" -> "tunnel"
        "proxy-get", "get" -> "proxy-get"
        "proxy", "proxy-head", "head" -> "proxy-head"
        else -> null
    }

    fun pingMethod(userChoice: String?, subscription: String?, default: String): String =
        userChoice ?: subscriptionPingMethod(subscription) ?: default

    fun subscriptionPingResult(raw: String?): String? = when (raw?.trim()?.lowercase()) {
        PING_RESULT_TIME -> PING_RESULT_TIME
        PING_RESULT_ICON -> PING_RESULT_ICON
        else -> null
    }

    fun pingResult(userChoice: String?, subscription: String?, default: String): String =
        userChoice ?: subscriptionPingResult(subscription) ?: default

    /** Подписка включает автообновление: интервал > 0 и функция auto_update не выключена. */
    fun providerAutoUpdates(provider: Provider): Boolean {
        if (provider.updateIntervalMinutes <= 0) return false
        if (!provider.features.containsKey(Features.AUTO_UPDATE)) return true
        return provider.isFeatureEnabled(Features.AUTO_UPDATE)
    }

    /** 0 — автообновление выключено; иначе минут до следующего обновления. */
    fun autoUpdateMinutes(userChoice: Int, subscription: Int): Int = when {
        userChoice > 0 -> userChoice
        subscription > 0 -> subscription
        else -> 0
    }


    /**
     * Применяет настройки, переданные подпиской, к сохранённым значениям.
     * Вызывается после каждого обновления (кнопка, таймер, смена ссылки, добавление):
     * подписка — источник истины, пропавший ключ оставляет последнее применённое значение.
     * Явный выбор пользователя сохраняется до следующего обновления (как на Android).
     */
    fun applySubscriptionSettings(settings: Settings, provider: Provider): Settings {
        var next = settings

        provider.param(Managed.SUBSCRIPTIONS_SORT_TYPE)
            ?.takeIf { provider.isParamEnabled(Managed.SUBSCRIPTIONS_SORT_TYPE) }
            ?.let(::subscriptionSortValue)
            ?.let { next = next.copy(sortType = it, sortTypeExplicit = true) }

        subscriptionPingMethod(provider.param(Managed.PING_TYPE))
            ?.let { next = next.copy(pingMethod = it, pingMethodExplicit = true) }

        provider.param(Managed.PING_RESULT)
            ?.takeIf { provider.isParamEnabled(Managed.PING_RESULT) }
            ?.let(::subscriptionPingResult)
            ?.let { next = next.copy(pingResult = it, pingResultExplicit = true) }

        provider.param(Managed.SUBSCRIPTIONS_COLLAPSE)
            ?.takeIf { provider.isParamEnabled(Managed.SUBSCRIPTIONS_COLLAPSE) }
            ?.let {
                next = next.copy(
                    collapseProviders = provider.paramBool(Managed.SUBSCRIPTIONS_COLLAPSE),
                    collapseProvidersExplicit = true,
                )
            }

        provider.param(Managed.SUBSCRIPTION_PING_ON_OPEN)
            ?.takeIf { provider.isParamEnabled(Managed.SUBSCRIPTION_PING_ON_OPEN) }
            ?.let { next = next.copy(pingOnOpen = provider.paramBool(Managed.SUBSCRIPTION_PING_ON_OPEN)) }

        provider.param(Managed.PER_APP_MODE)
            ?.takeIf { provider.isParamEnabled(Managed.PER_APP_MODE) }
            ?.trim()?.lowercase()
            ?.takeIf { it == PER_APP_ON || it == PER_APP_BYPASS || it == PER_APP_OFF }
            ?.let { next = next.copy(perAppMode = it, perAppChosen = true) }

        provider.param(Managed.PER_APP_LIST)
            ?.let { next = next.copy(perAppList = splitCsv(it), perAppChosen = true) }

        provider.param(Managed.PER_APP_BYPASS)
            ?.takeIf { provider.isParamEnabled(Managed.PER_APP_BYPASS) }
            ?.let {
                next = next.copy(
                    perAppInvert = provider.paramBool(Managed.PER_APP_BYPASS),
                    perAppChosen = true,
                )
            }

        if (providerAutoUpdates(provider)) {
            next = next.copy(autoUpdateMinutes = provider.updateIntervalMinutes)
        }
        return next
    }

    data class PerAppPlan(val mode: String, val list: List<String>, val invert: Boolean)

    /** «Прокси для приложений» из параметров подписки; null — параметры не переданы или пусты. */
    fun perAppFromSubscription(provider: Provider?): PerAppPlan? {
        if (provider == null || !provider.isParamEnabled(Managed.PER_APP_MODE)) return null
        val mode = when (provider.param(Managed.PER_APP_MODE)?.trim()?.lowercase()) {
            "on", "allow" -> PER_APP_ON
            "bypass", "off", "deny" -> PER_APP_BYPASS
            else -> return null
        }
        val list = splitCsv(provider.param(Managed.PER_APP_LIST))
        if (list.isEmpty()) return null
        val invert = provider.isParamEnabled(Managed.PER_APP_BYPASS) && provider.paramBool(Managed.PER_APP_BYPASS)
        return PerAppPlan(mode, list, invert)
    }

    fun splitCsv(raw: String?): List<String> =
        raw.orEmpty().split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
