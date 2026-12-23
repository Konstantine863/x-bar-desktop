package xbar.desktop.ui.theme

import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemePaletteTest {
    @Test
    fun allTwentyFourThemesPresent() {
        assertEquals(24, allThemes.size)
        assertEquals(24, allThemes.map { it.name }.toSet().size)
    }

    @Test
    fun defaultIsPurpleAndDarkThemesMarked() {
        assertEquals("Фиолетовый", defaultTheme.name)
        assertTrue(allThemes.count { it.isDark } >= 5, "тёмные темы должны быть отмечены")
        assertEquals(defaultTheme, themeByName("нет такой темы"))
    }

    @Test
    fun purplePaletteMatchesAndroid() {
        val purple = allThemes.first()
        assertEquals(0xFF6750A4.toInt(), purple.primary.toArgb())
    }

    @Test
    fun textColorOverridesOnColorsAndKeepsBackground() {
        val base = darkColorScheme()
        val color = Color(0xFFB39DDB)
        val scheme = withTextColor(base, color)
        assertEquals(color, scheme.onBackground)
        assertEquals(color, scheme.onSurface)
        assertEquals(color.copy(alpha = 0.78f), scheme.onSurfaceVariant)
        assertEquals(base.background, scheme.background)
        assertEquals(base.surface, scheme.surface)
    }

    @Test
    fun noTextColorKeepsDefaultScheme() {
        val base = darkColorScheme()
        assertEquals(base, withTextColor(base, null))
    }
}
