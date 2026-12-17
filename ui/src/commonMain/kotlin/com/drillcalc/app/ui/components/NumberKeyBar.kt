package com.drillcalc.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme

/**
 * The keys the iPhone's number pad lacks: a minus, and Done (the pad has no return key). The field being typed
 * into [attach]es itself when it takes focus and [detach]es when it loses it; the bar shows while one is attached.
 * Android's number keyboard has both, so only the iPhone provides one ([LocalNumberKeyBar] is null elsewhere).
 */
class NumberKeyBar {
    private var owner: Any? by mutableStateOf(null)

    /** Flips the sign of the number being typed; null when that field takes no minus. */
    var negate: (() -> Unit)? by mutableStateOf(null)
        private set

    var nextFocus: FocusRequester? by mutableStateOf(null)
        private set

    val visible: Boolean get() = owner != null

    fun attach(owner: Any, negate: (() -> Unit)?, nextFocus: FocusRequester?) {
        this.owner = owner
        this.negate = negate
        this.nextFocus = nextFocus
    }

    /** Only the field that attached last takes the bar away: focus can reach the next field before it leaves the last. */
    fun detach(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            negate = null
            nextFocus = null
        }
    }
}

val LocalNumberKeyBar = staticCompositionLocalOf<NumberKeyBar?> { null }

/**
 * [content] above its keyboard, with the [NumberKeyBar] between the two while a number is being typed. The host
 * moves the whole app above the keyboard, so a calculator's own padding for it finds the room already taken.
 */
@Composable
fun NumberKeyBarHost(content: @Composable () -> Unit) {
    val bar = remember { NumberKeyBar() }
    val focus = LocalFocusManager.current
    val c = Theme.colors
    CompositionLocalProvider(LocalNumberKeyBar provides bar) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            if (bar.visible) {
                Column(Modifier.fillMaxWidth().background(c.card).windowInsetsPadding(WindowInsets.navigationBars)) {
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
                    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val negate = bar.negate
                        if (negate != null) {
                            Text(
                                "+/−", style = AppType.body, color = c.accent,
                                modifier = Modifier.pressable(scaleDown = 0.92f, onClick = negate).padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                        Box(Modifier.weight(1f))
                        val next = bar.nextFocus
                        if (next != null) {
                            Text(
                                "Next", style = AppType.body, color = c.accent,
                                modifier = Modifier.pressable(scaleDown = 0.92f, onClick = { next.requestFocus() }).padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                        Text(
                            "Done", style = AppType.body.copy(fontWeight = FontWeight.SemiBold), color = c.accent,
                            modifier = Modifier.pressable(scaleDown = 0.92f, onClick = { focus.clearFocus() }).padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
