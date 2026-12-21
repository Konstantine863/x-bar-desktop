package xbar.desktop.core

import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import xbar.desktop.data.AppLog
import xbar.desktop.data.Paths
import xbar.desktop.platform.ArchiveKind
import xbar.desktop.platform.AssistantRuntime
import xbar.desktop.platform.Platforms
import kotlin.coroutines.coroutineContext

/**
 * Локальная модель помощника (FR-041, FR-063, FR-064): модель и llama.cpp НЕ входят в сборку,
 * их скачивает пользователь по команде. Сеть — только по явной команде.
 */
object AssistantModel {
    private const val TAG = "Assistant"
    private const val PORT_FIRST = 18080
    private const val PORT_LAST = 18089
    private const val HEALTH_WAIT_MS = 30_000L
    private const val CHAT_TIMEOUT_MS = 120_000

    /** Контекст llama-server в токенах: 6000 символов диагностики + system prompt + ответ до 768 токенов помещаются. */
    internal const val SERVER_CONTEXT_TOKENS = 8192

    /** Абсолютные пути, диск Windows и компонент «..» пишут вне каталога распаковки. */
    private val UNSAFE_TAR_ENTRY = Regex("""(^[/\\]|^[A-Za-z]:|(?:^|[/\\])\.\.(?:[/\\]|$))""")

    enum class Tier { LIGHT, HEAVY }

    /** Каталог моделей (статический, без сети), оценка размера и требования к ПК. */
    data class Model(
        val id: String,
        val label: String,
        val file: String,
        val approxBytes: Long,
        val tier: Tier,
        val recommended: Boolean,
        val repo: String,
        val note: String,
    )

    val models = listOf(
        Model(
            "0.5b", "0,5B — быстрая", "qwen2.5-0.5b-instruct-q4_k_m.gguf", 420_000_000L,
            Tier.LIGHT, false, "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            "Подойдёт любому ПК: около 2 ГБ ОЗУ, 0,5 ГБ на диске.",
        ),
        Model(
            "0.5b-coder", "0,5B Code — для кода", "qwen2.5-coder-0.5b-instruct-q4_k_m.gguf", 420_000_000L,
            Tier.LIGHT, false, "Qwen/Qwen2.5-Coder-0.5B-Instruct-GGUF",
            "Лёгкая модель для вопросов о коде: около 2 ГБ ОЗУ, 0,5 ГБ на диске.",
        ),
        Model(
            "1.5b", "1,5B — средняя", "qwen2.5-1.5b-instruct-q4_k_m.gguf", 1_120_000_000L,
            Tier.LIGHT, true, "Qwen/Qwen2.5-1.5B-Instruct-GGUF",
            "Оптимальна для большинства ПК: около 4 ГБ ОЗУ, 1,2 ГБ на диске.",
        ),
        Model(
            "1.5b-coder", "1,5B Code — для кода", "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf", 1_120_000_000L,
            Tier.LIGHT, true, "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF",
            "Средняя модель для вопросов о коде: около 4 ГБ ОЗУ, 1,2 ГБ на диске.",
        ),
        Model(
            "3b", "3B — умнее", "qwen2.5-3b-instruct-q4_k_m.gguf", 2_000_000_000L,
            Tier.HEAVY, true, "Qwen/Qwen2.5-3B-Instruct-GGUF",
            "Для ПК с 8 ГБ ОЗУ: около 6 ГБ ОЗУ, 2 ГБ на диске.",
        ),
        Model(
            "3b-coder", "3B Code — для кода", "qwen2.5-coder-3b-instruct-q4_k_m.gguf", 2_000_000_000L,
            Tier.HEAVY, false, "Qwen/Qwen2.5-Coder-3B-Instruct-GGUF",
            "Для ПК с 8 ГБ ОЗУ, вопросы о коде: около 6 ГБ ОЗУ, 2 ГБ на диске.",
        ),
        Model(
            "7b", "7B — максимальная", "Qwen2.5-7B-Instruct-Q4_K_M.gguf", 4_700_000_000L,
            Tier.HEAVY, true, "bartowski/Qwen2.5-7B-Instruct-GGUF",
            "Нужен мощный ПК: около 12 ГБ ОЗУ, 5 ГБ на диске.",
        ),
        Model(
            "7b-coder", "7B Code — для кода", "Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf", 4_700_000_000L,
            Tier.HEAVY, false, "bartowski/Qwen2.5-Coder-7B-Instruct-GGUF",
            "Нужен мощный ПК, вопросы о коде: около 12 ГБ ОЗУ, 5 ГБ на диске.",
        ),
    )

