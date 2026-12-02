package com.drillcalc.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.ModuleScaffold
import com.drillcalc.app.ui.theme.AppColors
import com.drillcalc.app.ui.theme.Theme

data class ModuleSpec(
    val id: String,
    val title: String,
    val blurb: String,
    val icon: ImageVector,
    val tintOf: (AppColors) -> Color,
)

object Modules {
    val Well = ModuleSpec("well", "Well & Hole", "Hole, casing, liners and annulus", Icons.Rounded.Layers) { it.brown }
    val Control = ModuleSpec("control", "Well Control", "Kill mud, ICP, FCP and MAASP", Icons.Rounded.Shield) { it.red }
    val DrillString = ModuleSpec("string", "Drill String", "Components, volumes, annular velocity", Icons.Rounded.Construction) { it.indigo }
    val Pumps = ModuleSpec("pumps", "Mud Pumps", "Stroke output for MP-1 to MP-3", Icons.Rounded.WaterDrop) { it.blue }
    val Krp = ModuleSpec("krp", "Kill Rate", "SCR chart and KRP at any SPM", Icons.Rounded.Speed) { it.pink }
    val Circulation = ModuleSpec("circ", "Lag & Cycle", "Strokes, volumes and time", Icons.Rounded.Autorenew) { it.teal }
    val Mud = ModuleSpec("mud", "Mud Properties", "Thumb rules and Fann readings", Icons.Rounded.Science) { it.green }
    val Weights = ModuleSpec("weights", "String Weight", "Hook load, max WOB, max pull", Icons.Rounded.FitnessCenter) { it.purple }
    val Jar = ModuleSpec("jar", "Jarring", "Hook loads to fire and cock the jar", Icons.Rounded.Bolt) { it.orange }
    val Bsr = ModuleSpec("bsr", "Bending Stiffness", "BSR between pipe sizes", Icons.Rounded.Straighten) { it.cyan }
    val Loss = ModuleSpec("loss", "Loss Rate", "Coriolis flow in vs out", Icons.AutoMirrored.Rounded.TrendingDown) { it.mint }
    val Survey = ModuleSpec("survey", "TVD ⇄ MD", "Project from the last survey", Icons.Rounded.Explore) { it.yellow }

    /** Grid order on the home screen (Well and Well Control have their own wide cards). */
    val grid = listOf(DrillString, Pumps, Krp, Circulation, Mud, Weights, Jar, Bsr, Loss, Survey)
    val all = listOf(Well, Control) + grid

    fun byId(id: String) = all.firstOrNull { it.id == id }
}

/** Convenience wrapper so every calculator screen gets the same chrome. */
@Composable
fun ModuleScreen(spec: ModuleSpec, onBack: () -> Unit, formulas: List<Formula>, subtitle: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    ModuleScaffold(
        id = spec.id,
        title = spec.title,
        icon = spec.icon,
        tint = spec.tintOf(Theme.colors),
        onBack = onBack,
        formulas = formulas,
        subtitle = subtitle,
        content = content,
    )
}

@Composable
fun ModuleHost(id: String, vm: AppViewModel, onBack: () -> Unit) {
    when (id) {
        Modules.Well.id -> WellScreen(vm, onBack)
        Modules.Control.id -> WellControlScreen(vm, onBack)
        Modules.DrillString.id -> DrillStringScreen(vm, onBack)
        Modules.Pumps.id -> PumpsScreen(vm, onBack)
        Modules.Krp.id -> KillRateScreen(vm, onBack)
        Modules.Circulation.id -> CirculationScreen(vm, onBack)
        Modules.Mud.id -> MudScreen(vm, onBack)
        Modules.Weights.id -> WeightsScreen(vm, onBack)
        Modules.Jar.id -> JarScreen(vm, onBack)
        Modules.Bsr.id -> BsrScreen(vm, onBack)
        Modules.Loss.id -> LossScreen(vm, onBack)
        Modules.Survey.id -> SurveyScreen(vm, onBack)
    }
}
