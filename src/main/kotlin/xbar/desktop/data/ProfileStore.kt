package xbar.desktop.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import xbar.desktop.model.Provider
import xbar.desktop.model.Server
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Настройки приложения (~60 ключей), умолчания — data-model.md. */
@Serializable
data class Settings(
    val theme: String = "Фиолетовый",
    @SerialName("dark_theme") val darkTheme: Boolean = true,
    @SerialName("font_scale") val fontScale: Float = 1.0f,
    // Окно: закрепление поверх других окон и один из трёх размеров (small | medium | large).
    @SerialName("window_pinned") val windowPinned: Boolean = false,
    @SerialName("window_size") val windowSize: String = "medium",
    @SerialName("text_color_main") val textColorMain: String? = null,
    @SerialName("text_color_menu") val textColorMenu: String? = null,
    @SerialName("background_mode") val backgroundMode: String = "default",
    @SerialName("background_dim") val backgroundDim: Float = 0.45f,
    @SerialName("background_image") val backgroundImage: String? = null,
    @SerialName("auto_update_minutes") val autoUpdateMinutes: Int = 0,
    @SerialName("collapse_providers") val collapseProviders: Boolean = true,
    /** Пользователь трогал переключатель вручную — его выбор важнее параметра подписки. */
    @SerialName("collapse_providers_explicit") val collapseProvidersExplicit: Boolean = false,
    @SerialName("pin_provider") val pinProvider: Boolean = false,
    @SerialName("sort_type") val sortType: String = "without",
    /** Пользователь выбирал сортировку вручную — его выбор важнее subscriptions-sort-type. */
    @SerialName("sort_type_explicit") val sortTypeExplicit: Boolean = false,
    @SerialName("ping_method") val pingMethod: String = "proxy-head",
    /** Метод пинга выбран вручную — иначе действует ping-type подписки. */
    @SerialName("ping_method_explicit") val pingMethodExplicit: Boolean = false,
    @SerialName("ping_viaproxy_mode") val pingViaproxyMode: String = "double",
    @SerialName("ping_timeout") val pingTimeout: Int = 5,
    @SerialName("ping_url") val pingUrl: String = "https://www.gstatic.com/generate_204",
    @SerialName("ping_result") val pingResult: String = "time",
    @SerialName("ping_result_explicit") val pingResultExplicit: Boolean = false,
    @SerialName("ping_on_open") val pingOnOpen: Boolean = false,
    @SerialName("ping_on_startup") val pingOnStartup: Boolean = false,
    @SerialName("ping_on_connect") val pingOnConnect: Boolean = false,
    @SerialName("ping_on_update") val pingOnUpdate: Boolean = false,
    @SerialName("use_tun") val useTun: Boolean = false,
    @SerialName("system_proxy") val systemProxy: Boolean = true,
    @SerialName("socks_port") val socksPort: Int = 10808,
    @SerialName("http_port") val httpPort: Int = 10809,
    @SerialName("http_inbound") val httpInbound: Boolean = false,
    @SerialName("socks_auth") val socksAuth: Boolean = false,
    @SerialName("socks_user") val socksUser: String = "",
    @SerialName("socks_password") val socksPassword: String = "",
    val mux: Boolean = true,
    @SerialName("mux_tcp") val muxTcp: Int = 8,
    @SerialName("mux_xudp") val muxXudp: Int = 8,
    @SerialName("mux_quic") val muxQuic: String = "skip",
    val fragment: Boolean = false,
    @SerialName("fragment_packets") val fragmentPackets: String = "tlshello",
    @SerialName("fragment_length") val fragmentLength: String = "100-200",
    @SerialName("fragment_interval") val fragmentInterval: String = "10-20",
    val sniffing: Boolean = true,
    @SerialName("dns_local") val dnsLocal: Boolean = false,
    @SerialName("dns_json") val dnsJson: Boolean = true,
    @SerialName("dns_ip") val dnsIp: String = "8.8.8.8",
    @SerialName("dns_doh") val dnsDoh: String = "https://dns.google/dns-query",
    val lan: Boolean = false,
    @SerialName("routing_ua") val routingUa: String = "chrome-android",
    /** Приложения, которые идут только через VPN (приоритетнее списка «Напрямую»). */
    @SerialName("per_app_vpn_list") val perAppVpnList: List<String> = emptyList(),
    /** Приложения, которые идут напрямую, остальные — через VPN. */
    @SerialName("per_app_direct_list") val perAppDirectList: List<String> = emptyList(),
    /** Режим/список приложений трогали вручную — параметры подписки больше не перекрывают его. */
    @SerialName("per_app_chosen") val perAppChosen: Boolean = false,
    @SerialName("auto_start") val autoStart: Boolean = false,
    val watchdog: Boolean = false,
    /** Закрытие окна сворачивает приложение в трей, а не завершает процесс. */
    @SerialName("close_to_tray") val closeToTray: Boolean = true,
    @SerialName("hide_connect_button") val hideConnectButton: Boolean = false,
    @SerialName("verbose_logging") val verboseLogging: Boolean = true,
    /** Срок хранения журнала, дней (как на Android: 1/3/7/14/30). */
    @SerialName("log_retention_days") val logRetentionDays: Int = 7,
    @SerialName("dev_mode") val devMode: Boolean = false,
    @SerialName("dev_menu_enabled") val devMenuEnabled: Boolean = true,
    /** Показывать вывод llama-server в карточке помощника (только в режиме разработчика). */
    @SerialName("dev_show_model_process") val devShowModelProcess: Boolean = false,
    @SerialName("repo_url") val repoUrl: String = DEFAULT_REPO_URL,
    @SerialName("ping_mode") val pingMode: String = "group",
    @SerialName("update_check_enabled") val updateCheckEnabled: Boolean = true,
    /** Время последней проверки обновлений, мс: нужно для статуса и совместимости. */
    @SerialName("last_update_check_at") val lastUpdateCheckAt: Long = 0,
    /** Скачиваемая локальная модель помощника (ид из каталога AssistantModel; сама модель в сборку не входит). */
    @SerialName("assistant_model") val assistantModel: String = "0.5b",
) {
    /** Диапазоны по data-model.md; испорченные значения заменяются умолчаниями. */
    fun sanitized(): Settings {
        val d = Settings()
        return copy(
            fontScale = fontScale.coerceIn(0.85f, 1.35f),
            backgroundDim = backgroundDim.coerceIn(0f, 0.8f),
            autoUpdateMinutes = if (autoUpdateMinutes in listOf(0, 15, 60, 240)) autoUpdateMinutes else d.autoUpdateMinutes,
            logRetentionDays = if (logRetentionDays in listOf(1, 3, 7, 14, 30)) logRetentionDays else d.logRetentionDays,
            lastUpdateCheckAt = lastUpdateCheckAt.coerceAtLeast(0L),
            sortType = if (sortType in listOf("without", "alphabet", "ping")) sortType else d.sortType,
            pingMethod = if (pingMethod in listOf("proxy-head", "proxy-get", "tcp", "icmp", "tunnel")) pingMethod else d.pingMethod,
            pingTimeout = pingTimeout.coerceIn(5, 15),
            pingUrl = pingUrl.ifBlank { d.pingUrl },
            socksPort = socksPort.coerceIn(1, 65535),
            httpPort = httpPort.coerceIn(1, 65535),
            muxTcp = muxTcp.coerceIn(-1, 1024),
            muxXudp = muxXudp.coerceIn(-1, 1024),
            muxQuic = if (muxQuic in listOf("skip", "reject", "accept")) muxQuic else d.muxQuic,
            fragmentPackets = if (FRAGMENT_PACKETS.matches(fragmentPackets)) fragmentPackets else d.fragmentPackets,
            fragmentLength = if (FRAGMENT_RANGE.matches(fragmentLength)) fragmentLength else d.fragmentLength,
            fragmentInterval = if (FRAGMENT_RANGE.matches(fragmentInterval)) fragmentInterval else d.fragmentInterval,
            perAppVpnList = perAppVpnList.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            perAppDirectList = perAppDirectList.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            pingMode = if (pingMode in listOf("group", "server")) pingMode else d.pingMode,
            assistantModel = if (assistantModel in ASSISTANT_MODELS) assistantModel else d.assistantModel,
            // Профили, сохранённые до разделения репозиториев, указывали на Android-релизы.
            repoUrl = if (repoUrl == LEGACY_REPO_URL) DEFAULT_REPO_URL else repoUrl,
        )
    }

    companion object {
        private val ASSISTANT_MODELS = setOf(
            "0.5b", "0.5b-coder", "1.5b", "1.5b-coder",
            "3b", "3b-coder", "7b", "7b-coder",
        )

        /** Форматы fragmentation-*: диапазон байт/миллисекунд или список пакетов. */
        private val FRAGMENT_RANGE = Regex("^\\d{1,4}(?:-\\d{1,4})?$")
        private val FRAGMENT_PACKETS = Regex("^(?:\\d{1,3}(?:-\\d{1,3})?|tlshello|all)$")

        const val LEGACY_REPO_URL = "https://api.github.com/repos/Konstantine863/x-bar/releases/latest"
        const val DEFAULT_REPO_URL = "https://api.github.com/repos/Konstantine863/x-bar-desktop/releases/latest"
    }
}

