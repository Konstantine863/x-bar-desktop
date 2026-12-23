package xbar.desktop.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import xbar.desktop.core.SubscriptionQrShare
import xbar.desktop.model.AppModel
import kotlin.math.min

private const val TEXT_QR_TITLE = "Передача подписки"
private const val TEXT_QR_INSTRUCTION =
    "Откройте «Поделиться» подпиской в X-BAR на телефоне, выберите «По QR-коду» и отсканируйте код."
private const val TEXT_QR_SAME_WIFI = "Оба устройства должны быть подключены к одной сети Wi-Fi."
private const val TEXT_QR_VALIDITY = "Код действует 15 минут и только для одного подключения."
private const val TEXT_QR_EXPIRED = "Срок действия кода истёк"
private const val TEXT_QR_NO_IP = "Не удалось определить локальный IP-адрес. Подключите компьютер к сети и обновите код."
private const val TEXT_QR_ERROR = "Ошибка сервера приёма подписки"
private const val TEXT_QR_REFRESH = "Обновить QR-код"

private data class QrSession(val payload: SubscriptionQrShare.QrPayload, val text: String)

/** Экран «Передача подписки»: QR для приёма ссылки подписки с телефона по локальной сети. */
@Composable
fun QrShareScreen(model: AppModel, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var session by remember { mutableStateOf<QrSession?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableIntStateOf(0) }

    LaunchedEffect(generation) {
        session = null
        error = null
        val ip = SubscriptionQrShare.resolveLocalIp()
        if (ip == null) {
            error = TEXT_QR_NO_IP
            return@LaunchedEffect
        }
        val opened = runCatching { SubscriptionQrShare.openServer() }.getOrElse { e ->
            error = TEXT_QR_ERROR + ": " + (e.message ?: "порт занят")
            return@LaunchedEffect
        }
        val (server, port) = opened
        val payload = SubscriptionQrShare.QrPayload(
            ip = ip,
            port = port,
            token = SubscriptionQrShare.generateToken(),
            timestamp = System.currentTimeMillis(),
        )
        session = QrSession(payload, SubscriptionQrShare.qrText(payload))
        try {
            val (result, url) = SubscriptionQrShare.receiveSubscription(server, payload)
            if (result == SubscriptionQrShare.ReceiveResult.RECEIVED && url != null) {
                model.addProvider(url)
                onBack()
            } else {
                error = if (result == SubscriptionQrShare.ReceiveResult.EXPIRED) TEXT_QR_EXPIRED else TEXT_QR_ERROR
            }
        } finally {
            runCatching { server.close() }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = colors.onSurface)
            }
            Text(
                text = TEXT_QR_TITLE,
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
        }
        Spacer(Modifier.height(12.dp))
        val current = session
        if (current != null && error == null) {
            Box(
                modifier = Modifier.fillMaxWidth().background(Color.White, MaterialTheme.shapes.large).padding(12.dp),
                contentAlignment = Alignment.Center,
            ) {
                QrCodeCanvas(current.text, Modifier.size(240.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = TEXT_QR_INSTRUCTION,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = TEXT_QR_SAME_WIFI,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = TEXT_QR_VALIDITY,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = current.payload.ip + ":" + current.payload.port,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                text = error ?: "Генерация QR-кода…",
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) colors.error else colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Button(onClick = { generation++ }) { Text(TEXT_QR_REFRESH) }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun QrCodeCanvas(text: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
    }
    Canvas(modifier) {
        val cell = min(size.width / matrix.width, size.height / matrix.height)
        val originX = (size.width - cell * matrix.width) / 2f
        val originY = (size.height - cell * matrix.height) / 2f
        drawRect(Color.White, topLeft = Offset.Zero, size = size)
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(originX + x * cell, originY + y * cell),
                        size = Size(cell + 0.5f, cell + 0.5f),
                    )
                }
            }
        }
    }
}
