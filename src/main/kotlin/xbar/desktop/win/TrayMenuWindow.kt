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
    private val textMain = Color(0xECE8F6)
    private val textMuted = Color(0x9A93AC)
    private val textDisabled = Color(0x6E6680)
    private val textDanger = Color(0xF87171)
    private val hover = Color(0x2B2340)

    private val rowFont = Font("Segoe UI", Font.PLAIN, 13)
    private val headerFont = Font("Segoe UI", Font.BOLD, 11)

    private var window: JWindow? = null

    fun hide() {
        window?.let { runCatching { it.isVisible = false; it.dispose() } }
        window = null
    }

    fun show(anchorX: Int, anchorY: Int, items: List<TrayMenuItem>) {
        SwingUtilities.invokeLater {
            hide()
            if (items.isEmpty()) return@invokeLater
            val contentWidth = measure(items)
            val panel = MenuPanel(items, contentWidth) { item ->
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
    private fun measure(items: List<TrayMenuItem>): Int {
        val img = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.font = rowFont
        val fm = g.getFontMetrics()
        g.font = headerFont
        val hfm = g.getFontMetrics()
        val gutter = if (items.any { it.checkable }) GUTTER else 0
        var w = 0
        for (item in items) {
            if (item.separatorBefore) continue
            w = if (item.header) {
                maxOf(w, hfm.stringWidth(item.label) + (item.hint?.let { hfm.stringWidth(it) + 24 } ?: 0))
            } else {
                maxOf(w, fm.stringWidth(item.label) + gutter + INSET * 2)
            }
        }
        g.dispose()
        return (w + PAD * 2 + 8).coerceIn(180, 320)
    }

    private class MenuPanel(
        items: List<TrayMenuItem>,
        private val contentWidth: Int,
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
                    add(SeparatorRow(contentWidth))
                    h += SEP_H
                }
                if (item.header) {
                    add(HeaderRow(item, contentWidth))
                    h += HEADER_H
                } else {
                    add(Row(item, contentWidth, gutter, onPick))
                    h += ROW_H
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

    private class SeparatorRow(width: Int) : JComponent() {
        init {
            isOpaque = false
            preferredSize = Dimension(width, SEP_H)
            maximumSize = Dimension(width, SEP_H)
            alignmentX = LEFT_ALIGNMENT
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.crisp()
            g2.color = borderColor
            val y = height / 2
            g2.drawLine(INSET, y, width - INSET - 1, y)
            g2.dispose()
        }
    }

    private class HeaderRow(private val item: TrayMenuItem, width: Int) : JComponent() {
        init {
            isOpaque = false
            preferredSize = Dimension(width, HEADER_H)
            maximumSize = Dimension(width, HEADER_H)
            alignmentX = LEFT_ALIGNMENT
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.crisp()
            g2.font = headerFont
            val fm = g2.fontMetrics
            val baseline = (height - fm.height) / 2 + fm.ascent
            g2.color = textMain
            g2.drawString(item.label, INSET, baseline)
            item.hint?.let {
                g2.color = textMuted
                g2.drawString(it, width - INSET - fm.stringWidth(it), baseline)
            }
            g2.dispose()
        }
    }

    private class Row(
        private val item: TrayMenuItem,
        width: Int,
        private val gutter: Boolean,
        private val onPick: (TrayMenuItem) -> Unit,
    ) : JComponent() {
        private var hovered = false

        init {
            isOpaque = false
            preferredSize = Dimension(width, ROW_H)
            maximumSize = Dimension(width, ROW_H)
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
            g2.font = rowFont
            val fm: FontMetrics = g2.fontMetrics
            val baseline = (height - fm.height) / 2 + fm.ascent
            var x = INSET
            if (gutter) {
                if (item.checkable && item.checked) {
                    g2.color = textMain
                    g2.drawString("✓", x, baseline)
                }
                x += GUTTER
            }
            g2.color = when {
                !item.enabled -> textDisabled
                item.danger -> textDanger
                else -> textMain
            }
            g2.drawString(item.label, x, baseline)
            item.hint?.let {
                g2.color = textMuted
                g2.drawString(it, width - INSET - fm.stringWidth(it), baseline)
            }
            g2.dispose()
        }
    }
}
