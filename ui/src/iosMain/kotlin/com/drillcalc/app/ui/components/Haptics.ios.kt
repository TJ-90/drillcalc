package com.drillcalc.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UISelectionFeedbackGenerator

@Composable
actual fun rememberHaptics(): Haptics = remember {
    val tick = UISelectionFeedbackGenerator()
    val click = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
    val heavy = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy)
    Haptics { kind ->
        when (kind) {
            HapticKind.Tick -> tick.selectionChanged()
            HapticKind.Click -> click.impactOccurred()
            HapticKind.Heavy -> heavy.impactOccurred()
        }
    }
}
