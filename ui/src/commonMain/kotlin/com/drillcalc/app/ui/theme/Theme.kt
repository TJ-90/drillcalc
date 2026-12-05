package com.drillcalc.app.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Colours follow Apple's semantic system palette (Human Interface Guidelines → Color),
 * with separate light and dark values, so the app reads like a native iOS utility.
 */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val background: Color,        // systemGroupedBackground
    val card: Color,              // secondarySystemGroupedBackground
    val cardRaised: Color,        // tertiarySystemGroupedBackground
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,              // tertiarySystemFill
    val accent: Color,
    val red: Color,
    val orange: Color,
    val yellow: Color,
    val green: Color,
    val mint: Color,
    val teal: Color,
    val cyan: Color,
    val blue: Color,
    val indigo: Color,
    val purple: Color,
    val pink: Color,
    val brown: Color,
    val gray: Color,
    val steel: Color,
)

val LightColors = AppColors(
    isDark = false,
    background = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    cardRaised = Color(0xFFF2F2F7),
    label = Color(0xFF000000),
    secondaryLabel = Color(0x993C3C43),
    tertiaryLabel = Color(0x4D3C3C43),
    separator = Color(0x4A3C3C43),
    fill = Color(0x1F767680),
    accent = Color(0xFF007AFF),
    red = Color(0xFFFF3B30),
    orange = Color(0xFFFF9500),
    yellow = Color(0xFFFFCC00),
    green = Color(0xFF34C759),
    mint = Color(0xFF00C7BE),
    teal = Color(0xFF30B0C7),
    cyan = Color(0xFF32ADE6),
    blue = Color(0xFF007AFF),
    indigo = Color(0xFF5856D6),
    purple = Color(0xFFAF52DE),
    pink = Color(0xFFFF2D55),
    brown = Color(0xFFA2845E),
    gray = Color(0xFF8E8E93),
    steel = Color(0xFF636366),
)

val DarkColors = AppColors(
    isDark = true,
    background = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    cardRaised = Color(0xFF2C2C2E),
    label = Color(0xFFFFFFFF),
    secondaryLabel = Color(0x99EBEBF5),
    tertiaryLabel = Color(0x4DEBEBF5),
    separator = Color(0x99545458),
    fill = Color(0x3D767680),
    accent = Color(0xFF0A84FF),
    red = Color(0xFFFF453A),
    orange = Color(0xFFFF9F0A),
    yellow = Color(0xFFFFD60A),
    green = Color(0xFF30D158),
    mint = Color(0xFF63E6E2),
    teal = Color(0xFF40C8E0),
    cyan = Color(0xFF64D2FF),
    blue = Color(0xFF0A84FF),
    indigo = Color(0xFF5E5CE6),
    purple = Color(0xFFBF5AF2),
    pink = Color(0xFFFF375F),
    brown = Color(0xFFAC8E68),
    gray = Color(0xFF8E8E93),
    steel = Color(0xFFAEAEB2),
)

/** Apple's Dynamic Type "Large" text styles, mapped to sp. Numbers use tabular figures. */
object AppType {
    private val base = TextStyle(fontFamily = FontFamily.Default)
    private const val TNUM = "tnum"

    val largeTitle = base.copy(fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
    val title1 = base.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
    val title2 = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp)
    val title3 = base.copy(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
    val headline = base.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = base.copy(fontSize = 17.sp, lineHeight = 22.sp)
    val callout = base.copy(fontSize = 16.sp, lineHeight = 21.sp)
    val subhead = base.copy(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = base.copy(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = base.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val caption2 = base.copy(fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.06.sp)

    val numberBody = body.copy(fontFeatureSettings = TNUM)
    val numberHeadline = headline.copy(fontFeatureSettings = TNUM)
    val numberTitle = title2.copy(fontFeatureSettings = TNUM)
    val numberHero = base.copy(
        fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-0.8).sp, fontFeatureSettings = TNUM,
    )
    val numberLarge = base.copy(
        fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp, fontFeatureSettings = TNUM,
    )
    val numberTile = base.copy(
        fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp, fontFeatureSettings = TNUM,
    )
}

object Dimens {
    val screenPadding = 16.dp
    val groupRadius = 12.dp
    val tileRadius = 22.dp
    val rowMinHeight = 46.dp
}

val LocalAppColors = staticCompositionLocalOf { LightColors }

object Theme {
    val colors: AppColors
        @Composable get() = LocalAppColors.current
}

enum class ThemeMode(val label: String) { SYSTEM("Auto"), LIGHT("Light"), DARK("Dark") }

/** Whether the app is dark: the user's choice, or the phone's while it is on Auto. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun mix(a: AppColors, b: AppColors, t: Float): AppColors = AppColors(
    isDark = t > 0.5f,
    background = lerp(a.background, b.background, t),
    card = lerp(a.card, b.card, t),
    cardRaised = lerp(a.cardRaised, b.cardRaised, t),
    label = lerp(a.label, b.label, t),
    secondaryLabel = lerp(a.secondaryLabel, b.secondaryLabel, t),
    tertiaryLabel = lerp(a.tertiaryLabel, b.tertiaryLabel, t),
    separator = lerp(a.separator, b.separator, t),
    fill = lerp(a.fill, b.fill, t),
    accent = lerp(a.accent, b.accent, t),
    red = lerp(a.red, b.red, t),
    orange = lerp(a.orange, b.orange, t),
    yellow = lerp(a.yellow, b.yellow, t),
    green = lerp(a.green, b.green, t),
    mint = lerp(a.mint, b.mint, t),
    teal = lerp(a.teal, b.teal, t),
    cyan = lerp(a.cyan, b.cyan, t),
    blue = lerp(a.blue, b.blue, t),
    indigo = lerp(a.indigo, b.indigo, t),
    purple = lerp(a.purple, b.purple, t),
    pink = lerp(a.pink, b.pink, t),
    brown = lerp(a.brown, b.brown, t),
    gray = lerp(a.gray, b.gray, t),
    steel = lerp(a.steel, b.steel, t),
)

/** Light and dark palettes cross-fade when the theme changes. */
@Composable
fun DrillCalcTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val t by animateFloatAsState(if (dark) 1f else 0f, tween(420), label = "theme")
    val c = when (t) {
        0f -> LightColors
        1f -> DarkColors
        else -> mix(LightColors, DarkColors, t)
    }
    val scheme = if (c.isDark) {
        darkColorScheme(
            primary = c.accent, background = c.background, surface = c.card, onSurface = c.label,
            onBackground = c.label, surfaceContainerLow = c.card, surfaceContainer = c.card,
            surfaceContainerHigh = c.cardRaised, onSurfaceVariant = c.secondaryLabel, outline = c.separator,
        )
    } else {
        lightColorScheme(
            primary = c.accent, background = c.background, surface = c.card, onSurface = c.label,
            onBackground = c.label, surfaceContainerLow = c.card, surfaceContainer = c.card,
            surfaceContainerHigh = c.card, onSurfaceVariant = c.secondaryLabel, outline = c.separator,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
