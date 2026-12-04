package com.drillcalc.app.data

import android.app.Application
import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drillcalc.app.ui.screens.Modules
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.core.DrillCalc
import com.drillcalc.core.HomeEntries
import com.drillcalc.core.Results
import com.drillcalc.core.WellData
import com.drillcalc.core.Wells
import com.drillcalc.core.WellsJson
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth, like the workbook: one [WellData] that every screen reads and edits,
 * and one [Results] recomputed whenever any input changes. The user can keep several wells; [data] and
 * [sheetInputs] are always those of the open one, so no screen knows there is more than one.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("drillcalc", Context.MODE_PRIVATE)

    private val opening: Wells = prefs.getString(KEY_WELLS, null).let { saved ->
        // The first save writes the readable wells over this text. Keep a copy of what could not be read, once, so
        // nothing a user typed is erased without a trace.
        if (WellsJson.losesData(saved) && prefs.getString(KEY_UNREADABLE, null).isNullOrEmpty()) {
            prefs.edit().putString(KEY_UNREADABLE, saved).apply()
        }
        WellsJson.load(saved, prefs.getString(KEY, null), prefs.getString(KEY_SHEETS, null))
    }

    /**
     * Every saved well. The open well's entry is only as fresh as the last switch; read its live state from
     * [data] and [sheetInputs], and use [snapshot] when the whole list is needed.
     */
    var wells: Wells by mutableStateOf(opening)
        private set

    var data: WellData by mutableStateOf(opening.active.data)
        private set

    val results: Results by derivedStateOf { DrillCalc.compute(data) }

    var themeMode: ThemeMode by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
    )
        private set

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    // ---- Favourites and recents: entry ids, where the sheets of a family are the one entry ----

    /** In the order starred. Not part of the well data, so resetting to the workbook leaves them alone. */
    var favourites: List<String> by mutableStateOf(HomeEntries.decode(prefs.getString(KEY_FAVOURITES, null)) { isKnownEntry(it) })
        private set

    /** Most recently closed first; Home shows the first few that are not favourites. */
    var recents: List<String> by mutableStateOf(HomeEntries.decode(prefs.getString(KEY_RECENTS, null)) { isKnownEntry(it) })
        private set

    /** The sheet each family of calculators was last open on; a family the well data cannot choose for reopens there. */
    var lastVariant: Map<String, String> by mutableStateOf(HomeEntries.decodeVariants(prefs.getString(KEY_VARIANTS, null)))
        private set

    fun noteVariant(family: String, variant: String) {
        if (lastVariant[family] == variant) return
        lastVariant = lastVariant + (family to variant)
        prefs.edit().putString(KEY_VARIANTS, HomeEntries.encodeVariants(lastVariant)).apply()
    }

    /**
     * The Home entry that carries the shared-element modifiers, as its key prefix and id: the one last tapped. See
     * [com.drillcalc.app.ui.components.LocalSharedEntry].
     */
    var sharedEntry: String by mutableStateOf("")

    /** Shared-element key prefix of the Home row last tapped; see [com.drillcalc.app.ui.components.LocalSharedKeyPrefix]. */
    var tappedFrom: String by mutableStateOf("")

    private fun isKnownEntry(id: String) = HomeEntries.entryId(id) == id && Modules.byId(id) != null

    fun isFavourite(id: String): Boolean = HomeEntries.entryId(id) in favourites

    fun toggleFavourite(id: String) {
        favourites = HomeEntries.toggled(favourites, HomeEntries.entryId(id))
        prefs.edit().putString(KEY_FAVOURITES, HomeEntries.encode(favourites)).apply()
    }

    /** Called as a calculator closes, not as it opens, so Home does not reorder under the screen that is opening. */
    fun noteClosed(id: String) {
        val entry = HomeEntries.entryId(id)
        if (!isKnownEntry(entry)) return
        recents = HomeEntries.withRecent(recents, entry, RECENTS_KEPT)
        prefs.edit().putString(KEY_RECENTS, HomeEntries.encode(recents)).apply()
    }

    // ---- Sheet calculators: the workbook's own formulas, run by the engine in :core ----

    private val engine = Dispatchers.Default.limitedParallelism(1)
    private val workbook: Workbook by lazy { Workbook.bundled() }

    /** What the user has typed into sheet calculators; shared well inputs live in [data] instead. */
    var sheetInputs: Map<CellRef, CellValue> by mutableStateOf(opening.active.inputs)
        private set

    /** Writes an input cell. Shared well inputs go to [data]; null restores the workbook's value. */
    fun setCell(ref: CellRef, value: CellValue?) {
        val updated = value?.let { WellDataCells.set(data, ref, it) }
        if (updated != null) {
            update { updated }
            return
        }
        sheetInputs = if (value == null) sheetInputs - ref else sheetInputs + (ref to value)
        scheduleSave()
    }

    /** Restores the workbook's values for one calculator: the cells its spec shows, on whichever sheet they are. */
    fun resetCells(cells: Collection<CellRef>) {
        sheetInputs = sheetInputs - cells.toSet()
        scheduleSave(immediate = true)
    }

    /** Evaluates cells with the current inputs, off the main thread. A cell that fails reads as an error. */
    suspend fun evaluate(cells: Collection<CellRef>): Map<CellRef, CellValue> {
        val shared = WellDataCells.toCells(data)
        val typed = sheetInputs
        return withContext(engine) {
            // A saved input that no longer names a cell (a sheet renamed in a later workbook) is skipped on its own;
            // it must not take every other typed value down with it.
            val valid = typed.filterKeys { ref -> runCatching { workbook.formula(ref) }.isSuccess }
            val calc = runCatching { workbook.calc(shared + valid) }.getOrNull() ?: return@withContext emptyMap()
            cells.associateWith { ref -> runCatching { calc.value(ref) }.getOrElse { CellValue.Err("#ERROR") } }
        }
    }

    /** For each cell: the formula text, or null for a constant. Used to tell inputs from results in tables. */
    suspend fun formulas(cells: Collection<CellRef>): Map<CellRef, String?> =
        withContext(engine) { cells.associateWith { ref -> runCatching { workbook.formula(ref) }.getOrNull() } }

    /** Writes pending edits now. Called when the app goes to the background. */
    fun flush() {
        saveJob?.cancel()
        prefs.edit().putString(KEY_WELLS, WellsJson.encode(snapshot())).apply()
    }

    /** Whether the home screen's entrance animation has already played this session. */
    var introPlayed by mutableStateOf(false)

    private var saveJob: Job? = null

    fun update(transform: (WellData) -> WellData) {
        val next = transform(data)
        if (next != data) {
            data = next
            scheduleSave()
        }
    }

    /** Restores the workbook's values for the open well only. */
    fun resetToWorkbook() {
        data = WellData()
        sheetInputs = emptyMap()
        scheduleSave(immediate = true)
    }

    // ---- Wells ----

    val wellName: String get() = wells.active.name
    val activeWellId: String get() = wells.activeId

    /** The wells with the open one's live data and inputs written back. */
    private fun snapshot(): Wells = wells.withActive(data, sheetInputs)

    /** Makes [next] the saved list and loads its open well into [data] and [sheetInputs] in one step. */
    private fun adopt(next: Wells) {
        wells = next
        data = next.active.data
        sheetInputs = next.active.inputs
        scheduleSave(immediate = true)
    }

    fun selectWell(id: String) {
        if (id != wells.activeId) adopt(snapshot().select(id))
    }

    /** A new well, opened: the workbook's values, or a copy of the open well. */
    fun addWell(name: String, copyOpen: Boolean) {
        val current = snapshot()
        adopt(current.add(name, copyOf = if (copyOpen) current.activeId else null))
    }

    fun renameWell(id: String, name: String) {
        wells = snapshot().rename(id, name)
        scheduleSave(immediate = true)
    }

    fun deleteWell(id: String) = adopt(snapshot().delete(id))

    fun nextTubularId(): Long = (data.string.maxOfOrNull { it.id } ?: 0L) + 1

    private fun scheduleSave(immediate: Boolean = false) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (!immediate) delay(350)
            val json = WellsJson.encode(snapshot())
            withContext(Dispatchers.IO) { prefs.edit().putString(KEY_WELLS, json).apply() }
        }
    }

    private companion object {
        // The two keys older versions saved the single well under. They are read once to make "Well 1" and left in
        // place, never written again, so a user who goes back to an old version finds the well as it was.
        const val KEY = "well_data_v1"
        const val KEY_SHEETS = "sheet_inputs_v1"
        const val KEY_WELLS = "wells_v1"
        const val KEY_UNREADABLE = "wells_v1_unreadable"
        const val KEY_THEME = "theme_mode"
        const val KEY_FAVOURITES = "favourites_v1"
        const val KEY_RECENTS = "recents_v1"
        const val KEY_VARIANTS = "variants_v1"

        /** More than Home shows, so a favourite among them does not leave the list short. */
        const val RECENTS_KEPT = 8
    }
}
