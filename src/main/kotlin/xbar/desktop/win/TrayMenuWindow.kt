package xbar.desktop.win

import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JWindow
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder
import kotlin.math.roundToInt

/**
 * Пункт меню трея. Нативное AWT-меню нельзя оформить, поэтому пункты рисуем сами.
 */
data class TrayMenuItem(
    val label: String,
    val hint: String? = null,
    val enabled: Boolean = true,
    val checked: Boolean = false,
    val checkable: Boolean = false,
    val danger: Boolean = false,
    val header: Boolean = false,
    val separatorBefore: Boolean = false,
    val onClick: () -> Unit = {},
)

/** Оформление меню трея из настроек: цвет текста (ARGB) и масштаб шрифта. */
data class TrayMenuStyle(
    val textColor: Int? = null,
    val fontScale: Float = 1f,
)

/** Всплывающее меню трея в палитре приложения: своё окно вместо нативного PopupMenu. */
object TrayMenuWindow {
    private const val RADIUS = 14
    private const val SHADOW = 8
    private const val PAD = 6
    /** Чёткий текст без «мыла» на масштабированных экранах. */
    private fun Graphics2D.crisp() {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        // На прозрачном JWindow субпиксельный LCD-AA даёт цветные каймы и «мыло»;
        // обычное градационное сглаживание на Windows-масштабировании остаётся чётким.
        setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF)
    }
    private const val ROW_H = 34
    private const val HEADER_H = 28
    private const val SEP_H = 9
    private const val INSET = 10
    private const val GUTTER = 16

    private val bg = Color(0x1B1725)
    private val borderColor = Color(0x3C3450)
    private val defaultTextMain = Color(0xECE8F6)
    private val defaultTextMuted = Color(0x9A93AC)
    private val defaultTextDisabled = Color(0x6E6680)
    private val textDanger = Color(0xF87171)
    private val hover = Color(0x2B2340)

    private class Metrics(style: TrayMenuStyle) {
        val scale = style.fontScale.coerceIn(0.8f, 1.5f)
        val rowFont = Font("Segoe UI", Font.PLAIN, (13 * scale).roundToInt().coerceAtLeast(9))
        val headerFont = Font("Segoe UI", Font.BOLD, (11 * scale).roundToInt().coerceAtLeast(8))
        val rowH = (ROW_H * scale).roundToInt()
        val headerH = (HEADER_H * scale).roundToInt()
        val sepH = (SEP_H * scale).roundToInt()
        val inset = (INSET * scale).roundToInt()
        val gutter = (GUTTER * scale).roundToInt()
        val textMain = style.textColor?.let { Color(it, true) } ?: defaultTextMain
        val textMuted = style.textColor?.let { mix(it, 0.72f) } ?: defaultTextMuted
        val textDisabled = style.textColor?.let { mix(it, 0.42f) } ?: defaultTextDisabled

        private fun mix(argb: Int, factor: Float): Color {
            val base = Color(argb, true)
            return Color(
                (bg.red + (base.red - bg.red) * factor).roundToInt().coerceIn(0, 255),
                (bg.green + (base.green - bg.green) * factor).roundToInt().coerceIn(0, 255),
                (bg.blue + (base.blue - bg.blue) * factor).roundToInt().coerceIn(0, 255),
                255,
            )
        }
    }

    private var window: JWindow? = null

    fun hide() {
        window?.let { runCatching { it.isVisible = false; it.dispose() } }
        window = null
    }

    fun show(
        anchorX: Int,
        anchorY: Int,
        items: List<TrayMenuItem>,
        style: TrayMenuStyle = TrayMenuStyle(),
    ) {
        SwingUtilities.invokeLater {
            hide()
            if (items.isEmpty()) return@invokeLater
            val metrics = Metrics(style)
            val contentWidth = measure(items, metrics)
            val panel = MenuPanel(items, contentWidth, metrics) { item ->
                hide()
                item.onClick()
            }
            val width = contentWidth + SHADOW * 2
            panel.preferredSize = Dimension(width, panel.preferredHeight)
            val win = JWindow()
            runCatching { win.background = Color(0, 0, 0, 0) }
            win.contentPane = panel
            win.isAlwaysOnTop = true
            win.addWindowFocusListener(object : WindowAdapter() {
                override fun windowLostFocus(e: WindowEvent) { hide() }
            })
            val size = panel.preferredSize
            val area = workArea(anchorX, anchorY)
            val x = (anchorX - size.width + 12)
                .coerceIn(area.x + 4, (area.x + area.width - size.width - 4).coerceAtLeast(area.x + 4))
            val y = (anchorY - size.height - 12)
                .coerceIn(area.y + 4, (area.y + area.height - size.height - 4).coerceAtLeast(area.y + 4))
            win.setBounds(x, y, size.width, size.height)
            window = win
            win.isVisible = true
            win.toFront()
            win.requestFocus()
        }
    }

    private fun workArea(x: Int, y: Int): Rectangle {
        val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
        val device = ge.screenDevices.firstOrNull { it.defaultConfiguration.bounds.contains(x, y) }
            ?: ge.screenDevices.first()
        val bounds = device.defaultConfiguration.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(device.defaultConfiguration)
        return Rectangle(
            bounds.x + insets.left,
            bounds.y + insets.top,
            bounds.width - insets.left - insets.right,
            bounds.height - insets.top - insets.bottom,
        )
    }

    /** Ширина содержимого без полей тени. */
    private fun measure(items: List<TrayMenuItem>, metrics: Metrics): Int {
        val img = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.font = metrics.rowFont
        val fm = g.getFontMetrics()
        g.font = metrics.headerFont
        val hfm = g.getFontMetrics()
        val gutter = if (items.any { it.checkable }) metrics.gutter else 0
        var w = 0
        for (item in items) {
            if (item.separatorBefore) continue
            w = if (item.header) {
                maxOf(w, hfm.stringWidth(item.label) + (item.hint?.let { hfm.stringWidth(it) + 24 } ?: 0))
            } else {
                maxOf(w, fm.stringWidth(item.label) + gutter + metrics.inset * 2)
            }
        }
        g.dispose()
        val minWidth = (180 * metrics.scale).roundToInt()
        val maxWidth = (320 * metrics.scale).roundToInt()
        return (w + (PAD + 4) * 2).coerceIn(minWidth, maxWidth)
    }

    private class MenuPanel(
        items: List<TrayMenuItem>,
        private val contentWidth: Int,
        private val metrics: Metrics,
        private val onPick: (TrayMenuItem) -> Unit,
    ) : JPanel() {
        private val gutter = items.any { it.checkable }

        var preferredHeight = 0
            private set

        init {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = EmptyBorder(SHADOW + PAD, SHADOW + PAD, SHADOW + PAD, SHADOW + PAD)
            var h = SHADOW * 2 + PAD * 2
            for (item in items) {
                if (item.separatorBefore) {
                    add(SeparatorRow(contentWidth, metrics))
                    h += metrics.sepH
                }
                if (item.header) {
                    add(HeaderRow(item, contentWidth, metrics))
                    h += metrics.headerH
                } else {
                    add(Row(item, contentWidth, gutter, metrics, onPick))
                    h += metrics.rowH
                }
            }
            preferredHeight = h
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            // Мягкая тень: несколько полупрозрачных скруглений под карточкой.
            for (i in 0 until SHADOW) {
                g2.color = Color(0, 0, 0, 7)
                val spread = RADIUS + SHADOW - i
                g2.fillRoundRect(i, i, width - i * 2 - 1, height - i * 2 - 1, spread, spread)
            }
            val cardWidth = width - SHADOW * 2
            val cardHeight = height - SHADOW * 2
            g2.color = bg
            g2.fillRoundRect(SHADOW, SHADOW, cardWidth - 1, cardHeight - 1, RADIUS, RADIUS)
            g2.color = borderColor
            g2.drawRoundRect(SHADOW, SHADOW, cardWidth - 1, cardHeight - 1, RADIUS, RADIUS)
            g2.dispose()
        }
    }

    private class SeparatorRow(width: Int, private val metrics: Metrics) : JComponent() {
        init {
            isOpaque = false
            preferredSize = Dimension(width, metrics.sepH)
            maximumSize = Dimension(width, metrics.sepH)
            alignmentX = LEFT_ALIGNMENT
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.crisp()
            g2.color = borderColor
            val y = height / 2
            g2.drawLine(metrics.inset, y, width - metrics.inset - 1, y)
            g2.dispose()
        }
    }

    private class HeaderRow(
        private val item: TrayMenuItem,
        width: Int,
        private val metrics: Metrics,
    ) : JComponent() {
        init {
            isOpaque = false
            preferredSize = Dimension(width, metrics.headerH)
            maximumSize = Dimension(width, metrics.headerH)
            alignmentX = LEFT_ALIGNMENT
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.crisp()
            g2.font = metrics.headerFont
            val fm = g2.fontMetrics
            val baseline = (height - fm.height) / 2 + fm.ascent
            g2.color = metrics.textMain
            g2.drawString(item.label, metrics.inset, baseline)
            item.hint?.let {
                g2.color = metrics.textMuted
                g2.drawString(it, width - metrics.inset - fm.stringWidth(it), baseline)
            }
            g2.dispose()
        }
    }

    private class Row(
        private val item: TrayMenuItem,
        width: Int,
        private val gutter: Boolean,
        private val metrics: Metrics,
        private val onPick: (TrayMenuItem) -> Unit,
    ) : JComponent() {
        private var hovered = false

        init {
            isOpaque = false
            preferredSize = Dimension(width, metrics.rowH)
            maximumSize = Dimension(width, metrics.rowH)
            alignmentX = LEFT_ALIGNMENT
            cursor = if (item.enabled) {
                Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            } else {
                Cursor.getDefaultCursor()
            }
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) {
                    if (item.enabled) {
                        hovered = true
                        repaint()
                    }
                }

                override fun mouseExited(e: MouseEvent) {
                    hovered = false
                    repaint()
                }

                override fun mouseClicked(e: MouseEvent) {
                    if (item.enabled) onPick(item)
                }
            })
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.crisp()
            if (hovered) {
                g2.color = hover
                g2.fillRoundRect(2, 1, width - 5, height - 3, 10, 10)
            }
            g2.font = metrics.rowFont
            val fm: FontMetrics = g2.fontMetrics
            val baseline = (height - fm.height) / 2 + fm.ascent
            var x = metrics.inset
            if (gutter) {
                if (item.checkable && item.checked) {
                    g2.color = metrics.textMain
                    g2.drawString("✓", x, baseline)
                }
                x += metrics.gutter
            }
            g2.color = when {
                !item.enabled -> metrics.textDisabled
                item.danger -> textDanger
                else -> metrics.textMain
            }
            g2.drawString(item.label, x, baseline)
            item.hint?.let {
                g2.color = metrics.textMuted
                g2.drawString(it, width - metrics.inset - fm.stringWidth(it), baseline)
            }
            g2.dispose()
        }
    }
}