/** Содержимое settings.json (контракт file-formats.md). */
@Serializable
data class Profile(
    val version: Int = 1,
    @SerialName("selected_provider") val selectedProvider: String? = null,
    @SerialName("last_server_id") val lastServerId: String? = null,
    @SerialName("pending_connect") val pendingConnect: String = "",
    val providers: List<Provider> = emptyList(),
    /** Все узлы провайдеров и добавленные вручную (Server.providerId пустой). */
    val servers: List<Server> = emptyList(),
    val settings: Settings = Settings(),
)

object Profiles {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun load(file: java.nio.file.Path = Paths.settingsFile): Profile {
        // Разовая миграция: профиль ещё не создан, но в settings.json от WPF-версии уже лежит
        // наш профиль (там есть "providers"). Читаем его и дальше пишем только в profile.json.
        val legacy = Paths.legacySettingsFile
        val source = if (!Files.exists(file) && Files.exists(legacy) && hasProfileSchema(legacy)) legacy else file
        if (!Files.exists(source)) return Profile()
        return try {
            val text = Files.readString(source, StandardCharsets.UTF_8)
            val obj = json.parseToJsonElement(text).jsonObject
            val version = obj["version"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1
            if (version != 1) {
                AppLog.w("Settings", "settings.json version=" + version + ", берём умолчания")
                return Profile()
            }
            val profile = json.decodeFromString<Profile>(text)
            val withLegacy = profile.copy(
                settings = profile.settings.withLegacyChoices(obj["settings"] as? JsonObject),
            )
            val sanitized = withLegacy.copy(settings = withLegacy.settings.sanitized())
            if (sanitized != profile) AppLog.w("Settings", "настройки вне диапазона приведены к умолчаниям")
            sanitized
        } catch (e: Exception) {
            AppLog.e("Settings", "settings.json не прочитан, берём умолчания", e)
            runCatching {
                Files.move(source, source.resolveSibling(source.fileName.toString() + ".broken"), StandardCopyOption.REPLACE_EXISTING)
            }
            Profile()
        }
    }

