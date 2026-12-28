package com.taplus.enhance.storage

import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Parcelable
import com.taplus.enhance.runtime.Runtime

/** Binder endpoint behind the module provider: only the module UID may read staged files or gestures. */
internal object StorageAccess {
    fun handle(ctx: Context) = Bundle().apply {
        putBinder(PortalStorage.CONNECT, Access(ctx.applicationContext))
    }

    private class Access(private val app: Context) : Binder() {
        private val moduleUid = app.packageManager.getPackageUid("io.github.peacegm365.TaplusEnhance", 0)

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != PortalStorage.OPEN && code != PortalStorage.GESTURES) return super.onTransact(code, data, reply, flags)
            if (Runtime.retired || reply == null) return false
            if (getCallingUid() != moduleUid) throw SecurityException("Module access only")
            data.enforceInterface(PortalStorage.CONNECT)
            val argument = data.readString()
            val identity = clearCallingIdentity()
            try {
                if (code == PortalStorage.OPEN) {
                    val file = ShareCache.file(app, requireNotNull(argument))
                    val fd = try { ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }
                        catch (_: java.io.FileNotFoundException) { null }
                    reply.writeNoException()
                    reply.writeTypedObject(fd, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                } else {
                    val result = GestureStore.access(app, argument)
                    reply.writeNoException()
                    reply.writeBundle(result)
                }
                return true
            } finally { restoreCallingIdentity(identity) }
        }
    }
}
