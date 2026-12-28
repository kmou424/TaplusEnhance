package com.taplus.enhance.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.taplus.enhance.config.Config

/** Keep the native launcher's existing ContentResolver contract. */
class HomeGestureProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        check(Binder.getCallingUid() == Process.SYSTEM_UID ||
            callingPackage in setOf("com.miui.home", "com.miui.securitycore", Config.HOST)) {
            "Unauthorized gesture configuration caller"
        }
        val change = when (method) {
            "load" -> null
            "set" -> requireNotNull(arg).let { if ('=' in it) it else "$it=${extras?.getString("value").orEmpty()}" }
            else -> error("Unknown gesture operation")
        }
        return PortalStorage.gestures(requireNotNull(context), change)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
