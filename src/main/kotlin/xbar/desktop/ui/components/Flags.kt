package xbar.desktop.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Мини-флаг страны. Windows не рисует эмодзи-флаги (🇷🇺 превращается в «RU»),
 * поэтому флаг рисуем сами, повторяя раскладку настоящего флага: полосы,
 * скандинавский/швейцарский крест, кантон США, треугольник Чехии, юнион-джек.
 */
internal sealed interface FlagSpec

/** Горизонтальные или вертикальные полосы; weights — доли высоты/ширины. */
internal data class Stripes(
    val colors: List<Int>,
    val vertical: Boolean = false,
    val weights: List<Float>? = null,
) : FlagSpec

/** Скандинавский крест: фон, крест и необязательная обводка (Норвегия). */
internal data class Nordic(
    val bg: Int,
    val cross: Int,
    val inner: Int? = null,
    val crossThickness: Float = 0.22f,
    val innerThickness: Float = 0.11f,
) : FlagSpec

internal object Usa : FlagSpec
internal object Czech : FlagSpec
internal object Swiss : FlagSpec
internal object UnionJack : FlagSpec
internal object Turkey : FlagSpec

private const val GRAY = 0x5A5470

internal val FLAGS: Map<String, FlagSpec> = mapOf(
    "RU" to Stripes(listOf(0xFFFFFF, 0x0039A6, 0xD52B1E)),
    "PL" to Stripes(listOf(0xFFFFFF, 0xDC143C)),
    "NL" to Stripes(listOf(0xAE1C28, 0xFFFFFF, 0x21468B)),
    "DE" to Stripes(listOf(0x000000, 0xDD0000, 0xFFCE00)),
    "FI" to Nordic(bg = 0xFFFFFF, cross = 0x002F6C),
    "SE" to Nordic(bg = 0x006AA7, cross = 0xFECC02),
    "NO" to Nordic(bg = 0xBA0C2F, cross = 0xFFFFFF, inner = 0x00205B),
    "LV" to Stripes(listOf(0x9E3039, 0xFFFFFF, 0x9E3039), weights = listOf(2f, 1f, 2f)),
    "LT" to Stripes(listOf(0xFDB913, 0x006A44, 0xC1272D)),
    "EE" to Stripes(listOf(0x0072CE, 0x000000, 0xFFFFFF)),
    "KZ" to Stripes(listOf(0x00AFCA, 0xFEC50C), weights = listOf(5f, 1f)),
    "FR" to Stripes(listOf(0x002395, 0xFFFFFF, 0xED2939), vertical = true),
    "IT" to Stripes(listOf(0x009246, 0xFFFFFF, 0xCE2B37), vertical = true),
    "US" to Usa,
    "GB" to UnionJack,
    "CZ" to Czech,
    "AT" to Stripes(listOf(0xED2939, 0xFFFFFF, 0xED2939)),
    "CH" to Swiss,
    "ES" to Stripes(listOf(0xAA151B, 0xF1BF00, 0xAA151B), weights = listOf(1f, 2f, 1f)),
    "TR" to Turkey,
)

/** Коды, которые встречаются в названиях подписок словами, если эмодзи подписка не дала. */
private val KNOWN_CODES = FLAGS.keys.toList()

private val WORD_CODE = Regex("(?i)\\b(" + KNOWN_CODES.joinToString("|") + ")\\b")

/** Первый эмодзи-флаг названия (два региональных индикатора) или null. */
private fun firstFlagEmoji(text: String): String? {
    var i = 0
    while (i + 1 < text.length) {
        if (text[i] == '\uD83C' && text[i + 1] in '\uDDE6'..'\uDDFF') {
            return if (i + 3 < text.length && text[i + 2] == '\uD83C' && text[i + 3] in '\uDDE6'..'\uDDFF') {
                text.substring(i, i + 4)
            } else {
                text.substring(i, i + 2)
            }
        }
        i++
    }
    return null
}

/** Код страны для названия группы: эмодзи-флаг, иначе известное слово-код, иначе null. */
fun flagCode(name: String): String? {
    val emoji = firstFlagEmoji(name)
    if (emoji != null && emoji.length >= 4) {
        val a = emoji.codePointAt(0) - 0x1F1E6
        val b = emoji.codePointAt(2) - 0x1F1E6
        if (a in 0..25 && b in 0..25) return "" + ('A' + a) + ('A' + b)
    }
    return WORD_CODE.find(name)?.groupValues?.getOrNull(1)?.uppercase()
}

/** Название без эмодзи-флага: флаг рисуется рядом, «RU»-буквы в тексте не нужны. */
fun stripFlagEmoji(name: String): String {
    val emoji = firstFlagEmoji(name) ?: return name
    return name.replace(emoji, " ").trim().replace(Regex("\\s+"), " ")
}

internal fun flagSpec(code: String): FlagSpec = FLAGS[code] ?: Stripes(listOf(GRAY))

@Composable
fun FlagBadge(code: String, modifier: Modifier = Modifier) {
    val spec = flagSpec(code)
    Canvas(modifier.clip(RoundedCornerShape(3.dp)).width(20.dp).height(14.dp)) {
        drawFlag(spec)
    }
}