    fun model(id: String): Model = models.firstOrNull { it.id == id } ?: models.first()

    /** Переопределяется тестом: реальный каталог — %APPDATA%\X-BAR\assistant (Linux — ~/.config/X-BAR/assistant). */
    internal var root: Path = Paths.assistantDir

    /** Сборка llama.cpp под текущую ОС; тест подменяет, чтобы не зависеть от os.name. */
    internal var runtimeOverride: AssistantRuntime? = null

    private val modelsDir: Path get() = root.resolve("models")
    private val binDir: Path get() = root.resolve("bin")
    private val logFile: Path get() = root.resolve("llama-server.log")

    fun modelPath(id: String): Path = modelsDir.resolve(model(id).file)

    fun isReady(id: String): Boolean = runCatching {
        val file = modelPath(id)
        Files.isRegularFile(file) && Files.size(file) > 0L
    }.getOrDefault(false)

    sealed interface Status {
        data object NotInstalled : Status
        data class Downloading(val received: Long, val total: Long?) : Status
        data object Ready : Status
        data class Running(val port: Int) : Status
        data class Failed(val message: String) : Status
    }

    @Volatile
    var status: Status = Status.NotInstalled
        private set

    @Volatile
    private var server: Process? = null

    @Volatile
    private var serverPort: Int = 0

    val running: Boolean get() = server?.isAlive == true

    /** Состояние для экрана: учитывает уже скачанный файл и живой сервер. */
    fun currentStatus(modelId: String): Status {
        val live = server
        if (live != null && live.isAlive) return Status.Running(serverPort)
        if (isReady(modelId)) return Status.Ready
        return status.takeIf { it is Status.Failed || it is Status.Downloading } ?: Status.NotInstalled
    }

