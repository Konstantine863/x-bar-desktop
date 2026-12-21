package xbar.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xbar.desktop.data.AppLog
import xbar.desktop.model.AppModel
import xbar.desktop.model.Features
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.Locale

private const val TAG = "Dev"
private const val DNS_HOST = "cloudflare.com"
private const val INTERNET_TEST_URL = "https://www.gstatic.com/generate_204"
private const val SPEED_TEST_URL = "https://speed.cloudflare.com/__down?bytes=10000000"
private const val LOG_COPY_LIMIT = 200 * 1024

/** Пять функций подписки из раздела «Подписка» (Android Features.NODE_LIST…UPDATE_BUTTON). */
private val FORCED_FEATURES = listOf(
    Features.NODE_LIST to "Показывать список узлов",
    Features.PROVIDER_LIST to "Показывать провайдеров",
    Features.RULE_LIST to "Показывать правила",
    Features.BANNER to "Баннер провайдера",
    Features.UPDATE_BUTTON to "Кнопка обновления",
)

private data class SpeedResult(val mbps: Double, val seconds: Double)

/**
 * Экран «Для разработчика» (порт Android DevScreen): меню, переопределения интерфейса,
 * диагностика подключения, тест скорости, функции подписки и опасный сброс настроек.
 */
@Composable
fun DevScreen(model: AppModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()

    // ponytail: Settings не хранит эти три dev-флага, а data-слой вне задачи — живут до выхода с экрана.
    var showAllFeatures by remember { mutableStateOf(false) }
    var showRawParams by remember { mutableStateOf(false) }
    var showDisabledProviders by remember { mutableStateOf(false) }
    var diagStatus by remember { mutableStateOf<String?>(null) }
    var speedRunning by remember { mutableStateOf(false) }
    var speedResult by remember { mutableStateOf<String?>(null) }
    var showResetConfirm by remember { mutableStateOf(false) }

    fun runDnsCheck() {
        scope.launch {
            val address = withContext(Dispatchers.IO) {
                runCatching { InetAddress.getByName(DNS_HOST) }
            }
            address.fold(
                onSuccess = { addr ->
                    val ip = addr.hostAddress ?: "?"
                    diagStatus = "DNS: " + DNS_HOST + " → " + ip
                    AppLog.i(TAG, "DNS: " + DNS_HOST + " -> " + ip)
                },
                onFailure = { e ->
                    diagStatus = "DNS: ошибка " + e.javaClass.simpleName
                    AppLog.e(TAG, "DNS: " + DNS_HOST + " недоступен", e)
                },
            )
            model.toast = diagStatus
        }
    }

    fun runInternetCheck() {
        scope.launch {
            val ms = withContext(Dispatchers.IO) {
                var connection: HttpURLConnection? = null
                try {
                    val conn = URL(INTERNET_TEST_URL).openConnection() as HttpURLConnection
                    connection = conn
                    conn.requestMethod = "HEAD"
                    conn.connectTimeout = 5000
                    conn.readTimeout = 5000
                    val started = System.currentTimeMillis()
                    val code = conn.responseCode
                    val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1)
                    if (code in 200..399) elapsed else null
                } catch (t: Throwable) {
                    null
                } finally {
                    connection?.disconnect()
                }
            }
            if (ms != null) {
                diagStatus = "Интернет доступен: " + ms + " мс"
                AppLog.i(TAG, "интернет: HEAD " + INTERNET_TEST_URL + " -> " + ms + " мс")
            } else {
                diagStatus = "Интернет недоступен"
                AppLog.w(TAG, "интернет: HEAD " + INTERNET_TEST_URL + " не ответил")
            }
            model.toast = diagStatus
        }
    }

    fun copyLog() {
        scope.launch {
            val text = withContext(Dispatchers.IO) { AppLog.tail(LOG_COPY_LIMIT) }
            if (text.isBlank()) {
                model.toast = "Файл лога пуст"
                return@launch
            }
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            AppLog.i(TAG, "лог скопирован в буфер: " + text.length + " символов")
            model.toast = "Лог скопирован (" + text.length + " симв.)"
        }
    }

    fun runSpeedTest() {
        if (speedRunning) return
        speedRunning = true
        speedResult = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                var connection: HttpURLConnection? = null
                try {
                    val conn = URL(SPEED_TEST_URL).openConnection() as HttpURLConnection
                    connection = conn
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    val started = System.currentTimeMillis()
                    var total = 0L
                    conn.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                        }
                    }
                    val elapsedMs = (System.currentTimeMillis() - started).coerceAtLeast(1)
                    SpeedResult(
                        mbps = total * 8.0 / (elapsedMs * 1000.0),
                        seconds = elapsedMs / 1000.0,
                    )
                } catch (t: Throwable) {
                    AppLog.e(TAG, "тест скорости: ошибка", t)
                    null
                } finally {
                    connection?.disconnect()
                }
            }
            speedRunning = false
            if (result != null) {
                val text = String.format(Locale.US, "%.1f Мбит/с · %.1f с", result.mbps, result.seconds)
                AppLog.i(TAG, "тест скорости: " + text)
                speedResult = text
            } else {
                speedResult = "Ошибка теста скорости"
            }
        }
    }

    fun resetOverrides() {
        showAllFeatures = false
        showRawParams = false
        showDisabledProviders = false
        FORCED_FEATURES.forEach { (key, _) -> model.setFeatureEnabled(key, true) }
        AppLog.i(TAG, "все переопределения сброшены")
        model.toast = "Переопределения сброшены"
    }

    ScreenScaffold(settings = model.settings, title = "Для разработчика", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TunnelSectionTitle("Меню")
            TunnelCard {
                TunnelSwitchRow(
                    title = "Показывать меню разработчика",
                    note = null,
                    checked = model.settings.devMenuEnabled,
                    onCheckedChange = { checked ->
                        model.updateSettings { s -> s.copy(devMenuEnabled = checked) }
                        AppLog.i(TAG, "меню разработчика в настройках: " + checked)
                        if (!checked) {
                            model.toast = "Меню скрыто. Верните его 10 нажатиями на «О приложении» и кодом."
                        }
                    },
                )
                TunnelSwitchRow(
                    title = "Показывать процесс модели",
                    note = "Вывод llama-server в карточке помощника (виден при включённом режиме разработчика)",
                    checked = model.settings.devShowModelProcess,
                    onCheckedChange = { checked -> model.updateSettings { s -> s.copy(devShowModelProcess = checked) } },
                )
            }

            TunnelSectionTitle("Переопределения интерфейса")
            TunnelCard {
                TunnelSwitchRow(
                    title = "Показывать все функции подписки",
                    note = null,
                    checked = showAllFeatures,
                    onCheckedChange = { showAllFeatures = it },
                )
                TunnelSwitchRow(
                    title = "Показывать сырые параметры",
                    note = null,
                    checked = showRawParams,
                    onCheckedChange = { showRawParams = it },
                )
                TunnelSwitchRow(
                    title = "Показывать отключённых провайдеров",
                    note = null,
                    checked = showDisabledProviders,
                    onCheckedChange = { showDisabledProviders = it },
                )
            }

            TunnelSectionTitle("Диагностика подключения")
            TunnelCard {
                TunnelInfoRow("Состояние", model.sessionState.label)
                TunnelInfoRow("Сервер", model.activeServer?.name ?: "—")
                TunnelInfoRow("Загружено", formatBytesRu(model.traffic.upload))
                TunnelInfoRow("Скачано", formatBytesRu(model.traffic.download))
                model.errorMessage?.let { message -> TunnelInfoRow("Ошибка", message) }
                diagStatus?.let { status ->
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedButton(onClick = ::runDnsCheck, modifier = Modifier.fillMaxWidth()) {
                    Text("Проверить DNS")
                }
                OutlinedButton(onClick = ::runInternetCheck, modifier = Modifier.fillMaxWidth()) {
                    Text("Проверить доступ в интернет")
                }
                OutlinedButton(onClick = ::copyLog, modifier = Modifier.fillMaxWidth()) {
                    Text("Скопировать лог")
                }
            }

            TunnelSectionTitle("Тест скорости")
            TunnelCard {
                Button(
                    onClick = ::runSpeedTest,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !speedRunning,
                ) {
                    Text(if (speedRunning) "Замер скорости…" else "Тест скорости")
                }
                speedResult?.let { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            TunnelSectionTitle("Подписка")
            TunnelCard {
                Text(
                    text = "Форсировать функции подписки",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                FORCED_FEATURES.forEach { (key, label) ->
                    TunnelSwitchRow(
                        title = label,
                        note = null,
                        checked = model.providers.any { it.isFeatureEnabled(key) },
                        onCheckedChange = { checked -> model.setFeatureEnabled(key, checked) },
                    )
                }
                OutlinedButton(onClick = ::resetOverrides, modifier = Modifier.fillMaxWidth()) {
                    Text("Сбросить переопределения")
                }
            }

            TunnelSectionTitle("Опасное")
            TunnelCard {
                OutlinedButton(
                    onClick = {
                        model.updateSettings { s -> s.copy(devMode = false) }
                        AppLog.i(TAG, "режим разработчика выключен")
                        model.toast = "Режим разработчика выключен"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Выключить режим разработчика")
                }
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Сбросить настройки")
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Сбросить настройки приложения?") },
            text = {
                Text("Все настройки вернутся к заводским. Подписки и сохранённые подключения останутся.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    model.resetSettings()
                    AppLog.i(TAG, "настройки сброшены к значениям по умолчанию")
                }) {
                    Text("Сбросить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Отмена")
                }
            },
        )
    }
}

/** Русские единицы для экрана Dev (на экране туннеля — латинские, см. formatBytes). */
private fun formatBytesRu(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f МБ", bytes / 1048576.0)
    bytes >= 1024 -> String.format(Locale.US, "%.1f КБ", bytes / 1024.0)
    else -> bytes.toString() + " Б"
}
