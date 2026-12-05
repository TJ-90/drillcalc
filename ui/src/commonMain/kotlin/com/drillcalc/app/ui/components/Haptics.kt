package com.drillcalc.app.ui.components

import androidx.compose.runtime.Composable

enum class HapticKind { Tick, Click, Heavy }

class Haptics(private val perform: (HapticKind) -> Unit) {
    fun tick() = perform(HapticKind.Tick)
    fun click() = perform(HapticKind.Click)
    fun heavy() = perform(HapticKind.Heavy)
}

@Composable
expect fun rememberHaptics(): Haptics
