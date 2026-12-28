package com.taplus.enhance.storage

import android.content.ContentValues
import android.content.ContentProvider
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.taplus.enhance.config.Config
import java.io.FileNotFoundException

/** Grant the portal one transferable read URI without copying the file into this app. */
class ShareCacheProvider : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        check(callingPackage == Config.HOST && (method == "grant" || method == "connect"))
        PortalStorage.attach(requireNotNull(extras?.getBinder(PortalStorage.CONNECT)))
        if (method == "connect") return Bundle.EMPTY
        val uri = Uri.parse(requireNotNull(arg))
        ShareCache.sharedName(uri)
        val identity = Binder.clearCallingIdentity()
        try {
            requireNotNull(context).grantUriPermission(Config.HOST, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return Bundle.EMPTY
        } finally { Binder.restoreCallingIdentity(identity) }
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/** Non-exported. Android checks the individual URI grant before delivering an external read. */
class SharedFileProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read only")
        val name = ShareCache.sharedName(uri)
        return PortalStorage.open(requireNotNull(context), name) ?: throw FileNotFoundException(name)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val name = ShareCache.sharedName(uri)
        val supported = listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val columns = projection?.filter { it in supported } ?: supported
        val cursor = MatrixCursor(columns.toTypedArray(), 1)
        val size = try { openFile(uri, "r").use { it.statSize } } catch (_: FileNotFoundException) { return cursor }
        cursor.addRow(columns.map { if (it == OpenableColumns.SIZE) size else uri.getQueryParameter("displayName") ?: name })
        return cursor
    }

    override fun getType(uri: Uri): String {
        val extension = ShareCache.sharedName(uri).substringAfterLast('.').lowercase()
        if (extension == "apng") return "image/apng"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
