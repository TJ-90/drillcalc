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

@Immutable
data class AppColors(
    val isDark: Boolean,
    val background: Color,
    val card: Color,
    val cardRaised: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val accent: Color,
    val keyBg: Color,
    val keyText: Color,
    val keyLabel: Color,
    val red: Color,
    val dangerBg: Color,
    val dangerLine: Color,
    val orange: Color,
    val warnBg: Color,
    val warnLine: Color,
    val steel: Color,
    val formation: Color,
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
) {
    val hiVis = Color(0xFFFFC629)
    val onAccent = Color(0xFF1A1400)
    val fill get() = cardRaised
    val gray get() = secondaryLabel
    val action get() = if (isDark) hiVis else accent
}

val LightColors = AppColors(
    isDark = false,
    background = Color(0xFFE9EDF1),
    card = Color(0xFFFFFFFF),
    cardRaised = Color(0xFFF3F6F8),
    label = Color(0xFF0D1B28),
    secondaryLabel = Color(0xFF4F5E6C),
    tertiaryLabel = Color(0xFF8D99A5),
    separator = Color(0xFFC5CED7),
    accent = Color(0xFF0B5CAD),
    keyBg = Color(0xFFFFE066),
    keyText = Color(0xFF0D1B28),
    keyLabel = Color(0xFF5C4A00),
    red = Color(0xFFB3261E),
    dangerBg = Color(0xFFFCE9E7),
    dangerLine = Color(0xFFE8A39D),
    orange = Color(0xFF6B4200),
    warnBg = Color(0xFFFFF3D6),
    warnLine = Color(0xFFE6BF6A),
    steel = Color(0xFF3D4B58),
    formation = Color(0xFFD9CDB8),
    yellow = Color(0xFF865800),
    green = Color(0xFF187249),
    mint = Color(0xFF006C5A),
    teal = Color(0xFF006879),
    cyan = Color(0xFF00618C),
    blue = Color(0xFF0B5CAD),
    indigo = Color(0xFF46429B),
    purple = Color(0xFF793B9D),
    pink = Color(0xFFA62557),
    brown = Color(0xFF765332),
)

val DarkColors = AppColors(
    isDark = true,
    background = Color(0xFF101A23),
    card = Color(0xFF182531),
    cardRaised = Color(0xFF0B1319),
    label = Color(0xFFEDF2F6),
    secondaryLabel = Color(0xFF9AA9B8),
    tertiaryLabel = Color(0xFF55636F),
    separator = Color(0xFF2C3B49),
    accent = Color(0xFFFFD34D),
    keyBg = Color(0xFF2B2710),
    keyText = Color(0xFFFFD34D),
    keyLabel = Color(0xFFC9B56A),
    red = Color(0xFFFF7A6B),
    dangerBg = Color(0xFF2C1513),
    dangerLine = Color(0xFF6E2A24),
    orange = Color(0xFFFFCF7A),
    warnBg = Color(0xFF2B2010),
    warnLine = Color(0xFF6B4E17),
    steel = Color(0xFFB9C4CF),
    formation = Color(0xFF3A3226),
    yellow = Color(0xFFFFD34D),
    green = Color(0xFF67D6A0),
    mint = Color(0xFF64D8C1),
    teal = Color(0xFF68D5DD),
    cyan = Color(0xFF70CEFF),
    blue = Color(0xFF88BEFF),
    indigo = Color(0xFFACA9FF),
    purple = Color(0xFFDCAAFF),
    pink = Color(0xFFFF90BD),
    brown = Color(0xFFDBB28B),
)

internal expect val barlow: FontFamily

object AppType {
    private val display = TextStyle(fontFamily = barlow, fontWeight = FontWeight.SemiBold)
    val largeTitle = display.copy(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    val title1 = display.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
    val title2 = display.copy(fontSize = 22.sp, lineHeight = 28.sp)
    val title3 = display.copy(fontSize = 19.sp, lineHeight = 24.sp)
    val headline = title3
    val control = display.copy(fontSize = 16.sp, lineHeight = 20.sp)
    val body = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp)
    val callout = body
    val subhead = body
    val footnote = body.copy(fontSize = 13.sp, lineHeight = 17.sp)
    val caption = body.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val caption2 = caption

    val numberBody = title3.copy(fontFeatureSettings = "tnum")
    val numberHeadline = numberBody.copy(fontWeight = FontWeight.Bold)
    val numberTitle = title2.copy(fontFeatureSettings = "tnum")
    val numberHero = largeTitle.copy(fontFeatureSettings = "tnum")
    val numberLarge = numberHero
    val numberTile = numberHero
}

object Dimens {
    val screenPadding = 16.dp
    val groupRadius = 12.dp
    val tileRadius = 8.dp
    val rowMinHeight = 48.dp
}

val LocalAppColors = staticCompositionLocalOf { LightColors }

object Theme {
    val colors: AppColors
        @Composable get() = LocalAppColors.current
}

enum class ThemeMode(val label: String) { SYSTEM("Auto"), LIGHT("Day"), DARK("Night") }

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
    accent = lerp(a.accent, b.accent, t),
    keyBg = lerp(a.keyBg, b.keyBg, t),
    keyText = lerp(a.keyText, b.keyText, t),
    keyLabel = lerp(a.keyLabel, b.keyLabel, t),
    red = lerp(a.red, b.red, t),
    dangerBg = lerp(a.dangerBg, b.dangerBg, t),
    dangerLine = lerp(a.dangerLine, b.dangerLine, t),
    orange = lerp(a.orange, b.orange, t),
    warnBg = lerp(a.warnBg, b.warnBg, t),
    warnLine = lerp(a.warnLine, b.warnLine, t),
    steel = lerp(a.steel, b.steel, t),
    formation = lerp(a.formation, b.formation, t),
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
