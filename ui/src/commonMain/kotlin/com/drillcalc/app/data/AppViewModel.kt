package com.drillcalc.app.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.drillcalc.app.ui.screens.Modules
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.core.DrillCalc
import com.drillcalc.core.ExcelTime
import com.drillcalc.core.HomeEntries
import com.drillcalc.core.KickReadings
import com.drillcalc.core.KillSheet
import com.drillcalc.core.PhoneWells
import com.drillcalc.core.Results
import com.drillcalc.core.ScreenChecks
import com.drillcalc.core.ScreenInputs
import com.drillcalc.core.WellData
import com.drillcalc.core.Wells
import com.drillcalc.core.epochMillis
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
class AppViewModel(private val store: KeyValueStore) : ViewModel() {

    private val loaded = runCatching { PhoneWells.read(store::getString, store::putString) }.getOrNull()
    private val opening = loaded ?: PhoneWells.empty()
    var storageFailed by mutableStateOf(loaded == null)
        private set

    private var checks by mutableStateOf(opening.checks)
    private var screen: String? = null
    private var now by mutableStateOf(epochMillis())
    private var entered by mutableStateOf(emptyMap<String, Set<String>>())
    val enteredReadings: Set<String> get() = entered[activeWellId].orEmpty()
    val scrAddress: String get() = "${"BCD"[data.killPump]}${21 + data.killScr}"
    val scrAmbiguous: Boolean get() = data.scrRows.count { it.spm == data.scrRows[data.killScr].spm } > 1
    val kickReady: Boolean get() = !scrAmbiguous && scrAddress in enteredReadings && enteredReadings.containsAll(KickReadings.shutIn)

    fun reading(address: String): Double? {
        if (address !in enteredReadings) return null
        return (WellDataCells.get(data, CellRef(WellDataCells.INPUT, address)) as? CellValue.Num)?.v
    }

    fun setReading(address: String, value: Double?) {
        require(address in KickReadings.addresses)
        val ref = CellRef(WellDataCells.INPUT, address)
        data = requireNotNull(WellDataCells.set(data, ref, CellValue.Num(value ?: 0.0)))
        val recorded = if (value == null) enteredReadings - address else enteredReadings + address
        entered = entered + (activeWellId to recorded)
        edited(address)
    }

    fun recheck() {
        now = epochMillis()
    }

    fun enterScreen(id: String) {
        screen = id
        recheck()
    }

    private val activeChecks get() = ScreenChecks(checks[activeWellId].orEmpty())

    private fun edited(reading: String? = null) {
        val ids = buildSet {
            screen?.let { add(it) }
            if (reading != null) {
                add("control")
                addAll(KillSheet.entries.map { it.id })
                if (reading in KickReadings.pressures) add("krp") else {
                    add("volumetric-method")
                    if (reading != "D12") add("influx-analysis")
                }
            }
        }
        val current = activeChecks
        if (!current.times.keys.containsAll(ids)) {
            recheck()
            val next = ids.fold(current) { state, id -> state.edited(id, now) }
            checks = checks + (activeWellId to next.times)
        }
        scheduleSave()
    }

    fun staleDate(id: String): String? {
        val stamp = activeChecks.staleAt(id, now) ?: return null
        if (stamp <= 0L) return ""
        val date = ExcelTime.serialToText(stamp / 86_400_000.0 + 25_569.0) ?: return ""
        return "$date UTC"
    }

    fun keepValues(id: String) {
        recheck()
        checks = checks + (activeWellId to activeChecks.keep(id, now).times)
        flush()
    }

    fun resetDescription(id: String): String = ScreenInputs.description(id)

    fun resetScreen(id: String) {
        val reset = ScreenInputs.reset(snapshot().active, id)
        data = reset.data
        sheetInputs = reset.inputs
        entered = entered + (activeWellId to (enteredReadings - ScreenInputs.clearedReadings(id)))
        checks = checks + (activeWellId to activeChecks.reset(id).times)
        flush()
    }

    private val unread = mutableSetOf<String>()

    private fun preference(key: String): String? = runCatching { store.getString(key) }.getOrElse {
        unread.add(key)
        null
    }

    private fun savePreference(key: String, text: String) {
        if (key !in unread) runCatching { store.putString(key, text) }.onFailure { storageFailed = true }
    }

    /**
     * Every saved well. The open well's entry is only as fresh as the last switch; read its live state from
     * [data] and [sheetInputs], and use [snapshot] when the whole list is needed.
     */
    var wells: Wells by mutableStateOf(opening.wells)
        private set

    var data: WellData by mutableStateOf(opening.wells.active.data)
        private set

    val results: Results by derivedStateOf { DrillCalc.compute(data) }

    var themeMode: ThemeMode by mutableStateOf(
        runCatching { ThemeMode.valueOf(preference(KEY_THEME) ?: "") }.getOrDefault(ThemeMode.SYSTEM),
    )
        private set

    fun chooseTheme(mode: ThemeMode) {
        themeMode = mode
        savePreference(KEY_THEME, mode.name)
    }

    // ---- Favourites and recents: entry ids, where the sheets of a family are the one entry ----

    /** In the order starred. Not part of any well's data. */
    var favourites: List<String> by mutableStateOf(HomeEntries.decode(preference(KEY_FAVOURITES)) { isKnownEntry(it) })
        private set

    /** Most recently closed first; Home shows the first few that are not favourites. */
    var recents: List<String> by mutableStateOf(HomeEntries.decode(preference(KEY_RECENTS)) { isKnownEntry(it) })
        private set

