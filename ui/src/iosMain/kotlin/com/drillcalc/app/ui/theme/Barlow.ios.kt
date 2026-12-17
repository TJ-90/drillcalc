package com.drillcalc.app.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSFileManager
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
internal actual val barlow: FontFamily by lazy {
    val fonts = listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).mapNotNull { weight ->
        val name = "barlow_${weight.weight}"
        val path = NSBundle.mainBundle.pathForResource(name, "ttf") ?: return@mapNotNull null
        val data = NSFileManager.defaultManager.contentsAtPath(path) ?: return@mapNotNull null
        val bytes = ByteArray(data.length.toInt())
        bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        Font(name, bytes, weight)
    }
    if (fonts.isEmpty()) FontFamily.Default else FontFamily(*fonts.toTypedArray())
}
