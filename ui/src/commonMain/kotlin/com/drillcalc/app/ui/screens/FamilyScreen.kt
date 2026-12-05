package com.drillcalc.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.SegmentedControl
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.Families
import com.drillcalc.core.Family
import com.drillcalc.core.KillSheet
import com.drillcalc.core.WellData
import com.drillcalc.core.spec.SheetSpecs

/** The part of the well data that chose the kill sheet, as a phrase: "Deviated well" or the liner configuration. */
private fun killSheetBasis(d: WellData): String {
    val sheet = KillSheet.pick(d)
    return if (sheet == KillSheet.LINER) d.config.label else "${sheet.label} well"
}

/** What the home list says about the kill sheet it will open. */
fun killSheetReason(d: WellData): String = "${killSheetBasis(d)} · from Well & Hole"

/**
 * One screen for the sheets of a [Family]. It opens on the sheet [initial] names, and the control at the top swaps
 * the sheet in place. The choice is the user's; the well data only suggests one, where it can tell.
 */
@Composable
fun FamilyScreen(family: Family, initial: String, vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val focus = LocalFocusManager.current
    var shown by rememberSaveable(family.id) { mutableStateOf(initial) }
    val variant = family.variants.firstOrNull { it.id == shown } ?: family.variants.first()
    val spec = SheetSpecs.byId(variant.id) ?: return
    val suggested = family.suggest?.invoke(vm.data)?.let { id -> family.variants.firstOrNull { it.id == id } }
    // Remembered so a family the well data cannot choose for reopens where it was left.
    LaunchedEffect(variant.id) { vm.noteVariant(family.id, variant.id) }

    // SheetScreen starts the rows of each sheet afresh; the control sits in its header, outside that, so its
    // thumb still slides.
    SheetScreen(spec, vm, onBack, entry = Modules.families.getValue(family.id)) {
        Column(Modifier.padding(horizontal = Dimens.screenPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentedControl(
                family.variants.map { it.label }, family.variants.indexOf(variant),
                {
                    // A focused box would otherwise keep its keyboard on a row of the old sheet.
                    focus.clearFocus()
                    shown = family.variants[it].id
                }, Modifier.fillMaxWidth(),
            )
            if (family === Families.KILL && suggested != null) {
                Text(
                    if (variant == suggested) "Chosen from Well & Hole: ${killSheetBasis(vm.data).lowercase()}."
                    else "Your well data calls for the ${suggested.label.lowercase()} sheet.",
                    style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
