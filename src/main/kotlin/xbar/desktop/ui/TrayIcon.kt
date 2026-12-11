package xbar.desktop.ui

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.image.BufferedImage
import org.jetbrains.skia.Image

/**
 * Пустой значок заголовка окна: Windows рисует значок AWT по умолчанию (кружку Java),
 * а он в шапке не нужен — значок продукта виден на панели задач и в трее.
 */
fun blankIcon(): BitmapPainter {
    val image = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    return BitmapPainter(image.toComposeImageBitmap())
}

/** Та же иконка как java.awt.Image — её ждёт AWT-трей (TrayApp). */
fun trayImage(): java.awt.Image {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")
        ?: ClassLoader.getSystemResourceAsStream("icon.png")
    val buffered = stream?.use { javax.imageio.ImageIO.read(it) }
    return buffered ?: java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
}

/** Иконка трея из ресурса icon.png (тот же icon.ico продукта, переведённый в PNG при сборке). */
fun trayIcon(): BitmapPainter {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")
        ?: ClassLoader.getSystemResourceAsStream("icon.png")
    val bitmap = if (stream != null) {
        stream.use { Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }
    } else {
        // Крайний случай: пустая иконка, чтобы приложение всё равно запустилось.
        val image = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        image.toComposeImageBitmap()
    }
    return BitmapPainter(bitmap)
}