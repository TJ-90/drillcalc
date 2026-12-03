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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth, like the workbook: one [WellData] that every screen reads and edits,
 * and one [Results] recomputed whenever any input changes.
 */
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
            withContext(Dispatchers.IO) { prefs.edit().putString(KEY, json).apply() }
        }
    }

    private companion object {
        const val KEY = "well_data_v1"
        const val KEY_THEME = "theme_mode"
    }
}
