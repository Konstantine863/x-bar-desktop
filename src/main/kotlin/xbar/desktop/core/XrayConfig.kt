package xbar.desktop.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import xbar.desktop.data.AppLog
import xbar.desktop.data.Settings
import xbar.desktop.model.Managed
import xbar.desktop.model.Provider
import xbar.desktop.model.Server
import xbar.desktop.model.SettingsMerge

private const val TAG = "XrayConfigBuilder"

// stats API ядра: dokodemo-door + сервис StatsService.
private const val API_TAG = "api"
private const val API_OUTBOUND = "api"
private const val STATS_SERVICE = "StatsService"

// TUN-инбаунд — замена VpnService.Builder на Android (адрес, маршрут, DNS, MTU).
private const val TUN_TAG = "tun"
private const val TUN_NAME = "X-BAR"
private const val TUN_MTU = 8500
private const val TUN_GATEWAY = "10.1.10.1/30"
private const val TUN_ROUTE = "0.0.0.0/0"
private const val TUN_DNS = "1.1.1.1"

/** Локальные сети, которые исключает exclude-local-networks-enable (как LOCAL_CIDRS на Android). */
private val LOCAL_CIDRS = listOf(
    "10.0.0.0/8",
    "172.16.0.0/12",
    "192.168.0.0/16",
    "169.254.0.0/16",
    "127.0.0.0/8",
)

private const val DIRECT_TAG = "direct"
private const val BLOCK_TAG = "block"

private fun tagOf(element: JsonElement): String? =
    ((element as? JsonObject)?.get("tag") as? JsonPrimitive)?.content

/** Settings приложения -> параметры туннеля (аналог loadSettings() из ProxyService). */
fun Settings.toXraySettings(): XraySettings = XraySettings(
    socksPort = socksPort,
    httpInbound = httpInbound,
    httpPort = httpPort,
    sniffing = sniffing,
    fragment = fragment,
    fragmentPackets = fragmentPackets,
    fragmentLength = fragmentLength,
    fragmentInterval = fragmentInterval,
    dnsLocal = dnsLocal,
    dnsJson = dnsJson,
    dnsIp = dnsIp,
    dnsDoh = dnsDoh,
    mux = mux,
    muxTcp = muxTcp,
    muxXudp = muxXudp,
    muxQuic = muxQuic,
    lan = lan,
    perAppMode = perAppMode,
    perAppList = perAppList.toSet(),
    perAppInvert = perAppInvert,
    socksAuth = socksAuth,
    socksUser = socksUser,
    socksPass = socksPassword,
    routingUa = routingUa,
)

/**
 * Сборка run.json для ядра: база (один узел или группа) и те же инъекции, что делал
 * ProxyService на Android, в том же порядке. Только десктопные отличия: TUN-инбаунд
 * вместо VpnService и stats API для подсчёта трафика.
 */
object XrayConfig {