    /**
     * Скачать llama.cpp (если ещё нет) и файл модели. Отмена — CancellationException:
     * .part удаляется, состояние возвращается в NotInstalled.
     */
    suspend fun download(modelId: String, onProgress: (Long, Long?) -> Unit = { _, _ -> }) =
        withContext(Dispatchers.IO) {
            try {
                Files.createDirectories(modelsDir)
                Files.createDirectories(binDir)
                Files.createDirectories(root)
                status = Status.Downloading(0, null)
                ensureServerBinary(onProgress)
                val model = model(modelId)
                val target = modelsDir.resolve(model.file)
                val part = modelsDir.resolve(model.file + ".part")
                if (Files.exists(part)) Files.delete(part)
                val connection = (URL(modelUrl(model)).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 0
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "X-BAR")
                }
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) throw IOException("Сервер загрузки ответил " + code + ". Попробуйте позже.")
                    val total = connection.contentLengthLong.takeIf { it > 0L }
                    var received = 0L
                    connection.inputStream.use { input ->
                        Files.newOutputStream(part).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                received += read
                                status = Status.Downloading(received, total)
                                onProgress(received, total)
                            }
                        }
                    }
                    if (total != null && received != total) {
                        Files.deleteIfExists(part)
                        throw IOException("Размер загруженного файла не совпал")
                    }
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
                    status = Status.Ready
                    AppLog.i(TAG, "[MODEL] скачана " + model.file + ", " + received + " Б")
                } finally {
                    connection.disconnect()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                runCatching { Files.list(modelsDir).use { s -> s.filter { it.fileName.toString().endsWith(".part") }.forEach { Files.deleteIfExists(it) } } }
                status = Status.NotInstalled
                AppLog.i(TAG, "[MODEL] загрузка отменена")
                throw e
            } catch (e: Throwable) {
                status = Status.Failed(friendlyError(e))
                AppLog.e(TAG, "[MODEL] загрузка не удалась", e)
            }
        }

    private val USER_MESSAGES = listOf(
        "Сервер загрузки", "В архиве", "Размер", "Архив содержит",
        "Не удалось прочитать", "Не удалось распаковать", "Linux-сборка", "Windows-сборка",
    )

    private fun friendlyError(e: Throwable): String {
        val message = e.message.orEmpty()
        return when {
            e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException ->
                "Нет доступа к сети. Проверьте подключение."
            USER_MESSAGES.any { message.startsWith(it) } -> message
            else -> "Не удалось сохранить файл: " + (message.ifBlank { e.javaClass.simpleName }).take(160)
        }
    }

    internal fun modelUrl(model: Model): String =
        "https://huggingface.co/" + model.repo + "/resolve/main/" + model.file

    /** Сборка llama.cpp под текущую ОС: Windows-архив на Windows, ubuntu-архив на Linux. */
    private fun runtime(): AssistantRuntime = runtimeOverride ?: Platforms.current.assistantRuntime()

    /** Бинарники llama.cpp: первый релиз со сборкой под текущую ОС (у latest тега их нет). */
    private suspend fun ensureServerBinary(onProgress: (Long, Long?) -> Unit) {
        val build = runtime()
        if (findServerBinary(build.binaryName) != null) return
        status = Status.Downloading(0, null)
        val releases = getText("https://api.github.com/repos/ggml-org/llama.cpp/releases?per_page=10")
        val asset = pickAsset(releases, build) ?: throw IOException(missingBuildMessage(build))
        val extension = if (build.archiveKind == ArchiveKind.ZIP) ".zip" else ".tar.gz"
        val archive = binDir.resolve("llama.cpp" + extension)
        downloadFile(asset, archive, onProgress)
        try {
            when (build.archiveKind) {
                ArchiveKind.ZIP -> unzip(archive, binDir)
                ArchiveKind.TAR_GZ -> extractTarGz(archive, binDir)
            }
        } finally {
            Files.deleteIfExists(archive)
        }
        val binary = findServerBinary(build.binaryName)
            ?: throw IOException("В архиве нет " + build.binaryName)
        // chmod +x нужен только Linux-сборке: Windows-архив приносит .exe.
        if (build.archiveKind == ArchiveKind.TAR_GZ) makeExecutable(binary)
        AppLog.i(TAG, "[MODEL] llama.cpp распакован в " + binDir)
    }

    /** Понятная ошибка «Linux-сборка не найдена» / «Windows-сборка не найдена». */
    private fun missingBuildMessage(build: AssistantRuntime): String =
        (if (build.archiveKind == ArchiveKind.TAR_GZ) "Linux" else "Windows") + "-сборка не найдена"

    /** Имя ассета CPU-сборки под текущую ОС в ответе GitHub API; null — подходящего релиза нет. */
    internal fun pickAsset(releasesJson: String, build: AssistantRuntime): String? = runCatching {
        Json.parseToJsonElement(releasesJson).jsonArray.forEach { release ->
            val assets = (release.jsonObject["assets"] as? JsonArray) ?: return@forEach
            assets.forEach { asset ->
                val obj = asset.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
                if (build.archiveRegex.containsMatchIn(name)) {
                    return obj["browser_download_url"]?.jsonPrimitive?.content
                }
            }
        }
        null
    }.getOrNull()

    private fun getText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "X-BAR")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("Сервер загрузки ответил " + connection.responseCode + ". Попробуйте позже.")
            return connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadFile(url: String, target: Path, onProgress: (Long, Long?) -> Unit) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 0
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "X-BAR")
        }
        try {
            if (connection.responseCode !in 200..299) throw IOException("Сервер загрузки ответил " + connection.responseCode + ". Попробуйте позже.")
            val total = connection.contentLengthLong.takeIf { it > 0L }
            var received = 0L
            connection.inputStream.use { input ->
                Files.newOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        received += read
                        status = Status.Downloading(received, total)
                        onProgress(received, total)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun unzip(zip: Path, into: Path) {
        val root = into.toAbsolutePath().normalize()
        ZipInputStream(Files.newInputStream(zip)).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                val out = root.resolve(entry.name).normalize()
                if (!out.startsWith(root)) throw IOException("Архив содержит небезопасный путь: " + entry.name)
                if (entry.isDirectory) {
                    Files.createDirectories(out)
                } else {
                    Files.createDirectories(out.parent)
                    Files.copy(input, out, StandardCopyOption.REPLACE_EXISTING)
                }
                input.closeEntry()
            }
        }
    }

    /**
     * Linux-архив llama.cpp — tar.gz; распаковываем системным tar, чтобы не тянуть
     * tar-библиотеку в runtime (research.md, п. 10). Список файлов проверяется до распаковки.
     */
    internal fun extractTarGz(archive: Path, into: Path) {
        Files.createDirectories(into)
        val entries = runTar("прочитать архив", "-tzf", archive.toString())
            .lineSequence()
            .map { it.removeSuffix("\r") }
            .filter { it.isNotBlank() }
            .toList()
        validateTarEntries(entries)
        runTar("распаковать архив", "-xzf", archive.toString(), "-C", into.toString())
    }

    /** Абсолютные пути, диск Windows и компонент «..» пишут вне каталога распаковки. */
    internal fun validateTarEntries(entries: List<String>) {
        entries.forEach { entry ->
            if (UNSAFE_TAR_ENTRY.containsMatchIn(entry.removeSuffix("/"))) {
                throw IOException("Архив содержит небезопасный путь: " + entry)
            }
        }
    }

    private fun runTar(what: String, vararg args: String): String {
        val process = try {
            ProcessBuilder(listOf("tar") + args).start()
        } catch (e: IOException) {
            throw IOException("Не удалось " + what + ": tar не найден", e)
        }
        // stderr читаем параллельно: иначе заполненный буфер останавливает tar.
        val stderr = StringBuilder()
        val reader = kotlin.concurrent.thread(isDaemon = true) {
            runCatching { stderr.append(process.errorStream.bufferedReader().readText()) }
        }
        val stdout = runCatching { process.inputStream.bufferedReader().readText() }.getOrDefault("")
        val code = process.waitFor()
        reader.join(2_000)
        if (code != 0) {
            val detail = stderr.toString().trim().ifBlank { "код " + code }.take(200)
            throw IOException("Не удалось " + what + ": " + detail)
        }
        return stdout
    }

    /** chmod +x: на Linux добавляет бит исполнения, на Windows молча ничего не делает. */
    private fun makeExecutable(file: Path) {
        if (!file.toFile().setExecutable(true, false)) {
            AppLog.w(TAG, "[MODEL] не удалось сделать исполняемым " + file)
        }
    }

    /** llama-server ищется рекурсивно: архивы llama.cpp кладут его на верхний уровень. */
    internal fun findServerBinary(name: String): Path? = runCatching {
        if (name.isBlank() || !Files.isDirectory(binDir)) return null
        var found: Path? = null
        Files.walkFileTree(binDir, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (found == null && file.fileName.toString().equals(name, ignoreCase = true)) found = file
                return FileVisitResult.CONTINUE
            }
        })
        found
    }.getOrNull()

    /**
     * Число потоков инференса: не больше половины доступных ядер, минимум 1.
     * Чистая функция — тестируется без запуска сервера.
     */
    internal fun resolveInferenceThreads(availableCores: Int, requestedThreads: Int): Int =
        maxOf(1, minOf(requestedThreads, maxOf(1, availableCores / 2)))

    /**
     * Команда запуска llama-server: контекст SERVER_CONTEXT_TOKENS токенов, чтобы диагностика
     * (до 6000 символов), системный промпт и ответ до 768 токенов помещались без обрезки;
     * потоки ограничены resolveInferenceThreads (не больше половины ядер).
     */
    internal fun serverCommand(
        exe: Path,
        model: Path,
        port: Int,
        requestedThreads: Int = Runtime.getRuntime().availableProcessors(),
    ): List<String> {
        val cores = Runtime.getRuntime().availableProcessors()
        val threads = resolveInferenceThreads(cores, requestedThreads)
        return listOf(
            exe.toString(), "-m", model.toString(),
            "--host", "127.0.0.1", "--port", port.toString(),
            "-c", SERVER_CONTEXT_TOKENS.toString(),
            "-t", threads.toString(),
            "--no-webui",
        )
    }

    /** Запуск сервера на первом свободном порту 18080…18089; повторный запуск гасит прежний. */
    suspend fun startServer(modelId: String): Int? = withContext(Dispatchers.IO) {
        stopServer()
        val build = runtime()
        val exe = findServerBinary(build.binaryName) ?: run {
            status = Status.Failed("В архиве нет " + build.binaryName)
            return@withContext null
        }
        // Linux-сборка приходит без бита исполнения после копирования/обновления.
        if (build.archiveKind == ArchiveKind.TAR_GZ) makeExecutable(exe)
        val file = modelPath(modelId)
        if (!Files.isRegularFile(file) || Files.size(file) <= 0L) {
            status = Status.Failed("Сначала скачайте модель")
            return@withContext null
        }
        val port = freePort() ?: run {
            status = Status.Failed("Нет свободного порта 18080–18089")
            return@withContext null
        }
        val command = serverCommand(exe, file, port)
        val process = try {
            ProcessBuilder(command)
                .directory(exe.parent.toFile())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(logFile.toFile()))
                .start()
        } catch (e: IOException) {
            status = Status.Failed("Локальная модель не запустилась: " + (e.message ?: e.javaClass.simpleName))
            return@withContext null
        }
        server = process
        serverPort = port
        val ready = waitHealth(port)
        if (ready) {
            server = process
            serverPort = port
            status = Status.Running(port)
            AppLog.i(TAG, "[MODEL] сервер запущен на 127.0.0.1:" + port)
            port
        } else {
            val last = lastLogLine()
            process.destroyForcibly()
            server = null
            status = Status.Failed("Локальная модель не запустилась: " + last)
            AppLog.w(TAG, "[MODEL] сервер не ответил: " + last)
            null
        }
    }

    private fun freePort(): Int? = (PORT_FIRST..PORT_LAST).firstOrNull { port ->
        try {
            ServerSocket(port).use { true }
        } catch (_: IOException) {
            false
        }
    }

    private fun waitHealth(port: Int): Boolean {
        val deadline = System.currentTimeMillis() + HEALTH_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val process = server ?: return false
            if (!process.isAlive) return false
            if (health(port)) return true
            Thread.sleep(300)
        }
        return false
    }

    private fun health(port: Int): Boolean = try {
        val connection = (URL("http://127.0.0.1:" + port + "/health").openConnection() as HttpURLConnection).apply {
            connectTimeout = 1_000
            readTimeout = 1_000
        }
        try {
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    } catch (_: Throwable) {
        false
    }

    private fun lastLogLine(): String = runCatching {
        Files.readAllLines(logFile).lastOrNull { it.isNotBlank() }?.take(160) ?: "нет журнала"
    }.getOrDefault("нет журнала")

    /**
     * Хвост журнала llama-server для карточки «Показывать процесс модели»:
     * пустая строка, если файла нет, он пуст или ошибка. Читает только последние
     * maxChars байт, а не весь файл; для небольшого файла хвост совпадает с файлом.
     */
    fun logTail(maxChars: Int = 4000): String {
        if (maxChars <= 0) return ""
        return runCatching {
            val file = logFile.toFile()
            if (!file.isFile || file.length() <= 0L) return@runCatching ""
            RandomAccessFile(file, "r").use { raf ->
                val length = raf.length()
                val start = (length - maxChars).coerceAtLeast(0L)
                val bytes = ByteArray((length - start).toInt())
                raf.seek(start)
                raf.readFully(bytes)
                String(bytes, Charsets.UTF_8)
            }
        }.getOrDefault("")
    }

    /** Остановить сервер и его дерево; ждать 3 с (вызывается и из shutdown). */
    fun stopServer() {
        val process = server ?: return
        server = null
        serverPort = 0
        runCatching {
            process.descendants().forEach { it.destroy() }
            process.destroy()
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.descendants().forEach { it.destroyForcibly() }
                process.destroyForcibly()
            }
        }
        if (status is Status.Running) status = Status.Ready
        AppLog.i(TAG, "[MODEL] сервер остановлен")
    }

    /** Удалить файл модели; работающий сервер сначала останавливается. */
    fun deleteModel(modelId: String) {
        stopServer()
        runCatching { Files.deleteIfExists(modelPath(modelId)) }
        status = Status.NotInstalled
    }

    /** Системный промпт называет ОС пользователя, а не «Windows» на всех платформах (FR-063). */
    internal fun systemPrompt(context: String, osLabel: String = Platforms.current.osLabel): String =
        "Ты помощник VPN-клиента X-BAR на " + osLabel + ". Отвечай по-русски, коротко и по делу. " +
            "Опирайся на диагностику ниже; не выдумывай факты.\n" + context

    /** Ответ модели; null — ошибка или модель не запущена (экран переходит на правила). */
    suspend fun chat(question: String, context: String, maxTokens: Int = 512): String? = withContext(Dispatchers.IO) {
        val port = serverPort
        if (port <= 0 || !running) return@withContext null
        val system = systemPrompt(context)
        val body = Json.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            buildChatRequest(system, question, maxTokens),
        )
        try {
            val connection = (URL("http://127.0.0.1:" + port + "/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5_000
                readTimeout = CHAT_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode !in 200..299) return@withContext null
                parseChatCompletion(connection.inputStream.bufferedReader().readText())
            } finally {
                connection.disconnect()
            }
        } catch (e: Throwable) {
            AppLog.w(TAG, "[MODEL] чат не ответил: " + (e.message ?: e.javaClass.simpleName))
            null
        }
    }

    internal fun buildChatRequest(system: String, question: String, maxTokens: Int = 512): JsonObject =
        Json.parseToJsonElement(
            "{\"model\":\"local\",\"temperature\":0.3,\"max_tokens\":" + maxTokens + ",\"stream\":false," +
                "\"messages\":[{\"role\":\"system\",\"content\":" + quote(system) + "}," +
                "{\"role\":\"user\",\"content\":" + quote(question) + "}]}",
        ).jsonObject

    private fun quote(text: String): String =
        "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    /** choices[0].message.content, обрезанный только по краям; null — нечитаемый ответ. */
    internal fun parseChatCompletion(json: String): String? = runCatching {
        val content = Json.parseToJsonElement(json).jsonObject
            .getValue("choices").jsonArray.first().jsonObject
            .getValue("message").jsonObject
            .getValue("content").jsonPrimitive.content
        content.trim().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
