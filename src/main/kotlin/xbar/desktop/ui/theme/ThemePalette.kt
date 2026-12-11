package xbar.desktop.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Палитра темы. Перенос один в один из Android Themes.kt (24 темы).
 * onSurfaceVariant/outline нужны M3-компонентам Compose на десктопе.
 */
data class Theme(
    val name: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val background: Color,
    val surface: Color,
    val onPrimary: Color,
    val onSecondary: Color,
    val onBackground: Color,
    val onSurface: Color,
    val error: Color = Color(0xFFB3261E),
    val isDark: Boolean = false,
    val primaryContainer: Color = primary,
    val onPrimaryContainer: Color = onPrimary,
    val surfaceVariant: Color = surface,
    val onSurfaceVariant: Color = onBackground,
    val outline: Color = onSurface.copy(alpha = 0.55f),
)

val ThPurple = Theme(
    name = "Фиолетовый",
    isDark = false,
        primary = Color(0xFF6750A4),
        secondary = Color(0xFF625B71),
        tertiary = Color(0xFF7D5260),
        background = Color(0xFFFFFBFE),
        surface = Color(0xFFFFFBFE),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1C1B1F),
        onSurface = Color(0xFF1C1B1F),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF6750A4),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFFFBFE),
        onSurfaceVariant = Color(0xFF1C1B1F),
        outline = Color(0xFF1C1B1F).copy(alpha = 0.55f)
)

val ThOcean = Theme(
    name = "Океан",
    isDark = false,
        primary = Color(0xFF006874),
        secondary = Color(0xFF37677F),
        tertiary = Color(0xFF47658F),
        background = Color(0xFFF5FDFF),
        surface = Color(0xFFF5FDFF),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF001F29),
        onSurface = Color(0xFF001F29),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF006874),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF5FDFF),
        onSurfaceVariant = Color(0xFF001F29),
        outline = Color(0xFF001F29).copy(alpha = 0.55f)
)

val ThForest = Theme(
    name = "Лес",
    isDark = false,
        primary = Color(0xFF2E7D32),
        secondary = Color(0xFF386A4F),
        tertiary = Color(0xFF4A6B3C),
        background = Color(0xFFF5FBF5),
        surface = Color(0xFFF5FBF5),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF0A1F0A),
        onSurface = Color(0xFF0A1F0A),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF2E7D32),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF5FBF5),
        onSurfaceVariant = Color(0xFF0A1F0A),
        outline = Color(0xFF0A1F0A).copy(alpha = 0.55f)
)

val ThSunset = Theme(
    name = "Закат",
    isDark = false,
        primary = Color(0xFFBF360C),
        secondary = Color(0xFF8C4B32),
        tertiary = Color(0xFF9C5A3E),
        background = Color(0xFFFFF8F5),
        surface = Color(0xFFFFF8F5),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF2B0E04),
        onSurface = Color(0xFF2B0E04),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFBF360C),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFFF8F5),
        onSurfaceVariant = Color(0xFF2B0E04),
        outline = Color(0xFF2B0E04).copy(alpha = 0.55f)
)

val ThMidnight = Theme(
    name = "Полночь",
    isDark = true,
        primary = Color(0xFFD0BCFF),
        secondary = Color(0xFFCCC2DC),
        tertiary = Color(0xFFEFB8C8),
        background = Color(0xFF141218),
        surface = Color(0xFF1C1B1F),
        onPrimary = Color(0xFF381E72),
        onSecondary = Color(0xFF332D41),
        onBackground = Color(0xFFE6E1E5),
        onSurface = Color(0xFFE6E1E5),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFD0BCFF),
        onPrimaryContainer = Color(0xFF381E72),
        surfaceVariant = Color(0xFF1C1B1F),
        onSurfaceVariant = Color(0xFFE6E1E5),
        outline = Color(0xFFE6E1E5).copy(alpha = 0.55f)
)

val ThCyber = Theme(
    name = "Кибер",
    isDark = true,
        primary = Color(0xFF00E5FF),
        secondary = Color(0xFF7C4DFF),
        tertiary = Color(0xFFFF4081),
        background = Color(0xFF0D0D1A),
        surface = Color(0xFF1A1A2E),
        onPrimary = Color(0xFF003847),
        onSecondary = Color(0xFF21005D),
        onBackground = Color(0xFFE0E0E0),
        onSurface = Color(0xFFE0E0E0),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF00E5FF),
        onPrimaryContainer = Color(0xFF003847),
        surfaceVariant = Color(0xFF1A1A2E),
        onSurfaceVariant = Color(0xFFE0E0E0),
        outline = Color(0xFFE0E0E0).copy(alpha = 0.55f)
)

