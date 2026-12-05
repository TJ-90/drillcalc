package com.drillcalc.app.share

import androidx.compose.runtime.Composable
import com.drillcalc.core.spec.Report

// The PDF and the iPhone's share sheet come in their own change; until then the row does nothing.
@Composable
actual fun rememberReportSharer(): ReportSharer = object : ReportSharer {
    override suspend fun share(build: suspend () -> Report) {}
}
