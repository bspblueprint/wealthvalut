package com.wealthvault.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.wealthvault.app.domain.model.AssetClass

object Brand {
    val Sapphire = Color(0xFF0E3B5C)
    val SapphireDeep = Color(0xFF082840)
    val Emerald = Color(0xFF12A27A)
    val Gold = Color(0xFFC59A2C)
    val Loss = Color(0xFFD64545)
    val Gain = Color(0xFF12A27A)
    /** Ordinary spending: neutral slate, not alarm red. Red is kept for overdue bills and spending above income. */
    val Spend = Color(0xFF6B7A90)

    val heroGradient = listOf(Color(0xFF0E3B5C), Color(0xFF125E7C), Color(0xFF12A27A))

    fun classColor(c: AssetClass): Color = when (c) {
        AssetClass.EQUITY -> Color(0xFF2E6FD8)
        AssetClass.INTL_EQUITY -> Color(0xFF7C5CD6)
        AssetClass.RETIREMENT -> Color(0xFF12A27A)
        AssetClass.DEBT -> Color(0xFF00A3BF)
        AssetClass.GOLD -> Color(0xFFD4A62A)
        AssetClass.ESOP -> Color(0xFFE0663A)
        AssetClass.REAL_ESTATE -> Color(0xFF8D6E63)
        AssetClass.CASH -> Color(0xFF5B8DB8)
        AssetClass.INSURANCE -> Color(0xFFC2185B)
        AssetClass.ALTERNATIVE -> Color(0xFF78909C)
    }
}

private val Light = lightColorScheme(
    primary = Brand.Sapphire, onPrimary = Color.White,
    primaryContainer = Color(0xFFD5E6F5), onPrimaryContainer = Brand.SapphireDeep,
    secondary = Brand.Emerald, onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F3E8), onSecondaryContainer = Color(0xFF003828),
    tertiary = Brand.Gold, onTertiary = Color.White,
    background = Color(0xFFF5F7FA), onBackground = Color(0xFF111827),
    surface = Color.White, onSurface = Color(0xFF111827),
    surfaceVariant = Color(0xFFEAEFF5), onSurfaceVariant = Color(0xFF526070),
    surfaceContainer = Color(0xFFF0F3F7), surfaceContainerHigh = Color(0xFFE9EDF2),
    outline = Color(0xFFC5CED8), outlineVariant = Color(0xFFE1E6EC),
    error = Brand.Loss,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8CC8FF), onPrimary = Color(0xFF00325A),
    primaryContainer = Color(0xFF15466B), onPrimaryContainer = Color(0xFFD5E6F5),
    secondary = Color(0xFF4FD1A5), onSecondary = Color(0xFF003828),
    secondaryContainer = Color(0xFF0B4F3C), onSecondaryContainer = Color(0xFFD3F3E8),
    tertiary = Color(0xFFE8C364),
    background = Color(0xFF0A111C), onBackground = Color(0xFFE5EAF0),
    surface = Color(0xFF111A28), onSurface = Color(0xFFE5EAF0),
    surfaceVariant = Color(0xFF1B2636), onSurfaceVariant = Color(0xFF9FB0C3),
    surfaceContainer = Color(0xFF152030), surfaceContainerHigh = Color(0xFF1B2636),
    outline = Color(0xFF3A4A5E), outlineVariant = Color(0xFF243246),
    error = Color(0xFFFF7A7A),
)

/** True-black dark theme (OLED friendly, like Kite). */
private val Black = Dark.copy(
    background = Color.Black, surface = Color(0xFF0B0B0D),
    surfaceVariant = Color(0xFF17181C), surfaceContainer = Color(0xFF111215), surfaceContainerHigh = Color(0xFF17181C),
    surfaceContainerLow = Color(0xFF08080A), surfaceContainerLowest = Color.Black,
    outlineVariant = Color(0xFF22252B),
)

private val AppTypography = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val NumberStyle = TextStyle(fontFamily = FontFamily.Default, fontFeatureSettings = "tnum")

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/** When true, all money values render masked (privacy mode). */
val LocalHideAmounts = compositionLocalOf { false }

@Composable
fun WealthVaultTheme(dark: Boolean = isSystemInDarkTheme(), black: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = when {
            dark && black -> Black
            dark -> Dark
            else -> Light
        },
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