    /**
     * Профили до появления флагов *_explicit: значение, отличное от умолчания, выбирали вручную.
     * Фиксируем это, чтобы обновление подписки не перебивало прежний выбор пользователя.
     */
    private fun Settings.withLegacyChoices(raw: JsonObject?): Settings {
        if (raw == null) return this
        val d = Settings()
        fun changed(key: String, value: Any?, default: Any?): Boolean =
            !raw.containsKey(key + "_explicit") && value != default
        val legacyMode = runCatching { raw["per_app_mode"]?.jsonPrimitive?.content }
            .getOrNull()?.trim()?.lowercase() ?: "off"
        val legacyInvert = runCatching {
            raw["per_app_invert"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        }.getOrDefault(false)
        val legacyList = runCatching {
            (raw["per_app_list"] as? JsonArray)?.mapNotNull {
                runCatching { it.jsonPrimitive.content }.getOrNull()
            } ?: emptyList()
        }.getOrDefault(emptyList()).filter { it.isNotBlank() }
        val hasNewLists = raw.containsKey("per_app_vpn_list") || raw.containsKey("per_app_direct_list")
        val legacyGoesProxy = (legacyMode == "on" && !legacyInvert) ||
            (legacyMode == "bypass" && legacyInvert)
        val legacyValid = !hasNewLists && legacyMode in listOf("on", "bypass") && legacyList.isNotEmpty()
        return copy(
            sortTypeExplicit = sortTypeExplicit || changed("sort_type", sortType, d.sortType),
            pingMethodExplicit = pingMethodExplicit || changed("ping_method", pingMethod, d.pingMethod),
            pingResultExplicit = pingResultExplicit || changed("ping_result", pingResult, d.pingResult),
            perAppVpnList = if (perAppVpnList.isEmpty() && legacyValid && legacyGoesProxy) legacyList else perAppVpnList,
            perAppDirectList = if (perAppDirectList.isEmpty() && legacyValid && !legacyGoesProxy) legacyList else perAppDirectList,
            perAppChosen = perAppChosen || (!raw.containsKey("per_app_chosen") &&
                (legacyMode != "off" || legacyInvert || legacyList.isNotEmpty())),
        )
    }

    /** В файле есть наш профиль (а не только ключи WPF-версии)? */
    private fun hasProfileSchema(file: java.nio.file.Path): Boolean = runCatching {
        json.parseToJsonElement(Files.readString(file, StandardCharsets.UTF_8)).jsonObject.containsKey("providers")
    }.getOrDefault(false)

    fun save(profile: Profile, file: java.nio.file.Path = Paths.settingsFile) {
        file.parent?.let { Files.createDirectories(it) }
        AtomicFiles.write(file, json.encodeToString(profile))
    }

    /** Сохраняет слияние: неизвестные ключи из прежнего файла остаются (совместимость вперёд). */
    fun saveMerging(profile: Profile, file: java.nio.file.Path = Paths.settingsFile) {
        file.parent?.let { Files.createDirectories(it) }
        val fresh = json.parseToJsonElement(json.encodeToString(profile)).jsonObject
        val old = try {
            if (Files.exists(file)) json.parseToJsonElement(Files.readString(file)).jsonObject else null
        } catch (_: Exception) {
            null
        }
        if (old == null) {
            AtomicFiles.write(file, json.encodeToString(profile))
            return
        }
        val mergedSettings = buildJsonObject {
            val oldSettings = (old["settings"] as? JsonObject)?.let { it } ?: JsonObject(emptyMap())
            oldSettings.forEach { (k, v) -> put(k, v) }
            val newSettings = fresh["settings"] as JsonObject
            newSettings.forEach { (k, v) -> put(k, v) }
        }
        val merged = buildJsonObject {
            old.forEach { (k, v) -> put(k, v) }
            fresh.forEach { (k, v) -> put(k, v) }
            put("settings", mergedSettings)
        }
        AtomicFiles.write(file, json.encodeToString(JsonObject.serializer(), merged))
    }
}

object AtomicFiles {
    fun write(target: java.nio.file.Path, text: String) {
        val tmp = target.resolveSibling(target.fileName.toString() + ".tmp")
        Files.write(tmp, text.toByteArray(StandardCharsets.UTF_8))
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
    }
}
