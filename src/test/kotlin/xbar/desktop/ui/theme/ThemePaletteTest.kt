package xbar.desktop.ui.theme

import androidx.compose.ui.graphics.toArgb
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
}