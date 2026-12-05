package com.drillcalc.app.share

import androidx.compose.runtime.Composable
import com.drillcalc.core.spec.Report

/** Hands a sheet's report to the phone's share sheet as a PDF. */
interface ReportSharer {
    /**
     * Builds the report and shares it. When [build] or the sharing fails the sharer tells the user itself, so the
     * caller has nothing to catch.
     */
    suspend fun share(build: suspend () -> Report)
}

@Composable
expect fun rememberReportSharer(): ReportSharer
