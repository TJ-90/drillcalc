package com.drillcalc.app.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

@Composable
actual fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) {
        Haptics { kind ->
            view.performHapticFeedback(
                when (kind) {
                    HapticKind.Tick -> HapticFeedbackConstants.CLOCK_TICK
                    HapticKind.Click -> HapticFeedbackConstants.CONTEXT_CLICK
                    HapticKind.Heavy -> HapticFeedbackConstants.LONG_PRESS
                },
            )
        }
    }
}
