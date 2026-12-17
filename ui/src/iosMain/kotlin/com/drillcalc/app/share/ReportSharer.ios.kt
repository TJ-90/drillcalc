package com.drillcalc.app.share

import androidx.compose.runtime.Composable
import com.drillcalc.core.spec.Report
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import platform.Foundation.NSItemProvider
import platform.UIKit.UIActivityItemsConfiguration
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

@Composable
actual fun rememberReportSharer(): ReportSharer = IosReportSharer

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private object IosReportSharer : ReportSharer {
    override suspend fun share(build: suspend () -> Report) {
        try {
            val report = build()
            val provider = NSItemProvider(item = ReportPdf.render(report), typeIdentifier = "com.adobe.pdf")
            provider.suggestedName = ReportPdf.fileName(report)
            val items = UIActivityItemsConfiguration(itemProviders = listOf(provider))
            val sheet = UIActivityViewController(activityItemsConfiguration = items)
            present(sheet) ?: error("no screen to present the share sheet on")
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
