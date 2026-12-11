package xbar.desktop.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import xbar.desktop.ui.theme.Theme
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private const val TWO_PI = 6.2831853f

/**
 * Звёздный фон эталона (Android StarfieldBackground.kt): 130 звёзд, Random(42),
 * цикл 8000 мс, у каждой звезды своя фаза z — звёзды летят от центра и уходят за край,
 * затем появляются в центре снова (travel = (z + progress) % 1, eased = travel²).
 */
@Composable
fun StarfieldBackground(theme: Theme, modifier: Modifier = Modifier) {
    val stars = remember {
        val random = Random(42)
        List(130) {
            val angle = random.nextFloat() * TWO_PI
            Star(
                dirX = cos(angle),
                dirY = sin(angle),
                z = random.nextFloat(),
                phase = random.nextFloat() * TWO_PI,
                twinkle = 1.5f + random.nextFloat() * 2.5f,
                sizeDp = 0.6f + random.nextFloat() * 1.8f,
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "starfield")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "star-progress",
    )
    Canvas(modifier) {
        drawRect(
            Brush.verticalGradient(
                listOf(
                    if (theme.isDark) Color(0xFF171123) else Color(0xFFFBF8FF),
                    if (theme.isDark) Color(0xFF0B0812) else Color(0xFFF1ECFA),
                )
            )
        )
        val base = if (theme.isDark) Color.White else Color(0xFF6D6680)
        val muted = if (theme.isDark) 1f else 0.45f
        val maxRadius = max(size.width, size.height) * 0.55f
        stars.forEach { star ->
            val travel = (star.z + progress) % 1f
            val eased = travel * travel
            val x = center.x + star.dirX * eased * maxRadius
            val y = center.y + star.dirY * eased * maxRadius
            val twinkle = 0.55f + 0.45f * sin(star.phase + progress * TWO_PI * star.twinkle)
            val alpha = (0.12f + 0.88f * eased) * muted * twinkle
            if (alpha <= 0.02f) return@forEach
            drawCircle(
                color = base.copy(alpha = alpha.coerceIn(0f, 0.95f)),
                radius = star.sizeDp * density * (0.35f + eased * 1.4f),
                center = Offset(x, y),
            )
        }
    }
}

private data class Star(
    val dirX: Float,
    val dirY: Float,
    val z: Float,
    val phase: Float,
    val twinkle: Float,
    val sizeDp: Float,
)