private fun DrawScope.drawFlag(spec: FlagSpec) {
    when (spec) {
        is Stripes -> drawStripes(spec)
        is Nordic -> drawNordic(spec)
        Usa -> drawUsa()
        Czech -> drawCzech()
        Swiss -> drawSwiss()
        UnionJack -> drawUnionJack()
        Turkey -> drawTurkey()
    }
}

private fun DrawScope.drawStripes(spec: Stripes) {
    val count = spec.colors.size
    val weights = spec.weights ?: List(count) { 1f }
    val total = weights.sum()
    var start = 0f
    spec.colors.forEachIndexed { index, rgb ->
        val part = weights[index] / total
        if (spec.vertical) {
            drawRect(color = rgbColor(rgb), topLeft = Offset(start * size.width, 0f), size = Size(part * size.width + 0.5f, size.height))
            start += part
        } else {
            drawRect(color = rgbColor(rgb), topLeft = Offset(0f, start * size.height), size = Size(size.width, part * size.height + 0.5f))
            start += part
        }
    }
}

private fun DrawScope.drawNordic(spec: Nordic) {
    drawRect(color = rgbColor(spec.bg))
    val t = spec.crossThickness * size.height
    val x = 0.36f * size.width
    drawRect(color = rgbColor(spec.cross), topLeft = Offset(x - t / 2, 0f), size = Size(t, size.height))
    drawRect(color = rgbColor(spec.cross), topLeft = Offset(0f, (size.height - t) / 2), size = Size(size.width, t))
    val inner = spec.inner ?: return
    val ti = spec.innerThickness * size.height
    drawRect(color = rgbColor(inner), topLeft = Offset(x - ti / 2, 0f), size = Size(ti, size.height))
    drawRect(color = rgbColor(inner), topLeft = Offset(0f, (size.height - ti) / 2), size = Size(size.width, ti))
}

private fun DrawScope.drawUsa() {
    val stripes = 13
    val stripe = size.height / stripes
    repeat(stripes) { i ->
        drawRect(
            color = rgbColor(if (i % 2 == 0) 0xB22234 else 0xFFFFFF),
            topLeft = Offset(0f, i * stripe),
            size = Size(size.width, stripe + 0.5f),
        )
    }
    drawRect(color = rgbColor(0x3C3B6E), size = Size(size.width * 0.4f, stripe * 7))
}

private fun DrawScope.drawCzech() {
    drawRect(color = rgbColor(0xFFFFFF), size = Size(size.width, size.height / 2))
    drawRect(color = rgbColor(0xD7141A), topLeft = Offset(0f, size.height / 2), size = Size(size.width, size.height / 2 + 0.5f))
    val triangle = Path().apply {
        moveTo(0f, 0f)
        lineTo(size.width / 2, size.height / 2)
        lineTo(0f, size.height)
        close()
    }
    drawPath(triangle, rgbColor(0x11457E))
}

private fun DrawScope.drawSwiss() {
    drawRect(color = rgbColor(0xD52B1E))
    val arm = size.height * 0.2f
    val length = size.height * 0.62f
    drawRect(
        color = rgbColor(0xFFFFFF),
        topLeft = Offset((size.width - length) / 2, (size.height - arm) / 2),
        size = Size(length, arm),
    )
    drawRect(
        color = rgbColor(0xFFFFFF),
        topLeft = Offset((size.width - arm) / 2, (size.height - length) / 2),
        size = Size(arm, length),
    )
}

private fun DrawScope.drawUnionJack() {
    drawRect(color = rgbColor(0x012169))
    val white = 0.24f * size.height
    val red = 0.12f * size.height
    for (d in listOf(-1f, 1f)) {
        val from = Offset(if (d < 0) 0f else size.width, 0f)
        val to = Offset(if (d < 0) size.width else 0f, size.height)
        drawLine(Color.White, from, to, strokeWidth = white)
        drawLine(rgbColor(0xC8102E), from, to, strokeWidth = red)
    }
    val vBar = 0.34f * size.height
    val vRed = 0.2f * size.height
    drawRect(Color.White, topLeft = Offset((size.width - vBar) / 2, 0f), size = Size(vBar, size.height))
    drawRect(Color.White, topLeft = Offset(0f, (size.height - vBar) / 2), size = Size(size.width, vBar))
    drawRect(rgbColor(0xC8102E), topLeft = Offset((size.width - vRed) / 2, 0f), size = Size(vRed, size.height))
    drawRect(rgbColor(0xC8102E), topLeft = Offset(0f, (size.height - vRed) / 2), size = Size(size.width, vRed))
}

private fun DrawScope.drawTurkey() {
    drawRect(color = rgbColor(0xE30A17))
    val cy = size.height / 2
    drawCircle(color = Color.White, radius = 0.3f * size.height, center = Offset(0.34f * size.width, cy))
    drawCircle(color = rgbColor(0xE30A17), radius = 0.24f * size.height, center = Offset(0.41f * size.width, cy))
    val star = Path()
    val cx = 0.64f * size.width
    val outer = 0.16f * size.height
    val inner = outer * 0.382f
    repeat(10) { i ->
        val r = if (i % 2 == 0) outer else inner
        val angle = -Math.PI / 2 + i * Math.PI / 5
        val x = cx + (r * cos(angle)).toFloat()
        val y = cy + (r * sin(angle)).toFloat()
        if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
    }
    star.close()
    drawPath(star, Color.White)
}

private fun rgbColor(rgb: Int): Color = Color(0xFF000000.toInt() or rgb)
