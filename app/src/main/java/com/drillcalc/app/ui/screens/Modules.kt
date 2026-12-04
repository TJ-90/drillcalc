package com.drillcalc.app.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Anchor
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Engineering
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Foundation
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Hardware
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Plumbing
import androidx.compose.material.icons.rounded.Scale
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Waves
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Favourites
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.LocalFavourites
import com.drillcalc.app.ui.components.LocalSharedKeyPrefix
import com.drillcalc.app.ui.components.ModuleScaffold
import com.drillcalc.app.ui.theme.AppColors
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.Families
import com.drillcalc.core.KillSheet
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.SheetSpecs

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

    /** The home entry of each family of sheets; it opens the sheet the well data calls for, or the one last used. */
    val families: Map<String, ModuleSpec> = Families.all.associate { f ->
        f.id to ModuleSpec(f.id, f.title, f.blurb, sheetIcon(f.icon)) { tintOf(f.tint, it) }
    }
    val Kill: ModuleSpec = families.getValue(KillSheet.ENTRY_ID)

    /** Grid order on the home screen (Well and Well Control have their own wide cards). */
    val grid = listOf(DrillString, Pumps, Krp, Circulation, Mud, Weights, Jar, Bsr, Loss, Survey)
    val all = listOf(Well, Control) + grid

    /** Calculators rendered from a sheet spec, in home-screen order. */
    val sheets: List<Pair<SheetSpec, ModuleSpec>> by lazy { SheetSpecs.all.map { it to it.asModule() } }

    /** The sheet calculators as the home list shows them: the sheets of a family are one entry, where the first stood. */
    val homeSheets: List<Pair<String, ModuleSpec>> by lazy {
        val shown = mutableSetOf<String>()
        sheets.mapNotNull { (spec, module) ->
            val family = Families.of(spec.id)
            when {
                family == null -> spec.group to module
                !shown.add(family.id) -> null
                else -> spec.group to families.getValue(family.id)
            }
        }
    }

    fun byId(id: String) =
        all.firstOrNull { it.id == id } ?: families[id] ?: sheets.firstOrNull { it.first.id == id }?.second
}

private val sheetIcons: Map<String, ImageVector> = mapOf(
    "shield" to Icons.Rounded.Shield,
    "water" to Icons.Rounded.WaterDrop,
    "waves" to Icons.Rounded.Waves,
    "speed" to Icons.Rounded.Speed,
    "science" to Icons.Rounded.Science,
    "layers" to Icons.Rounded.Layers,
    "construction" to Icons.Rounded.Construction,
    "build" to Icons.Rounded.Build,
    "calculate" to Icons.Rounded.Calculate,
    "straighten" to Icons.Rounded.Straighten,
    "explore" to Icons.Rounded.Explore,
    "bolt" to Icons.Rounded.Bolt,
    "table" to Icons.Rounded.TableChart,
    "anchor" to Icons.Rounded.Anchor,
    "plumbing" to Icons.Rounded.Plumbing,
    "hardware" to Icons.Rounded.Hardware,
    "link" to Icons.Rounded.Link,
    "timeline" to Icons.Rounded.Timeline,
    "chart" to Icons.Rounded.Insights,
    "compress" to Icons.Rounded.Compress,
    "height" to Icons.Rounded.Height,
    "swap" to Icons.Rounded.SwapVert,
    "warning" to Icons.Rounded.Warning,
    "functions" to Icons.Rounded.Functions,
    "tune" to Icons.Rounded.Tune,
    "filter" to Icons.Rounded.FilterAlt,
    "balance" to Icons.Rounded.Balance,
    "scale" to Icons.Rounded.Scale,
    "search" to Icons.Rounded.Search,
    "engineering" to Icons.Rounded.Engineering,
    "settings" to Icons.Rounded.Settings,
    "grain" to Icons.Rounded.Grain,
    "foundation" to Icons.Rounded.Foundation,
    "autorenew" to Icons.Rounded.Autorenew,
    "fitness" to Icons.Rounded.FitnessCenter,
    "book" to Icons.AutoMirrored.Rounded.MenuBook,
    "down" to Icons.AutoMirrored.Rounded.TrendingDown,
)

/** The icon for a spec's icon name; unknown names get the calculator. */
fun sheetIcon(name: String): ImageVector = sheetIcons[name] ?: Icons.Rounded.Calculate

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
    val favourites = remember(vm) { Favourites(vm::isFavourite, vm::toggleFavourite) }
    CompositionLocalProvider(LocalFavourites provides favourites, LocalSharedKeyPrefix provides vm.tappedFrom) {
        Calculator(id, vm, onBack)
    }
}

@Composable
private fun Calculator(id: String, vm: AppViewModel, onBack: () -> Unit) {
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
        else -> {
            // A family opens on the sheet asked for by name, else on the one the well calls for or was last used.
            val family = Families.of(id)
            if (family != null) FamilyScreen(family, if (family.has(id)) id else family.opening(vm.data, vm.lastVariant[family.id]), vm, onBack)
            else SheetSpecs.byId(id)?.let { SheetScreen(it, vm, onBack) }
        }
    }
}
