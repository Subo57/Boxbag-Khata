package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class KhataSemanticColors(
    val stockIn: Color,
    val stockInContainer: Color,
    val stockOut: Color,
    val stockOutContainer: Color,
    val boxAccent: Color,
    val boxContainer: Color,
    val bagAccent: Color,
    val bagContainer: Color,
    val heroStart: Color,
    val heroEnd: Color
)

val LocalKhataColors = staticCompositionLocalOf {
    KhataSemanticColors(
        stockIn = StockInGreen,
        stockInContainer = StockInContainer,
        stockOut = StockOutRust,
        stockOutContainer = StockOutContainer,
        boxAccent = BoxAmber,
        boxContainer = BoxAmberContainer,
        bagAccent = BagTeal,
        bagContainer = BagTealContainer,
        heroStart = IndigoInk,
        heroEnd = IndigoInkLight
    )
}

private val LightColorScheme = lightColorScheme(
    primary = IndigoInk,
    onPrimary = Color.White,
    primaryContainer = IndigoContainer,
    onPrimaryContainer = IndigoInk,
    secondary = StockInGreen,
    onSecondary = Color.White,
    secondaryContainer = StockInContainer,
    onSecondaryContainer = StockInGreen,
    tertiary = BoxAmber,
    onTertiary = Color.White,
    tertiaryContainer = BoxAmberContainer,
    onTertiaryContainer = BoxAmber,
    error = StockOutRust,
    onError = Color.White,
    errorContainer = StockOutContainer,
    onErrorContainer = StockOutRust,
    background = ParchmentBg,
    onBackground = InkTextPrimary,
    surface = WarmSurface,
    onSurface = InkTextPrimary,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = InkTextSecondary,
    outline = WarmOutline,
    outlineVariant = WarmOutlineSubtle
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF9BB7E8),
    onPrimary = IndigoInk,
    primaryContainer = IndigoInkLight,
    onPrimaryContainer = Color(0xFFDCE5F5),
    secondary = StockInGreenLight,
    onSecondary = Color(0xFF003828),
    secondaryContainer = StockInContainerDark,
    onSecondaryContainer = StockInGreenLight,
    tertiary = BoxAmberLight,
    onTertiary = Color(0xFF422700),
    tertiaryContainer = BoxAmberContainerDark,
    onTertiaryContainer = BoxAmberLight,
    error = StockOutRustLight,
    onError = Color(0xFF5A1605),
    errorContainer = StockOutContainerDark,
    onErrorContainer = StockOutRustLight,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkOutline,
    outlineVariant = Color(0xFF283754)
)

private val KhataShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BoxBagKhataTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        KhataSemanticColors(
            stockIn = StockInGreenLight,
            stockInContainer = StockInContainerDark,
            stockOut = StockOutRustLight,
            stockOutContainer = StockOutContainerDark,
            boxAccent = BoxAmberLight,
            boxContainer = BoxAmberContainerDark,
            bagAccent = BagTealLight,
            bagContainer = BagTealContainerDark,
            heroStart = Color(0xFF17253F),
            heroEnd = Color(0xFF0F1B30)
        )
    } else {
        KhataSemanticColors(
            stockIn = StockInGreen,
            stockInContainer = StockInContainer,
            stockOut = StockOutRust,
            stockOutContainer = StockOutContainer,
            boxAccent = BoxAmber,
            boxContainer = BoxAmberContainer,
            bagAccent = BagTeal,
            bagContainer = BagTealContainer,
            heroStart = IndigoInk,
            heroEnd = IndigoInkLight
        )
    }

    CompositionLocalProvider(LocalKhataColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = KhataShapes,
            content = content
        )
    }
}
