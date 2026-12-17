package com.drillcalc.app.share

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.util.LruCache
import java.io.FileNotFoundException
import java.util.UUID

/** The chooser and the receiving app may open the same report separately, including for random access. */
class ReportProvider : ContentProvider() {
    companion object {
        private val reports = LruCache<Uri, ByteArray>(4)
        private val reader by lazy { Handler(HandlerThread("ReportReader").apply { start() }.looper) }

        internal fun publish(context: Context, name: String, bytes: ByteArray): Uri {
            val uri = Uri.Builder().scheme("content").authority("${context.packageName}.files")
                .appendPath(UUID.randomUUID().toString()).appendPath(name).build()
            reports.put(uri, bytes)
            reader.postDelayed({ reports.remove(uri) }, 60 * 60 * 1000L)
            return uri
        }
    }

    override fun onCreate() = true

    override fun getType(uri: Uri) = if (reports.get(uri) != null) "application/pdf" else null

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?,
    ): MatrixCursor? {
        val bytes = reports.get(uri) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            val row = newRow()
            for (column in columns) row.add(when (column) {
                OpenableColumns.DISPLAY_NAME -> uri.lastPathSegment
                OpenableColumns.SIZE -> bytes.size.toLong()
                else -> null
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        val bytes = reports.get(uri) ?: throw FileNotFoundException("Report expired")
        val storage = requireNotNull(context?.getSystemService(StorageManager::class.java))
        return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = bytes.size.toLong()

            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                if (offset >= bytes.size) return 0
                val start = offset.toInt()
                val count = minOf(size, bytes.size - start)
                bytes.copyInto(data, 0, start, start + count)
                return count
            }

            override fun onRelease() = Unit
        }, reader)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
