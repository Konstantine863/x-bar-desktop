package xbar.desktop.model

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