    /**
     * Готовый конфиг xray для одного узла или группы.
     * @param socksAuthUser/socksAuthPassword — логин-пароль из UI; пустые строки = взять из подписки/настроек.
     * @param provider — подписка узла (параметры mux/socks-auth важнее локальных настроек).
     */
    fun buildConfig(
        servers: List<Server>,
        settings: Settings,
        useTun: Boolean,
        socksAuthUser: String = "",
        socksAuthPassword: String = "",
        provider: Provider? = null,
        apiPort: Int = XrayRunner.API_PORT,
    ): String {
        require(servers.isNotEmpty()) { "Нет узлов для конфига" }
        // Параметры «Прокси для приложений» из подписки действуют, пока пользователь не выбрал своё.
        val perAppPlan = if (provider != null && !settings.perAppChosen) {
            SettingsMerge.perAppFromSubscription(provider)
        } else {
            null
        }
        val baseSettings = settings.toXraySettings()
        val perAppSettings = if (perAppPlan != null) {
            baseSettings.copy(
                perAppMode = perAppPlan.mode,
                perAppList = perAppPlan.list.toSet(),
                perAppInvert = perAppPlan.invert,
            )
        } else {
            baseSettings
        }
        // Автоматический системный прокси работает только через HTTP-inbound: без него Windows
        // указывал бы на закрытый порт. TUN использует свой inbound, HTTP ему не нужен (T015).
        val ensureHttpInbound = settings.systemProxy && !useTun
        val xs = if (ensureHttpInbound && !perAppSettings.httpInbound) {
            AppLog.i(TAG, "[INBOUND] системный прокси: HTTP-inbound 127.0.0.1:" + perAppSettings.httpPort)
            perAppSettings.copy(httpInbound = true)
        } else {
            perAppSettings
        }
        // База: свой конфиг подписки > готовый конфиг группы из подписки > сгенерированный нами.
        val custom = provider
            ?.takeIf { it.isParamEnabled(Managed.CUSTOM_CONFIG) }
            ?.param(Managed.CUSTOM_CONFIG)
        val customJson = custom?.let { raw ->
            runCatching { Json.parseToJsonElement(raw).jsonObject.toString() }
                .onFailure { AppLog.w(TAG, "[CONFIG] custom-tunnel-config не JSON — берём конфиг из узлов") }
                .getOrNull()
        }
        val rawBase = provider?.rawConfigs?.get(servers.first().group)?.takeIf { it.isNotBlank() }
        var json = customJson ?: rawBase ?: if (servers.size > 1) {
            XrayCore.buildGroupConfig(servers.first().group, servers, xs.socksPort)
        } else {
            XrayCore.buildConfig(servers.single(), xs.socksPort)
        }
        if (customJson != null) {
            AppLog.i(TAG, "[CONFIG] база: custom-tunnel-config подписки")
        } else if (rawBase != null) {
            AppLog.i(TAG, "[CONFIG] база: rawConfigs подписки, группа «" + servers.first().group + "»")
        }
        json = XrayCore.ensureStats(json)
        json = XrayCore.applyLocalSettings(json, xs, provider)
        json = XrayCore.applyMux(json, provider, xs.mux, xs.muxTcp, xs.muxXudp, xs.muxQuic)
        val (user, pass) = if (socksAuthUser.isNotEmpty()) {
            socksAuthUser to socksAuthPassword
        } else {
            XrayCore.resolveSocksAuth(provider, xs)
        }
        json = XrayCore.applySocksAuth(json, user, pass)
        // TUN — шаг 10 контракта: после локальных настроек и авторизации socks.
        if (useTun) json = withTun(json, xs, provider)
        json = withStatsApi(json, apiPort)
        json = withLogLevel(json, settings.verboseLogging)
        AppLog.i(
            TAG,
            "[CONFIG] run.json готов: узлов=${servers.size}, tun=$useTun, socks=${xs.socksPort}, ${json.length} символов"
        )
        return json
    }

    /** log.loglevel: warning, при подробном логе — info (п.2 контракта core-process.md). */
    private fun withLogLevel(json: String, verbose: Boolean): String = try {
        val root = Json.parseToJsonElement(json) as? JsonObject ?: return json
        val log = ((root["log"] as? JsonObject)?.toMutableMap() ?: mutableMapOf<String, JsonElement>())
        log["loglevel"] = JsonPrimitive(if (verbose) "info" else "warning")
        JsonObject(root.toMutableMap().apply { put("log", JsonObject(log)) }).toString()
    } catch (t: Throwable) {
        AppLog.e(TAG, "[CONFIG] loglevel не выставлен, конфиг оставлен как есть", t)
        json
    }

