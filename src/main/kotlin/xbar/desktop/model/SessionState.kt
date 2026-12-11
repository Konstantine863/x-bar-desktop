package xbar.desktop.model

import androidx.compose.ui.graphics.Color
import java.time.Instant

/** Состояние туннеля — единственный источник правды (конституция, принцип II). */
enum class SessionState(val label: String, val color: Color) {
    Disconnected("Отключено", Color(0xFF9A93AC)),
    Connecting("Подключение…", Color(0xFFFBBF24)),
    Connected("Подключено", Color(0xFF4ADE80)),
    Reconnecting("Переподключение…", Color(0xFFFBBF24)),
    Error("Ошибка", Color(0xFFF87171)),
}

data class PingResult(
    val serverId: String,
    val ms: Int?,
    val measuredAt: Instant = Instant.now(),
)
