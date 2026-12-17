package com.drillcalc.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.SegmentedControl
import com.drillcalc.app.ui.components.TextBox
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.SavedWell
import com.drillcalc.core.Wells

/** The open well's name on Home; tapping it opens [WellsSheet]. */
@Composable
fun WellSwitcher(name: String, onClick: () -> Unit) {
    val c = Theme.colors
    Row(
        Modifier
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(50))
            .background(c.accent.copy(alpha = 0.14f))
            .pressable(scaleDown = 0.95f, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = AppType.control, color = c.accent, modifier = Modifier.weight(1f, fill = false))
        Icon(Icons.Rounded.UnfoldMore, "Switch well", tint = c.accent, modifier = Modifier.padding(start = 2.dp).size(18.dp))
    }
}

/** Every saved well: open one, add one (from the workbook or a copy of the open well), rename, delete. */
@Composable
fun WellsSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    val wells = vm.wells.list
    var renaming by remember { mutableStateOf<SavedWell?>(null) }
    var deleting by remember { mutableStateOf<SavedWell?>(null) }
    var adding by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.background) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Wells", style = AppType.title2, color = c.label)
            Text(
                "Each well keeps its own inputs. Kick readings clear when the app closes and are never copied to a new well.",
                style = AppType.subhead, color = c.secondaryLabel,
            )
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card)) {
                wells.forEachIndexed { i, well ->
                    if (i > 0) Hairline(Modifier.padding(start = 16.dp))
                    WellRow(
                        well.name, well.id == vm.activeWellId, canDelete = wells.size > 1,
                        onOpen = { vm.selectWell(well.id); onDismiss() },
                        onRename = { renaming = well },
                        onDelete = { deleting = well },
                    )
                }
                Hairline(Modifier.padding(start = 16.dp))
                Row(
                    Modifier.fillMaxWidth().pressable(scaleDown = 0.985f) { adding = true }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = c.accent, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("New well", style = AppType.body, color = c.accent)
                }
            }
        }
    }

    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        var copy by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("New well", style = AppType.headline) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    TextBox(name, { name = it }, maxLength = Wells.MAX_NAME, placeholder = "Well ${wells.size + 1}")
                    SegmentedControl(listOf("Workbook values", "Copy of open"), if (copy) 1 else 0, { copy = it == 1 }, Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptics.click()
                    vm.addWell(name, copy)
                    adding = false
                    onDismiss()
                }) { Text("Add", color = c.accent, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel", color = c.accent) } },
            containerColor = c.card,
        )
    }

    renaming?.let { well ->
        var name by rememberSaveable(well.id) { mutableStateOf(well.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename well", style = AppType.headline) },
            text = { TextBox(name, { name = it }, maxLength = Wells.MAX_NAME, placeholder = "Name") },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.renameWell(well.id, name)
                    renaming = null
                }) { Text("Rename", color = c.accent, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel", color = c.accent) } },
            containerColor = c.card,
        )
    }

    deleting?.let { well ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${well.name}?", style = AppType.headline) },
            text = { Text("Its inputs in every calculator are removed. This cannot be undone.", style = AppType.subhead) },
            confirmButton = {
                TextButton(onClick = {
                    haptics.heavy()
                    vm.deleteWell(well.id)
                    deleting = null
                }) { Text("Delete", color = c.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel", color = c.accent) } },
            containerColor = c.card,
        )
    }
}

@Composable
private fun WellRow(name: String, active: Boolean, canDelete: Boolean, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val c = Theme.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).pressable(scaleDown = 0.985f, onClick = onOpen).heightIn(min = 48.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = AppType.body, color = c.label, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
            if (active) Icon(Icons.Rounded.Check, "Open well", tint = c.accent, modifier = Modifier.padding(start = 8.dp).size(20.dp))
        }
        Box {
            Box(Modifier.pressable(scaleDown = 0.9f) { menu = true }.padding(14.dp)) {
                Icon(Icons.Rounded.MoreHoriz, "Rename or delete $name", tint = c.secondaryLabel, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(c.cardRaised)) {
                DropdownMenuItem(text = { Text("Rename", style = AppType.body, color = c.label) }, onClick = { menu = false; onRename() })
                if (canDelete) DropdownMenuItem(text = { Text("Delete", style = AppType.body, color = c.red) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}
