package xbar.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xbar.desktop.data.AppLog
import xbar.desktop.model.AppModel
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/** Сколько последних байт файла показываем и отдаём в буфер обмена. */
private const val TAIL_BYTES = 64 * 1024
private const val COPY_BYTES = 200 * 1024

/** Интервал обновления живого просмотра и предел строк в памяти. */
private const val REFRESH_MS = 700L
private const val MAX_LINES = 2000
private const val EMPTY_LOGS_TEXT = "Логи пусты. Запустите подключение или включите подробные логи"

/**
 * Экран «Логи» (порт Android LogsScreen): режим подробного логирования, живой просмотр app.log,
 * копирование и очистка. Размер шрифта 11/15 sp масштабируется темой через settings.fontScale.
 */
@Composable
fun LogsScreen(model: AppModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val logFile = remember { AppLog.file().toFile() }
    val listState = rememberLazyListState()

    var lines by remember { mutableStateOf<List<String>>(emptyList()) }

    suspend fun refreshLogs() {
        val tail = withContext(Dispatchers.IO) { readTailLines(logFile, TAIL_BYTES) }
            .takeLast(MAX_LINES)
        if (tail != lines) {
            lines = tail
            if (tail.isNotEmpty()) listState.scrollToItem(tail.lastIndex)
        }
    }

    fun copyLogs() {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                readTailLines(logFile, COPY_BYTES).joinToString("\n")
            }
            if (text.isBlank()) {
                model.toast = EMPTY_LOGS_TEXT
                return@launch
            }
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            model.toast = "Лог скопирован в буфер обмена"
            AppLog.d("Logs", "лог скопирован в буфер обмена (" + text.length + " символов)")
        }
    }

    fun clearLogs() {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    Files.write(
                        logFile.toPath(),
                        ByteArray(0),
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                    )
                }
            }
            lines = emptyList()
            AppLog.d("Logs", "файл лога очищен пользователем")
            model.toast = "Лог очищен"
        }
    }

    fun onVerboseChange(enabled: Boolean) {
        model.updateSettings { s -> s.copy(verboseLogging = enabled) }
        AppLog.verbose = enabled
        AppLog.d("Logs", "подробное логирование: " + if (enabled) "включено" else "выключено")
    }

    // Живой просмотр: обновляем хвост лога и держим прокрутку внизу.
    LaunchedEffect(Unit) {
        AppLog.verbose = model.settings.verboseLogging
        while (isActive) {
            refreshLogs()
            delay(REFRESH_MS)
        }
    }

    ScreenScaffold(settings = model.settings, title = "Логи", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Подробные логи (verbose)",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = model.settings.verboseLogging,
                        onCheckedChange = ::onVerboseChange,
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text("Хранить журнал", style = MaterialTheme.typography.bodyLarge)
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(1, 3, 7, 14, 30).forEach { days ->
                            FilterChip(
                                selected = model.settings.logRetentionDays == days,
                                onClick = {
                                    model.updateSettings { s -> s.copy(logRetentionDays = days) }
                                    AppLog.setRetentionDays(days)
                                    model.toast = "Журнал хранится $days дн."
                                },
                                label = { Text("$days д") },
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scope.launch { refreshLogs() } }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Обновить")
                }
                OutlinedButton(onClick = ::copyLogs, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Копировать")
                }
                OutlinedButton(onClick = ::clearLogs, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Очистить")
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                if (lines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = EMPTY_LOGS_TEXT,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        items(lines.size) { index ->
                            Text(
                                text = lines[index],
                                modifier = Modifier.fillMaxWidth(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Последние [maxBytes] байт файла как строки UTF-8. Первая (обрезанная) строка отбрасывается,
 * если чтение началось не с начала файла.
 */
private fun readTailLines(file: File, maxBytes: Int): List<String> {
    if (!file.exists() || file.length() == 0L) return emptyList()
    return runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            val start = (length - maxBytes).coerceAtLeast(0L)
            raf.seek(start)
            val size = (length - start).toInt()
            val bytes = ByteArray(size)
            var read = 0
            while (read < size) {
                val chunk = raf.read(bytes, read, size - read)
                if (chunk < 0) break
                read += chunk
            }
            var text = String(bytes, 0, read, Charsets.UTF_8)
            if (start > 0L) {
                val newline = text.indexOf('\n')
                text = if (newline >= 0) text.substring(newline + 1) else ""
            }
            text.split('\n')
                .map { it.trimEnd('\r') }
                .filter { it.isNotEmpty() }
        }
    }.getOrDefault(emptyList())
}
