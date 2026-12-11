package xbar.desktop.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import xbar.desktop.model.Provider
import xbar.desktop.model.Server

/** Экспорт и импорт профиля (подписки, узлы, настройки) в JSON-файл — формат barcom-backup.json. */
object BackupManager {

    private const val TAG = "Backup"
    private const val VERSION = 1

    @Serializable
    data class Backup(
        val version: Int = VERSION,
        val exportedAt: Long = 0L,
        val providers: List<Provider> = emptyList(),
        val servers: List<Server> = emptyList(),
        /** Настройки как пары «ключ — значение», как в Android-версии (43 ключа). */
        val settings: Map<String, String> = emptyMap(),
    )

    data class ImportResult(val providers: Int, val servers: Int, val settings: Int)

    private val format = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun export(profile: Profile): String {
        val backup = Backup(
            exportedAt = System.currentTimeMillis(),
            providers = profile.providers,
            servers = profile.servers,
            settings = settingsToMap(profile.settings),
        )
        AppLog.i(TAG, "[BACKUP] экспорт: провайдеров=" + backup.providers.size + ", узлов=" + backup.servers.size + ", настроек=" + backup.settings.size)
        return format.encodeToString(Backup.serializer(), backup)
    }

    /** Импорт: бросает IllegalArgumentException с текстом для пользователя. */
    fun import(json: String): Pair<Profile, ImportResult> {
        val backup = try {
            format.decodeFromString(Backup.serializer(), json)
        } catch (e: Exception) {
            throw IllegalArgumentException("Не удалось прочитать файл резервной копии: " + e.message, e)
        }
        require(backup.version == VERSION) {
            "Неподдерживаемая версия резервной копии: " + backup.version + " (ожидается " + VERSION + ")"
        }
        val settings = mapToSettings(backup.settings)
        val profile = Profile(
            providers = backup.providers,
            servers = backup.servers,
            settings = settings.sanitized(),
        )
        AppLog.i(TAG, "[BACKUP] импорт: провайдеров=" + backup.providers.size + ", узлов=" + backup.servers.size + ", настроек=" + backup.settings.size)
        return profile to ImportResult(backup.providers.size, backup.servers.size, backup.settings.size)
    }

    private fun settingsToMap(settings: Settings): Map<String, String> {
        val objectValue = format.encodeToJsonElement(Settings.serializer(), settings).jsonObject
        return objectValue.mapValues { (_, element) ->
            val primitive = element as? JsonPrimitive
            primitive?.content ?: element.toString()
        }
    }

    private fun mapToSettings(map: Map<String, String>): Settings {
        val objectValue = JsonObject(
            map.mapValues { (_, raw) -> primitive(raw) },
        )
        return runCatching {
            format.decodeFromJsonElement(Settings.serializer(), objectValue)
        }.getOrElse {
            AppLog.w(TAG, "Настройки из резервной копии не разобраны: " + it.message)
            Settings()
        }
    }

    /**
     * Строка из карты обратно в JSON-элемент. Списки и объекты (per_app_list и т.п.)
     * в карте лежат своим JSON-текстом — их нельзя разбирать как строку, иначе
     * весь Settings не декодируется и настройки молча откатываются к умолчаниям.
     */
    private fun primitive(raw: String): JsonElement {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return runCatching { Json.parseToJsonElement(trimmed) }.getOrElse { JsonPrimitive(raw) }
        }
        if (trimmed == "null") return JsonNull
        raw.toLongOrNull()?.let { return JsonPrimitive(it) }
        raw.toDoubleOrNull()?.let { return JsonPrimitive(it) }
        when (raw.lowercase()) {
            "true" -> return JsonPrimitive(true)
            "false" -> return JsonPrimitive(false)
        }
        return JsonPrimitive(raw)
    }
}