val ThDesert = Theme(
    name = "Пустыня",
    isDark = false,
        primary = Color(0xFFD4A574),
        secondary = Color(0xFF8B6914),
        tertiary = Color(0xFFC08A5A),
        background = Color(0xFFFFFAF0),
        surface = Color(0xFFFFFAF0),
        onPrimary = Color(0xFF3E2723),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF2C1810),
        onSurface = Color(0xFF2C1810),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFD4A574),
        onPrimaryContainer = Color(0xFF3E2723),
        surfaceVariant = Color(0xFFFFFAF0),
        onSurfaceVariant = Color(0xFF2C1810),
        outline = Color(0xFF2C1810).copy(alpha = 0.55f)
)

val ThArctic = Theme(
    name = "Арктика",
    isDark = false,
        primary = Color(0xFF4FC3F7),
        secondary = Color(0xFF81D4FA),
        tertiary = Color(0xFFB3E5FC),
        background = Color(0xFFF0FAFF),
        surface = Color(0xFFF0FAFF),
        onPrimary = Color(0xFF002B36),
        onSecondary = Color(0xFF003347),
        onBackground = Color(0xFF0A1929),
        onSurface = Color(0xFF0A1929),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF4FC3F7),
        onPrimaryContainer = Color(0xFF002B36),
        surfaceVariant = Color(0xFFF0FAFF),
        onSurfaceVariant = Color(0xFF0A1929),
        outline = Color(0xFF0A1929).copy(alpha = 0.55f)
)

val ThRose = Theme(
    name = "Роза",
    isDark = false,
        primary = Color(0xFFAD1457),
        secondary = Color(0xFF880E4F),
        tertiary = Color(0xFFC2185B),
        background = Color(0xFFFFF0F5),
        surface = Color(0xFFFFF0F5),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF2D0A1A),
        onSurface = Color(0xFF2D0A1A),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFAD1457),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFFFF0F5),
        onSurfaceVariant = Color(0xFF2D0A1A),
        outline = Color(0xFF2D0A1A).copy(alpha = 0.55f)
)

val ThEmber = Theme(
    name = "Уголь",
    isDark = true,
        primary = Color(0xFFFF6F00),
        secondary = Color(0xFFE65100),
        tertiary = Color(0xFFFF8F00),
        background = Color(0xFF1A1A1A),
        surface = Color(0xFF242424),
        onPrimary = Color(0xFF000000),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFFE0E0E0),
        onSurface = Color(0xFFE0E0E0),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFF6F00),
        onPrimaryContainer = Color(0xFF000000),
        surfaceVariant = Color(0xFF242424),
        onSurfaceVariant = Color(0xFFE0E0E0),
        outline = Color(0xFFE0E0E0).copy(alpha = 0.55f)
)

val ThLavender = Theme(
    name = "Лаванда",
    isDark = false,
        primary = Color(0xFF7E57C2),
        secondary = Color(0xFF5E35B1),
        tertiary = Color(0xFFAA00FF),
        background = Color(0xFFF8F0FF),
        surface = Color(0xFFF8F0FF),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1A0A2E),
        onSurface = Color(0xFF1A0A2E),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF7E57C2),
        onPrimaryContainer = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF8F0FF),
        onSurfaceVariant = Color(0xFF1A0A2E),
        outline = Color(0xFF1A0A2E).copy(alpha = 0.55f)
)

val ThTerracotta = Theme(
    name = "Терракота",
    isDark = false,
        primary = Color(0xFF8D4A32),
        secondary = Color(0xFF77574E),
        tertiary = Color(0xFF6C5D2F),
        background = Color(0xFFFFF8F6),
        surface = Color(0xFFFFF8F6),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF201A18),
        onSurface = Color(0xFF201A18),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFFDBCF),
        onPrimaryContainer = Color(0xFF3A0B00),
        surfaceVariant = Color(0xFFF5DED8),
        onSurfaceVariant = Color(0xFF53433F),
        outline = Color(0xFF85736E)
)

