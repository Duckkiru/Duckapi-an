package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = TerracottaPrimary,
    onPrimary = Color.White,
    primaryContainer = TerracottaContainer,
    onPrimaryContainer = OnTerracottaContainer,
    secondary = SageSuccess,
    onSecondary = Color.White,
    secondaryContainer = SageContainer,
    onSecondaryContainer = Color(0xFF0E3826),
    tertiary = AmberWarning,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = Color(0xFF472A00),
    background = WarmAlabaster,
    onBackground = EspressoInk,
    surface = PaperWhite,
    onSurface = EspressoInk,
    surfaceVariant = WarmSand,
    onSurfaceVariant = WarmSlate,
    surfaceContainerLowest = PaperWhite,
    surfaceContainerLow = WarmAlabaster,
    surfaceContainer = WarmSand,
    surfaceContainerHigh = WarmSandDeep,
    outline = WarmOutline,
    outlineVariant = Color(0xFFEAE3DA),
    error = BrickError,
    onError = Color.White,
    errorContainer = BrickContainer,
    onErrorContainer = Color(0xFF5E1212)
)

private val DarkColorScheme = darkColorScheme(
    primary = TerracottaGlow,
    onPrimary = Color(0xFF2F0D02),
    primaryContainer = TerracottaDarkContainer,
    onPrimaryContainer = Color(0xFFFFD8C9),
    secondary = Color(0xFF6CD3A4),
    onSecondary = Color(0xFF003823),
    secondaryContainer = Color(0xFF174934),
    onSecondaryContainer = Color(0xFFD5F5E5),
    tertiary = Color(0xFFF5BC66),
    onTertiary = Color(0xFF3E2400),
    tertiaryContainer = Color(0xFF5A3706),
    onTertiaryContainer = Color(0xFFFFE4BA),
    background = ObsidianBg,
    onBackground = CreamInk,
    surface = CharcoalSurface,
    onSurface = CreamInk,
    surfaceVariant = CharcoalVariant,
    onSurfaceVariant = WarmGrayInk,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalVariant,
    surfaceContainerHigh = Color(0xFF35302B),
    outline = DarkOutline,
    outlineVariant = Color(0xFF302B26),
    error = Color(0xFFFF8982),
    onError = Color(0xFF601010),
    errorContainer = Color(0xFF7B1F1F),
    onErrorContainer = Color(0xFFFFDAD6)
)

val VietChatShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VietChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = VietChatShapes,
        content = content
    )
}
