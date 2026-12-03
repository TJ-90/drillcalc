package com.drillcalc.app.data

import android.app.Application
import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.core.DrillCalc
import com.drillcalc.core.Results
import com.drillcalc.core.WellData
import com.drillcalc.core.WellDataJson
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth, like the workbook: one [WellData] that every screen reads and edits,
 * and one [Results] recomputed whenever any input changes.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("drillcalc", Context.MODE_PRIVATE)

    var data: WellData by mutableStateOf(load())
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

    // ---- Sheet calculators: the workbook's own formulas, run by the engine in :core ----

    private val engine = Dispatchers.Default.limitedParallelism(1)
    private val workbook: Workbook by lazy { Workbook.bundled() }

    /** What the user has typed into sheet calculators; shared well inputs live in [data] instead. */
    var sheetInputs: Map<CellRef, CellValue> by mutableStateOf(
        // A cell that has since become a shared well input is owned by [data]; a stale copy here would mask it.
        prefs.getString(KEY_SHEETS, null)?.let { SheetInputs.decode(it) }?.filterKeys { !WellDataCells.isShared(it) } ?: emptyMap(),
    )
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
        prefs.edit().putString(KEY, WellDataJson.encode(data)).putString(KEY_SHEETS, SheetInputs.encode(sheetInputs)).apply()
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

    fun resetToWorkbook() {
        data = WellData()
        sheetInputs = emptyMap()
        scheduleSave(immediate = true)
    }

    fun nextTubularId(): Long = (data.string.maxOfOrNull { it.id } ?: 0L) + 1

    private fun load(): WellData =
        prefs.getString(KEY, null)?.let { WellDataJson.decode(it) } ?: WellData()

    private fun scheduleSave(immediate: Boolean = false) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (!immediate) delay(350)
            val json = WellDataJson.encode(data)
            val sheets = SheetInputs.encode(sheetInputs)
            withContext(Dispatchers.IO) { prefs.edit().putString(KEY, json).putString(KEY_SHEETS, sheets).apply() }
        }
    }

    private companion object {
        const val KEY = "well_data_v1"
        const val KEY_THEME = "theme_mode"
        const val KEY_SHEETS = "sheet_inputs_v1"
    }
}
