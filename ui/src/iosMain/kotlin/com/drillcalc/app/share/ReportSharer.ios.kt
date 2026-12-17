package com.drillcalc.app.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.drillcalc.core.spec.Report
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import platform.Foundation.NSItemProvider
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

internal val LocalReportSharer = staticCompositionLocalOf<ReportSharer> { error("Missing iPhone share sheet") }

@Composable
actual fun rememberReportSharer(): ReportSharer = LocalReportSharer.current

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosReportSharer(private val shareSheet: (NSItemProvider) -> UIViewController) : ReportSharer {
    override suspend fun share(build: suspend () -> Report) {
        try {
            val report = build()
            val provider = NSItemProvider(item = ReportPdf.render(report), typeIdentifier = "com.adobe.pdf")
            provider.suggestedName = ReportPdf.fileName(report)
            present(shareSheet(provider)) ?: error("no screen to present the share sheet on")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // As Android's toast does: the sharer tells the user, the caller has nothing to catch.
            val alert = UIAlertController.alertControllerWithTitle("Could not share the report", message = null, preferredStyle = UIAlertControllerStyleAlert)
            alert.addAction(UIAlertAction.actionWithTitle("OK", style = UIAlertActionStyleDefault, handler = null))
            present(alert)
        }
    }

    /** Presents [controller] over whatever is on top of the app's window; null when the app has no window. */
    private fun present(controller: UIViewController): Unit? {
        var top: UIViewController = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
        while (true) top = top.presentedViewController ?: break
        top.presentViewController(controller, animated = true, completion = null)
        return Unit
    }
}
