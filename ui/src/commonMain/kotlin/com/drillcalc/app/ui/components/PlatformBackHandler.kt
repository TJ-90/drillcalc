package com.drillcalc.app.ui.components

import androidx.compose.runtime.Composable

/** Runs [onBack] on the system back gesture while [enabled]. The iPhone has no such gesture: its screens have a back button. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
