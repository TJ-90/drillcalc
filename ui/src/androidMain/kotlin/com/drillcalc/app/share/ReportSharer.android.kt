package com.drillcalc.app.share

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.drillcalc.core.spec.Report
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
actual fun rememberReportSharer(): ReportSharer {
    val context = LocalContext.current
    return remember(context) {
        object : ReportSharer {
            override suspend fun share(build: suspend () -> Report) {
                runCatching {
                    val report = build()
                    val bytes = withContext(Dispatchers.Default) { ReportPdf.render(report) }
                    ReportPdf.share(context, bytes, report)
                }.onFailure {
                    if (it is CancellationException) throw it
                    Toast.makeText(context, "Could not share the report", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
