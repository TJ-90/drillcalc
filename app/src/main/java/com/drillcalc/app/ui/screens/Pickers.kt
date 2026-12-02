package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.CasingSize
import com.drillcalc.core.CatalogEntry
import com.drillcalc.core.PipeCatalog

@Composable
private fun Chip(text: String, selected: Boolean, tint: Color, onClick: () -> Unit) {
    val c = Theme.colors
    Text(
        text,
        style = AppType.subhead.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
        color = if (selected) Color.White else c.label,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) tint else c.card)
            .pressable(scaleDown = 0.92f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** Casing / liner sizes from the workbook's STRING DATA sheet. */
@Composable
fun CasingPicker(title: String, initialOd: Double, onPick: (CasingSize) -> Unit, onDismiss: () -> Unit) {
    val c = Theme.colors
    val ods = PipeCatalog.casingOds
    var od by remember { mutableStateOf(ods.minByOrNull { kotlin.math.abs(it - initialOd) } ?: ods.firstOrNull() ?: 0.0) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(title, style = AppType.title2, color = c.label, modifier = Modifier.padding(horizontal = 20.dp))
            Text("From the workbook's STRING DATA sheet", style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ods.forEach { o -> Chip(fmtInches(o), o == od, c.accent) { od = o } }
            }
            Spacer(Modifier.height(12.dp))
            AnimatedContent(od, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "od") { sel ->
                val sizes = PipeCatalog.casing.filter { it.od == sel }
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card),
                ) {
                    items(sizes) { s ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(s) }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${fmtInches(s.od)} · ${fmt(s.ppf, 1)} lb/ft", style = AppType.body, color = c.label)
                                Text(s.grades.joinToString(" · "), style = AppType.footnote, color = c.secondaryLabel, maxLines = 2)
                            }
                            Text("ID ${fmt(s.id, 3)}″", style = AppType.numberBody, color = c.accent)
                        }
                        Hairline(Modifier.padding(start = 16.dp))
                    }
                }
            }
        }
    }
}

/** Drill pipe, HWDP and drill collars from STRING DATA. */
@Composable
fun TubularPicker(onPick: (CatalogEntry) -> Unit, onDismiss: () -> Unit) {
    val c = Theme.colors
    val types = listOf("DP", "HWDP", "DC")
    var type by remember { mutableStateOf("DP") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.background,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text("Pipe catalogue", style = AppType.title2, color = c.label, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Fills OD, weight and capacity", style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { t -> Chip(t, t == type, c.indigo) { type = t } }
            }
            Spacer(Modifier.height(12.dp))
            AnimatedContent(type, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "type") { sel ->
                val list = PipeCatalog.drillString.filter { it.type == sel }
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card),
                ) {
                    items(list) { e ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(e) }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    fmtInches(e.od) + (e.ppf?.let { " · ${fmt(it, 2)} lb/ft" } ?: ""),
                                    style = AppType.body, color = c.label,
                                )
                                Text("ID ${fmt(e.id, 3)}″", style = AppType.footnote, color = c.secondaryLabel)
                            }
                            Text("${fmt(e.capacity, 5)} bbl/ft", style = AppType.numberBody, color = c.accent)
                        }
                        Hairline(Modifier.padding(start = 16.dp))
                    }
                }
            }
        }
    }
}