    /**
     * TUN-инбаунд вместо VpnService: адрес 10.1.10.1/30, маршрут 0.0.0.0/0, DNS 1.1.1.1 + выбранный.
     * Добавляет direct/block и правило для локальной сети (исключения LAN на Android).
     */
    private fun withTun(json: String, settings: XraySettings, provider: Provider? = null): String = try {
        val root = Json.parseToJsonElement(json) as? JsonObject ?: return json
        val inbounds = (root["inbounds"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        inbounds.removeAll { tagOf(it) == TUN_TAG }
        val dns = buildJsonArray {
            add(TUN_DNS)
            if (settings.dnsIp.isNotBlank() && settings.dnsIp != TUN_DNS) add(settings.dnsIp)
        }
        inbounds.add(
            buildJsonObject {
                put("tag", TUN_TAG)
                put("protocol", "tun")
                put("settings", buildJsonObject {
                    put("name", TUN_NAME)
                    put("mtu", TUN_MTU)
                    put("gateway", buildJsonArray { add(TUN_GATEWAY) })
                    put("dns", dns)
                    put("autoSystemRoutingTable", buildJsonArray { add(TUN_ROUTE) })
                })
            }
        )
        val outbounds = (root["outbounds"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        ensureOutbound(outbounds, DIRECT_TAG) { buildJsonObject { put("tag", DIRECT_TAG); put("protocol", "freedom") } }
        ensureOutbound(outbounds, BLOCK_TAG) { buildJsonObject { put("tag", BLOCK_TAG); put("protocol", "blackhole") } }
        val routing = (root["routing"] as? JsonObject)?.toMutableMap() ?: mutableMapOf<String, JsonElement>()
        val rules = (routing["rules"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        rules.add(
            0,
            buildJsonObject {
                put("type", "field")
                put("domain", buildJsonArray { add("geoip:private") })
                put("outboundTag", DIRECT_TAG)
            }
        )
        // Исключённые из туннеля сети: direct сразу после geoip:private и до правил приложений.
        val excluded = excludedCidrs(provider)
        if (excluded.isNotEmpty()) {
            rules.add(
                1,
                buildJsonObject {
                    put("type", "field")
                    put("inboundTag", buildJsonArray { add(TUN_TAG) })
                    put("ip", buildJsonArray { excluded.forEach { add(it) } })
                    put("outboundTag", DIRECT_TAG)
                }
            )
            AppLog.i(TAG, "[TUN] исключено из туннеля сетей: " + excluded.size)
        }
        // В TUN трафик идёт в tun, а не в socks-in: направляем его в первую линию балансера.
        val balancerTag = (routing["balancers"] as? JsonArray)?.firstOrNull()?.let { tagOf(it) }
        // «Прокси для приложений»: правила по имени процесса после geoip:private и до общего правила TUN.
        insertPerAppRules(rules, settings, balancerTag, outbounds)
        if (balancerTag != null) {
            rules.add(
                buildJsonObject {
                    put("type", "field")
                    put("inboundTag", buildJsonArray { add(TUN_TAG) })
                    put("balancerTag", balancerTag)
                }
            )
        }
        routing["rules"] = JsonArray(rules)
        AppLog.i(TAG, "[TUN] inbound: name=$TUN_NAME, mtu=$TUN_MTU, gateway=$TUN_GATEWAY, dns=$dns, route=$TUN_ROUTE")
        JsonObject(
            root.toMutableMap().apply {
                put("inbounds", JsonArray(inbounds))
                put("outbounds", JsonArray(outbounds))
                put("routing", JsonObject(routing))
            }
        ).toString()
    } catch (t: Throwable) {
        AppLog.e(TAG, "[TUN] TUN-инбаунд не добавлен, конфиг оставлен как есть", t)
        json
    }

    /**
     * Правила `process` по списку приложений. Ключи — имена процессов без .exe, как их
     * сопоставляет Xray ProcessNameMatcher; в прокси-режиме функция не вызывается.
     * «Вкл»: отмеченные — через узел, остаток TUN напрямую. «Обход»: отмеченные — напрямую.
     * Инверсия меняет ветки местами.
     */
    private fun insertPerAppRules(
        rules: MutableList<JsonElement>,
        settings: XraySettings,
        balancerTag: String?,
        outbounds: List<JsonElement>,
    ) {
        val mode = settings.perAppMode.lowercase()
        if (mode != "on" && mode != "bypass") return
        val list = settings.perAppList.filter { it.isNotBlank() }
        val invert = settings.perAppInvert
        val checkedGoesProxy = if (mode == "on") !invert else invert
        if (list.isEmpty()) {
            // «Вкл» без списка — весь TUN напрямую; «Обход» без списка — обычный туннель.
            if (mode == "on" && !invert) rules.add(1, directTunRule())
            return
        }
        val proxyTag = balancerTag ?: outbounds.mapNotNull { tagOf(it) }
            .firstOrNull { it != DIRECT_TAG && it != BLOCK_TAG && it != API_OUTBOUND }
        if (checkedGoesProxy && proxyTag == null) {
            AppLog.w(TAG, "[PER-APP] в конфиге нет прокси-аутбаунда, правила пропущены")
            return
        }
        val target = balancerTag ?: proxyTag
        val rule = buildJsonObject {
            put("type", "field")
            put("inboundTag", buildJsonArray { add(TUN_TAG) })
            put("process", buildJsonArray { list.forEach { add(it) } })
            when {
                !checkedGoesProxy -> put("outboundTag", DIRECT_TAG)
                balancerTag != null -> put("balancerTag", balancerTag)
                else -> put("outboundTag", checkNotNull(proxyTag))
            }
        }
        rules.add(1, rule)
        // Отмеченные идут через узел — остальной TUN-трафик напрямую, а не снова через узел.
        if (checkedGoesProxy) rules.add(2, directTunRule())
        AppLog.i(
            TAG,
            "[PER-APP] режим=" + mode + ", инверсия=" + invert + ", приложений=" + list.size +
                (if (checkedGoesProxy) ", через " + target else ", напрямую") +
                ", остальное " + (if (checkedGoesProxy) "напрямую" else "через узел")
        )
    }

    private fun directTunRule(): JsonObject = buildJsonObject {
        put("type", "field")
        put("inboundTag", buildJsonArray { add(TUN_TAG) })
        put("outboundTag", DIRECT_TAG)
    }

    /**
     * Сети, которые подписка просит не гонять через туннель: exclude-local-networks-enable
     * (локальные CIDR) и exclude-routes (список CIDR). На десктопе маршрут TUN всегда
     * 0.0.0.0/0, поэтому include-all-networks=false только фиксируем в журнале.
     */
    private fun excludedCidrs(provider: Provider?): List<String> {
        if (provider == null) return emptyList()
        if (provider.isParamEnabled(Managed.INCLUDE_ALL) && !provider.paramBool(Managed.INCLUDE_ALL)) {
            AppLog.w(TAG, "[TUN] include-all-networks=false: TUN на десктопе всегда маршрутизирует 0.0.0.0/0")
        }
        val result = mutableListOf<String>()
        if (provider.isParamEnabled(Managed.EXCLUDE_LOCAL) && provider.paramBool(Managed.EXCLUDE_LOCAL)) {
            result += LOCAL_CIDRS
        }
        if (provider.isParamEnabled(Managed.EXCLUDE_ROUTES)) {
            val raw = SettingsMerge.splitCsv(provider.param(Managed.EXCLUDE_ROUTES))
            val valid = raw.mapNotNull { parseCidr(it) }
            if (valid.size < raw.size) {
                AppLog.w(TAG, "[TUN] exclude-routes: пропущено некорректных сетей — " + (raw.size - valid.size))
            }
            result += valid
        }
        return result.distinct()
    }

    /** Строгий разбор CIDR без DNS: IPv4 0–32, IPv6 0–128; иначе null. */
    private fun parseCidr(raw: String): String? {
        val text = raw.trim()
        val slash = text.indexOf('/')
        if (slash <= 0) return null
        val host = text.substring(0, slash)
        val prefix = text.substring(slash + 1).toIntOrNull() ?: return null
        val v4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
        if (v4 != null) {
            if (prefix !in 0..32) return null
            if (v4.groupValues.drop(1).any { it.toInt() > 255 }) return null
            return text
        }
        val v6 = host.contains(':') && Regex("""^[0-9a-fA-F:]+$""").matches(host)
        if (!v6 || prefix !in 0..128) return null
        return text
    }

    /** api-инбаунд + сервис StatsService: по нему ядро отдаёт счётчики трафика. */
    private fun withStatsApi(json: String, apiPort: Int): String = try {
        val root = Json.parseToJsonElement(json) as? JsonObject ?: return json
        val inbounds = (root["inbounds"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        if (inbounds.none { tagOf(it) == API_TAG }) {
            inbounds.add(
                buildJsonObject {
                    put("tag", API_TAG)
                    put("listen", "127.0.0.1")
                    put("port", apiPort)
                    put("protocol", "dokodemo-door")
                    put("settings", buildJsonObject { put("address", "127.0.0.1") })
                }
            )
        } else {
            // Порт API мог остаться в конфиге подписки — переносим его на выбранный свободный.
            inbounds.replaceAll { item ->
                val obj = item as? JsonObject
                if (obj != null && tagOf(obj) == API_TAG) JsonObject(obj + ("port" to JsonPrimitive(apiPort))) else item
            }
        }
        val outbounds = (root["outbounds"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        ensureOutbound(outbounds, API_OUTBOUND) { buildJsonObject { put("tag", API_OUTBOUND); put("protocol", "freedom") } }
        val routing = (root["routing"] as? JsonObject)?.toMutableMap() ?: mutableMapOf<String, JsonElement>()
        val rules = (routing["rules"] as? JsonArray)?.toMutableList() ?: mutableListOf()
        // Правило api — первым: иначе его перехватит общее правило (geoip:private и т.п.).
        rules.add(
            0,
            buildJsonObject {
                put("type", "field")
                put("inboundTag", buildJsonArray { add(API_TAG) })
                put("outboundTag", API_OUTBOUND)
            }
        )
        routing["rules"] = JsonArray(rules)
        JsonObject(
            root.toMutableMap().apply {
                put("inbounds", JsonArray(inbounds))
                put("outbounds", JsonArray(outbounds))
                put("routing", JsonObject(routing))
                put("api", buildJsonObject {
                    put("tag", API_TAG)
                    put("services", buildJsonArray { add(STATS_SERVICE) })
                })
            }
        ).toString()
    } catch (t: Throwable) {
        AppLog.e(TAG, "[API] stats API не добавлен, конфиг оставлен как есть", t)
        json
    }

    private inline fun ensureOutbound(
        outbounds: MutableList<JsonElement>,
        tag: String,
        block: () -> JsonObject,
    ) {
        if (outbounds.none { tagOf(it) == tag }) outbounds.add(block())
    }
}
