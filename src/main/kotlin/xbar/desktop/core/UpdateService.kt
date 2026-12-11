package xbar.desktop.core

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import xbar.desktop.data.AppLog

/** Проверка обновлений по GitHub Releases (скачивание и установка — отдельный этап). */
object UpdateService {

    private const val TAG = "Update"

    sealed interface CheckResult {
        data class Available(val latest: String, val releaseUrl: String) : CheckResult
        data class UpToDate(val current: String) : CheckResult
        data class Failed(val message: String) : CheckResult
    }

    /**
     * @param repoUrl адрес вида https://api.github.com/repos/<owner>/<repo>/releases/latest
     * @param current установленная версия (из сборки)
     */
    suspend fun check(repoUrl: String, current: String): CheckResult = withContext(Dispatchers.IO) {
        val url = runCatching { URL(repoUrl) }.getOrNull()
        if (url == null || (url.protocol != "http" && url.protocol != "https")) {
            return@withContext CheckResult.Failed("некорректный адрес")
        }
        val body = try {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "X-BAR/" + current)
            }
            try {
                if (connection.responseCode !in 200..299) {
                    return@withContext CheckResult.Failed("HTTP " + connection.responseCode)
                }
                connection.inputStream.bufferedReader().use { it.readText() }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Проверка обновлений не удалась: " + e.message)
            return@withContext CheckResult.Failed(e.message ?: "нет связи с GitHub")
        }

        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
        val tag = root?.get("tag_name")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
            ?.removePrefix("v")?.takeIf { it.isNotBlank() }
            ?: return@withContext CheckResult.Failed("в ответе нет tag_name")
        val page = root["html_url"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
            ?: "https://github.com/Konstantine863/x-bar-desktop/releases/latest"
        if (compareVersionNames(tag, current) > 0) CheckResult.Available(tag, page) else CheckResult.UpToDate(current)
    }

    /** Сравнение версий по MAJOR.MINOR.PATCH (имена сборок). */
    fun compareVersionNames(a: String, b: String): Int {
        fun parts(value: String) = value.trim().removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
        val first = parts(a)
        val second = parts(b)
        for (index in 0 until maxOf(first.size, second.size)) {
            val diff = (first.getOrNull(index) ?: 0) - (second.getOrNull(index) ?: 0)
            if (diff != 0) return diff
        }
        return 0
    }
}