    /** The sheet each family of calculators was last open on; a family the well data cannot choose for reopens there. */
    var lastVariant: Map<String, String> by mutableStateOf(HomeEntries.decodeVariants(preference(KEY_VARIANTS)))
        private set

    fun noteVariant(family: String, variant: String) {
        if (lastVariant[family] == variant) return
        lastVariant = lastVariant + (family to variant)
        savePreference(KEY_VARIANTS, HomeEntries.encodeVariants(lastVariant))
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
        savePreference(KEY_FAVOURITES, HomeEntries.encode(favourites))
    }

    /** Called as a calculator closes, not as it opens, so Home does not reorder under the screen that is opening. */
    fun noteClosed(id: String) {
        val entry = HomeEntries.entryId(id)
        if (!isKnownEntry(entry)) return
        recents = HomeEntries.withRecent(recents, entry, RECENTS_KEPT)
        savePreference(KEY_RECENTS, HomeEntries.encode(recents))
    }

    // ---- Sheet calculators: the workbook's own formulas, run by the engine in :core ----

    private val engine = Dispatchers.Default.limitedParallelism(1)
    private val workbook: Workbook by lazy { Workbook.bundled() }

    /** What the user has typed into sheet calculators; shared well inputs live in [data] instead. */
    var sheetInputs: Map<CellRef, CellValue> by mutableStateOf(opening.wells.active.inputs)
        private set

    /** Writes an input cell. Shared well inputs go to [data]; null restores the workbook's value. */
    fun setCell(ref: CellRef, value: CellValue?) {
        if (ref.sheet == WellDataCells.INPUT && ref.addr in KickReadings.addresses) {
            setReading(ref.addr, (value as? CellValue.Num)?.v)
            return
        }
        val updated = value?.let { WellDataCells.set(data, ref, it) }
        if (updated != null) {
            update { updated }
            return
        }
        sheetInputs = if (value == null) sheetInputs - ref else sheetInputs + (ref to value)
        edited()
    }

    /** Evaluates cells with the current inputs, off the main thread. A cell that fails reads as an error. */
    suspend fun evaluate(
        cells: Collection<CellRef>,
        well: WellData,
        typed: Map<CellRef, CellValue>,
        recorded: Set<String>,
    ): Map<CellRef, CellValue> {
        val shared = WellDataCells.toCells(well)
        return withContext(engine) {
            // A saved input that no longer names a cell (a sheet renamed in a later workbook) is skipped on its own;
            // it must not take every other typed value down with it.
            val valid = typed.filterKeys { ref -> runCatching { workbook.formula(ref) }.isSuccess }
            val calc = runCatching { workbook.calc(shared + valid) }.getOrNull() ?: return@withContext emptyMap()
            cells.associateWith { ref ->
                val chartAddress = KickReadings.chartAddress(ref)
                when {
                    chartAddress != null && chartAddress !in recorded -> CellValue.Blank
                    ref == KickReadings.influx && ref !in typed -> CellValue.Blank
                    else -> runCatching { calc.value(ref) }.getOrElse { CellValue.Err("#ERROR") }
                }
            }
        }
    }

    /** For each cell: the formula text, or null for a constant. Used to tell inputs from results in tables. */
    suspend fun formulas(cells: Collection<CellRef>): Map<CellRef, String?> =
        withContext(engine) { cells.associateWith { ref -> runCatching { workbook.formula(ref) }.getOrNull() } }

    /** Writes pending edits now. Called when the app goes to the background. */
    fun flush() {
        saveJob?.cancel()
        saveWells()
    }

    /** Whether the home screen's entrance animation has already played this session. */
    var introPlayed by mutableStateOf(false)

    private var saveJob: Job? = null

    fun update(transform: (WellData) -> WellData) {
        val next = transform(data)
        if (next == data) return
        data = if (next.scrRows === data.scrRows) next else {
            val changed = next.scrRows.indices.filter { next.scrRows[it].spm != data.scrRows[it].spm }
            val invalid = changed.flatMap { row -> "BCD".map { "$it${21 + row}" } }
            entered = entered + (activeWellId to (enteredReadings - invalid.toSet()))
            next.copy(scrRows = next.scrRows.mapIndexed { index, row ->
                if (index in changed) row.copy(pressures = listOf(0.0, 0.0, 0.0)) else row
            })
        }
        edited()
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
        val next = current.add(name, copyOf = if (copyOpen) current.activeId else null)
        if (copyOpen) checks = checks + (next.activeId to activeChecks.times)
        val clean = KickReadings.clear(next.active)
        adopt(next.withActive(clean.data, clean.inputs))
    }

    fun renameWell(id: String, name: String) {
        wells = snapshot().rename(id, name)
        scheduleSave(immediate = true)
    }

    fun deleteWell(id: String) {
        val next = snapshot().delete(id)
        if (next.list.size == wells.list.size) return
        entered = entered - id
        checks = checks - id
        adopt(next)
    }

    fun nextTubularId(): Long = (data.string.maxOfOrNull { it.id } ?: 0L) + 1

    private fun saveWells() {
        if (loaded == null) return
        storageFailed = runCatching { store.putString(PhoneWells.KEY, PhoneWells(snapshot(), checks).encode()) }.isFailure
    }

    private fun scheduleSave(immediate: Boolean = false) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (!immediate) delay(350)
            saveWells()
        }
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_FAVOURITES = "favourites_v1"
        const val KEY_RECENTS = "recents_v1"
        const val KEY_VARIANTS = "variants_v1"

        /** More than Home shows, so a favourite among them does not leave the list short. */
        const val RECENTS_KEPT = 8
    }
}