val ThEmerald = Theme(
    name = "Изумруд",
    isDark = false,
        primary = Color(0xFF006B5B),
        secondary = Color(0xFF4A635D),
        tertiary = Color(0xFF426277),
        background = Color(0xFFF4FBF7),
        surface = Color(0xFFF4FBF7),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF161D1B),
        onSurface = Color(0xFF161D1B),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF7EF8DF),
        onPrimaryContainer = Color(0xFF00201A),
        surfaceVariant = Color(0xFFDAE5E0),
        onSurfaceVariant = Color(0xFF3F4946),
        outline = Color(0xFF6F7976)
)

val ThSakura = Theme(
    name = "Сакура",
    isDark = false,
        primary = Color(0xFF984061),
        secondary = Color(0xFF74565F),
        tertiary = Color(0xFF7C5635),
        background = Color(0xFFFFF8F8),
        surface = Color(0xFFFFF8F8),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF22191C),
        onSurface = Color(0xFF22191C),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFFD9E2),
        onPrimaryContainer = Color(0xFF3E001D),
        surfaceVariant = Color(0xFFF2DDE1),
        onSurfaceVariant = Color(0xFF514347),
        outline = Color(0xFF837377)
)

val ThGraphite = Theme(
    name = "Графит",
    isDark = true,
        primary = Color(0xFFB9C2CF),
        secondary = Color(0xFFBFC7D5),
        tertiary = Color(0xFF9EC6E0),
        background = Color(0xFF101418),
        surface = Color(0xFF181C20),
        onPrimary = Color(0xFF24303D),
        onSecondary = Color(0xFF232C36),
        onBackground = Color(0xFFE1E5EA),
        onSurface = Color(0xFFE1E5EA),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF3A4553),
        onPrimaryContainer = Color(0xFFD5E0EE),
        surfaceVariant = Color(0xFF2A3138),
        onSurfaceVariant = Color(0xFFBFC7CF),
        outline = Color(0xFF89929B)
)

val ThCopper = Theme(
    name = "Медь",
    isDark = false,
        primary = Color(0xFFB05A35),
        secondary = Color(0xFF8A5340),
        tertiary = Color(0xFF6F5B2E),
        background = Color(0xFFFFF8F5),
        surface = Color(0xFFFFF8F5),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF221A16),
        onSurface = Color(0xFF221A16),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFFDBCD),
        onPrimaryContainer = Color(0xFF3A0B00),
        surfaceVariant = Color(0xFFF5DED6),
        onSurfaceVariant = Color(0xFF53433C),
        outline = Color(0xFF85736B)
)

val ThSeaWave = Theme(
    name = "Морская волна",
    isDark = false,
        primary = Color(0xFF00696E),
        secondary = Color(0xFF4A6365),
        tertiary = Color(0xFF4F5F7D),
        background = Color(0xFFF4FBFB),
        surface = Color(0xFFF4FBFB),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF161D1E),
        onSurface = Color(0xFF161D1E),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF6FF6FE),
        onPrimaryContainer = Color(0xFF002022),
        surfaceVariant = Color(0xFFDAE4E5),
        onSurfaceVariant = Color(0xFF3F4849),
        outline = Color(0xFF6F797A)
)

val ThMandarin = Theme(
    name = "Мандарин",
    isDark = false,
        primary = Color(0xFF8B4F00),
        secondary = Color(0xFF735A3E),
        tertiary = Color(0xFF59633A),
        background = Color(0xFFFFF8F3),
        surface = Color(0xFFFFF8F3),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1F1B16),
        onSurface = Color(0xFF1F1B16),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFFDCBE),
        onPrimaryContainer = Color(0xFF2C1600),
        surfaceVariant = Color(0xFFF1E0CF),
        onSurfaceVariant = Color(0xFF51453A),
        outline = Color(0xFF837468)
)

val ThSteel = Theme(
    name = "Сталь",
    isDark = false,
        primary = Color(0xFF3F5F7F),
        secondary = Color(0xFF535F70),
        tertiary = Color(0xFF6B5778),
        background = Color(0xFFF8F9FF),
        surface = Color(0xFFF8F9FF),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF191C20),
        onSurface = Color(0xFF191C20),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFD2E4FF),
        onPrimaryContainer = Color(0xFF001D34),
        surfaceVariant = Color(0xFFDDE3EA),
        onSurfaceVariant = Color(0xFF41474D),
        outline = Color(0xFF72787E)
)

