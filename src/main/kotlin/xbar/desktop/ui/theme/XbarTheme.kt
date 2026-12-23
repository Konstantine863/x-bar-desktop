package xbar.desktop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import xbar.desktop.data.Settings

/** Цвета текста главного экрана и меню: null = как в теме, иначе фиксированный цвет пресета. */
val LocalTextColorMain = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }
val LocalTextColorMenu = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }
val LocalDefaultTextColor = androidx.compose.runtime.staticCompositionLocalOf<Color?> { null }

/** 9 пресетов TextColorSelector эталона (null — «как в теме»). */
val textColorPresets: List<Pair<String, Long?>> = listOf(
    "Как в теме" to null,
    "Белый" to 0xFFFFFFFF,
    "Чёрный" to 0xFF121212,
    "Серый" to 0xFFBDBDBD,
    "Лиловый" to 0xFFB39DDB,
    "Голубой" to 0xFF90CAF9,
    "Зелёный" to 0xFFA5D6A7,
    "Янтарный" to 0xFFFFCC80,
    "Розовый" to 0xFFF48FB1,
)

fun textColorOf(argb: Long?): Color? = argb?.let { Color(it) }

/** Пользовательский цвет шрифта: основной текст и подписи, фон не трогаем (как в Android Theme.kt). */
internal fun withTextColor(scheme: ColorScheme, color: Color?): ColorScheme {
    if (color == null) return scheme
    return scheme.copy(
        onBackground = color,
        onSurface = color,
        onSurfaceVariant = color.copy(alpha = 0.78f),
    )
}

/** Цвет текста главного экрана: пресет «Цвет шрифта на главной странице» или цвет темы. */
@Composable
fun mainTextColor(fallback: Color = MaterialTheme.colorScheme.onSurface): Color =
    LocalTextColorMain.current ?: fallback

/** Цвет текста меню: пресет «Цвет шрифта в меню» или цвет темы. */
@Composable
fun menuTextColor(fallback: Color = MaterialTheme.colorScheme.onSurface): Color =
    LocalTextColorMenu.current ?: fallback

/** Текущая палитра: тема из настроек, тёмная/светлая по dark_theme. */
@Composable
fun settingsTheme(settings: Settings, systemDark: Boolean = isSystemInDarkTheme()): Theme {
    val base = remember(settings.theme) { themeByName(settings.theme) }
    val dark = settings.darkTheme || (base.isDark && systemDark)
    return remember(base, dark) {
        if (dark) base.copy(
            // isDark обязателен: по нему StarfieldBackground и прочие выбирают светлую/тёмную палитру.
            isDark = true,
            background = if (base.isDark) base.background else Color(0xFF141218),
            surface = if (base.isDark) base.surface else Color(0xFF1D1B20),
            // Светлая палитра в тёмном режиме: вторичные цвета тоже обязаны быть светлыми,
            // иначе onSurfaceVariant (подписи, подсказки, диалоги) рисуется тёмным по тёмному.
            surfaceVariant = if (base.isDark) base.surfaceVariant else Color(0xFF2B2930),
            onBackground = if (base.isDark) base.onBackground else Color(0xFFE6E0E9),
            onSurface = if (base.isDark) base.onSurface else Color(0xFFE6E0E9),
            onSurfaceVariant = if (base.isDark) base.onSurfaceVariant else Color(0xFFCAC4D0),
            outline = if (base.isDark) base.outline else Color(0xFF938F99),
        ) else base
    }
}

@Composable
fun XbarTheme(settings: Settings, content: @Composable () -> Unit) {
    val theme = settingsTheme(settings)
    val baseScheme = if (settings.darkTheme || theme.isDark) {
        darkColorScheme(
            primary = theme.primary,
            onPrimary = theme.onPrimary,
            primaryContainer = theme.primaryContainer,
            onPrimaryContainer = theme.onPrimaryContainer,
            secondary = theme.secondary,
            onSecondary = theme.onSecondary,
            tertiary = theme.tertiary,
            background = theme.background,
            onBackground = theme.onBackground,
            surface = theme.surface,
            onSurface = theme.onSurface,
            surfaceVariant = theme.surfaceVariant,
            onSurfaceVariant = theme.onSurfaceVariant,
            outline = theme.outline,
            error = theme.error,
        )
    } else {
        lightColorScheme(
            primary = theme.primary,
            onPrimary = theme.onPrimary,
            primaryContainer = theme.primaryContainer,
            onPrimaryContainer = theme.onPrimaryContainer,
            secondary = theme.secondary,
            onSecondary = theme.onSecondary,
            tertiary = theme.tertiary,
            background = theme.background,
            onBackground = theme.onBackground,
            surface = theme.surface,
            onSurface = theme.onSurface,
            surfaceVariant = theme.surfaceVariant,
            onSurfaceVariant = theme.onSurfaceVariant,
            outline = theme.outline,
            error = theme.error,
        )
    }
    val scheme = withTextColor(baseScheme, textColorOf(settings.textColorMenu?.toLongOrNull(16)))
    val density = LocalDensity.current
    val scaled = remember(density, settings.fontScale) {
        Density(density.density, density.fontScale * settings.fontScale)
    }
    CompositionLocalProvider(
        LocalTextColorMain provides textColorOf(settings.textColorMain?.toLongOrNull(16)),
        LocalTextColorMenu provides textColorOf(settings.textColorMenu?.toLongOrNull(16)),
        LocalDefaultTextColor provides baseScheme.onBackground,
    ) {
        MaterialTheme(colorScheme = scheme) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides scaled) {
                content()
            }
        }
    }
}
