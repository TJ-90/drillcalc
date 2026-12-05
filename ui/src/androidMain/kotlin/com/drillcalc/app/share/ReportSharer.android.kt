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
                    val file = withContext(Dispatchers.IO) { ReportPdf.write(context.cacheDir, report) }
                    ReportPdf.share(context, file, report)
                }.onFailure {
                    if (it is CancellationException) throw it
                    Toast.makeText(context, "Could not share the report", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