val ThCobalt = Theme(
    name = "Кобальт",
    isDark = false,
        primary = Color(0xFF254EDB),
        secondary = Color(0xFF5A5D72),
        tertiary = Color(0xFF77536D),
        background = Color(0xFFF9F9FF),
        surface = Color(0xFFF9F9FF),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1A1B21),
        onSurface = Color(0xFF1A1B21),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFDCE1FF),
        onPrimaryContainer = Color(0xFF001454),
        surfaceVariant = Color(0xFFE2E1EC),
        onSurfaceVariant = Color(0xFF45464F),
        outline = Color(0xFF767680)
)

val ThKhaki = Theme(
    name = "Хаки",
    isDark = false,
        primary = Color(0xFF5F6142),
        secondary = Color(0xFF5F6058),
        tertiary = Color(0xFF3F6563),
        background = Color(0xFFF9FAEF),
        surface = Color(0xFFF9FAEF),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF1B1D16),
        onSurface = Color(0xFF1B1D16),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFE4E6BF),
        onPrimaryContainer = Color(0xFF1B1D05),
        surfaceVariant = Color(0xFFE3E4D5),
        onSurfaceVariant = Color(0xFF46483C),
        outline = Color(0xFF76786A)
)

val ThAurora = Theme(
    name = "Полярное сияние",
    isDark = true,
        primary = Color(0xFF7EF0C5),
        secondary = Color(0xFF8ED4FF),
        tertiary = Color(0xFFD8B4FF),
        background = Color(0xFF071318),
        surface = Color(0xFF101C21),
        onPrimary = Color(0xFF00382A),
        onSecondary = Color(0xFF00344A),
        onBackground = Color(0xFFD9E4E8),
        onSurface = Color(0xFFD9E4E8),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFF00513E),
        onPrimaryContainer = Color(0xFF9BFDD4),
        surfaceVariant = Color(0xFF243238),
        onSurfaceVariant = Color(0xFFBECBD1),
        outline = Color(0xFF88959B)
)

val ThCherry = Theme(
    name = "Вишня",
    isDark = false,
        primary = Color(0xFF9B1B3F),
        secondary = Color(0xFF74565D),
        tertiary = Color(0xFF7B5634),
        background = Color(0xFFFFF8F8),
        surface = Color(0xFFFFF8F8),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF22191B),
        onSurface = Color(0xFF22191B),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFFFD9DF),
        onPrimaryContainer = Color(0xFF3F0016),
        surfaceVariant = Color(0xFFF2DDE0),
        onSurfaceVariant = Color(0xFF514346),
        outline = Color(0xFF837376)
)

val ThFog = Theme(
    name = "Туман",
    isDark = false,
        primary = Color(0xFF56636B),
        secondary = Color(0xFF5A6068),
        tertiary = Color(0xFF6A5D7C),
        background = Color(0xFFF7FAFC),
        surface = Color(0xFFF7FAFC),
        onPrimary = Color(0xFFFFFFFF),
        onSecondary = Color(0xFFFFFFFF),
        onBackground = Color(0xFF191C1E),
        onSurface = Color(0xFF191C1E),
        error = Color(0xFFB3261E),
        primaryContainer = Color(0xFFD9E6EF),
        onPrimaryContainer = Color(0xFF111E26),
        surfaceVariant = Color(0xFFDDE3E8),
        onSurfaceVariant = Color(0xFF41474B),
        outline = Color(0xFF71787C)
)

val allThemes: List<Theme> = listOf(
    ThPurple,
    ThOcean,
    ThForest,
    ThSunset,
    ThMidnight,
    ThCyber,
    ThDesert,
    ThArctic,
    ThRose,
    ThEmber,
    ThLavender,
    ThTerracotta,
    ThEmerald,
    ThSakura,
    ThGraphite,
    ThCopper,
    ThSeaWave,
    ThMandarin,
    ThSteel,
    ThCobalt,
    ThKhaki,
    ThAurora,
    ThCherry,
    ThFog
)

/** Умолчание — «Фиолетовый», как в Android. */
val defaultTheme: Theme = allThemes.first()

fun themeByName(name: String?): Theme = allThemes.firstOrNull { it.name == name } ?: defaultTheme
