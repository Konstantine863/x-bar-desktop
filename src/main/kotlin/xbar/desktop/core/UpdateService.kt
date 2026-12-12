package xbar.desktop.core

import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import xbar.desktop.data.AppLog
import xbar.desktop.platform.AssetKind
import xbar.desktop.platform.OsFamily
import xbar.desktop.platform.Platform
import xbar.desktop.platform.Platforms
import xbar.desktop.platform.ReleaseAsset

/** Проверка и скачивание обновлений по GitHub Releases. Установку запускает AppModel. */
object UpdateService {

    private const val TAG = "Update"

    /** Выбранный платформой пакет: URL, размер и SHA-256 из GitHub API (если есть). */
    data class Asset(val name: String, val url: String, val size: Long, val sha256: String?)

    sealed interface CheckResult {
        data class Available(val latest: String, val releaseUrl: String, val asset: Asset?) : CheckResult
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

        val result = parseRelease(body, current)
        if (result is CheckResult.Failed) AppLog.w(TAG, "Ответ GitHub не разобран: " + result.message)
        result
    }

    /**
     * Разбор ответа releases/latest: тег, страница релиза и пакет, который выбрала платформа.
     * Все ассеты (MSI/zip/deb/tar.gz) описываются [ReleaseAsset], выбор — за
     * [Platform.chooseUpdateAsset]; чужой пакет не подставляется.
     */
    internal fun parseRelease(
        body: String,
        current: String,
        platform: Platform = Platforms.current,
    ): CheckResult {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return CheckResult.Failed("ответ GitHub не JSON")
        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull
            ?.removePrefix("v")?.takeIf { it.isNotBlank() }
            ?: return CheckResult.Failed("в ответе нет tag_name")
        val page = root["html_url"]?.jsonPrimitive?.contentOrNull
            ?: "https://github.com/Konstantine863/x-bar-desktop/releases/latest"
        if (compareVersionNames(tag, current) <= 0) return CheckResult.UpToDate(current)
        val chosen = platform.chooseUpdateAsset(releaseAssets(root["assets"] as? JsonArray))
            ?: return CheckResult.Failed(noAssetMessage(platform))
        return CheckResult.Available(
            tag,
            page,
            Asset(chosen.name, chosen.url, chosen.size, chosen.sha256),
        )
    }

    /** Сообщение для UI/лога, когда в релизе нет пакета под текущую платформу. */
    internal fun noAssetMessage(platform: Platform): String = when (platform.os) {
        OsFamily.LINUX -> "Нет пакета для платформы Linux (нужен .deb или .tar.gz)"
        OsFamily.WINDOWS -> "Нет пакета для платформы Windows (нужен .msi или .zip)"
        OsFamily.UNSUPPORTED -> "Нет пакета обновления для этой платформы"
    }

    /**
     * Ассеты ответа GitHub: имя, HTTPS-ссылка, размер, digest и тип по расширению.
     * Мусор (без ссылки, size <= 0, SHA256SUMS.txt и чужие файлы) отбрасывается.
     */
    private fun releaseAssets(assets: JsonArray?): List<ReleaseAsset> {
        if (assets == null) return emptyList()
        return assets.mapNotNull { element ->
            val asset = element as? JsonObject ?: return@mapNotNull null
            val name = asset["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val kind = assetKind(name) ?: return@mapNotNull null
            val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (!url.startsWith("https://")) return@mapNotNull null
            val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            if (size <= 0L) return@mapNotNull null
            val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf { value -> value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' } }
            ReleaseAsset(name, url, size, digest, kind)
        }
    }

    /** Тип пакета по имени файла; null — не пакет обновления (например, SHA256SUMS.txt). */
    private fun assetKind(name: String): AssetKind? = when {
        name.endsWith(".msi", ignoreCase = true) -> AssetKind.MSI
        name.endsWith(".tar.gz", ignoreCase = true) -> AssetKind.LINUX_TAR_GZ
        name.endsWith(".deb", ignoreCase = true) -> AssetKind.LINUX_DEB
        name.endsWith(".zip", ignoreCase = true) -> AssetKind.WINDOWS_ZIP
        else -> null
    }

    /**
     * Скачивает ассет в [target].part, проверяет SHA-256, затем переименовывает.
     * Прогресс — байты полученные/всего (всего 0, если GitHub не прислал размер).
     */
    suspend fun download(asset: Asset, target: Path, onProgress: (Long, Long) -> Unit): Path =
        withContext(Dispatchers.IO) {
            Files.createDirectories(target.parent)
            val part = target.resolveSibling(target.fileName.toString() + ".part")
            Files.deleteIfExists(part)
            val digest = MessageDigest.getInstance("SHA-256")
            var total = asset.size
            try {
                val connection = (URL(asset.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "X-BAR/" + asset.name)
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("HTTP " + connection.responseCode)
                    }
                    if (total <= 0) total = connection.contentLengthLong.coerceAtLeast(0L)
                    connection.inputStream.use { input ->
                        Files.newOutputStream(part).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var received = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                received += read
                                onProgress(received, total)
                                if (asset.size > 0 && received > asset.size) {
                                    throw IllegalStateException("файл больше заявленного размера")
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                val actual = digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
                if (asset.sha256 != null && !asset.sha256.equals(actual, ignoreCase = true)) {
                    throw IllegalStateException("контрольная сумма не совпала")
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                AppLog.i(TAG, "Скачано " + target.fileName + " (" + Files.size(target) + " Б)")
                target
            } catch (e: Exception) {
                Files.deleteIfExists(part)
                throw e
            }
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
