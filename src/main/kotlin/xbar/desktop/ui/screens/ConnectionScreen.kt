package xbar.desktop.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import xbar.desktop.model.AppModel
import xbar.desktop.model.SessionState
import xbar.desktop.model.authority
import xbar.desktop.ui.Strings
import xbar.desktop.ui.components.GradientButton
import java.util.Locale

private const val TEXT_PROTOCOL = "Протокол"
private const val TEXT_ADDRESS = "Адрес"
private const val TEXT_TLS = "TLS"
private const val TEXT_NONE = "—"
private const val TEXT_CONNECTION_ERROR = "Ошибка подключения"
private const val TEXT_ERROR_UNKNOWN = "Неизвестная ошибка"
private const val TEXT_RETRY = "Повторить"
private const val TEXT_UPLOADED = "Отправлено"
private const val TEXT_DOWNLOADED = "Получено"
private const val TEXT_TITLE = "Подключение"

/**
 * Компактный экран текущего подключения: параметры, статус с пульсирующей точкой,
 * кнопка подключения и карточка трафика.
 */
@Composable
fun ConnectionScreen(model: AppModel, onBack: () -> Unit) {
    val server = model.activeServer
    val state = model.sessionState
    val connected = state == SessionState.Connected
    val connecting = state == SessionState.Connecting

    // Таймер сессии: сбрасывается при каждом новом подключении.
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(state) {
        elapsedSeconds = 0
        while (state == SessionState.Connected || state == SessionState.Connecting) {
            delay(1000)
            elapsedSeconds += 1
        }
    }

    ScreenScaffold(
        settings = model.settings,
        title = server?.let { it.name.ifBlank { it.authority } } ?: TEXT_TITLE,
        onBack = onBack,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(color = MaterialTheme.colorScheme.surface)
                        .background(
                            brush = Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                )
                            )
                        )
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfoRow(TEXT_PROTOCOL, server?.protocol?.name ?: TEXT_NONE)
                    InfoRow(TEXT_ADDRESS, server?.authority ?: TEXT_NONE)
                    InfoRow(TEXT_TLS, server?.tls?.uppercase(Locale.getDefault())?.ifBlank { null } ?: TEXT_NONE)
                }
            }

            Spacer(Modifier.height(24.dp))

            val statusColor = state.color
            if (connected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulseDot(color = statusColor, modifier = Modifier.size(10.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = state.label,
                        style = MaterialTheme.typography.headlineSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    text = state.label,
                    style = MaterialTheme.typography.headlineSmall,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = formatDuration(elapsedSeconds),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))

            if (server != null && (connected || connecting)) {
                Button(
                    onClick = { model.disconnect() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    if (connecting) {
                        CircularSpinner(color = MaterialTheme.colorScheme.onError)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(Strings.disconnect, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                GradientButton(
                    text = if (server == null) Strings.chooseServer else Strings.connect,
                    enabled = server != null,
                    onClick = { model.toggleConnection() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (connected) {
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TrafficItem(Icons.Default.CloudUpload, TEXT_UPLOADED, formatBytes(model.traffic.upload))
                        TrafficItem(Icons.Default.CloudDownload, TEXT_DOWNLOADED, formatBytes(model.traffic.download))
                    }
                }
            }

            if (state == SessionState.Error) {
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = TEXT_CONNECTION_ERROR,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = model.errorMessage ?: TEXT_ERROR_UNKNOWN,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(
                            onClick = { model.toggleConnection() },
                            enabled = server != null,
                            shape = RoundedCornerShape(28.dp),
                        ) {
                            Text(TEXT_RETRY)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun TrafficItem(icon: ImageVector, label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(text = value, style = MaterialTheme.typography.titleMedium)
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Пульсирующая точка статуса (PulseDot эталона). */
@Composable
private fun PulseDot(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse-alpha",
    )
    Box(modifier.clip(CircleShape).background(color.copy(alpha = alpha)))
}

@Composable
private fun CircularSpinner(color: Color) {
    androidx.compose.material3.CircularProgressIndicator(
        modifier = Modifier.size(20.dp),
        strokeWidth = 2.dp,
        color = color,
    )
}

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return bytes.toString() + " B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var index = 0
    while (value >= 1024.0 && index < units.size - 1) {
        value /= 1024.0
        index++
    }
    return String.format(Locale.US, "%.1f %s", value, units[index])
}

private fun formatDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
