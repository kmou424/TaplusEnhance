package com.taplus.enhance.hooks

import com.taplus.enhance.reflect.*

import android.content.Context
import android.content.Intent
import com.taplus.enhance.storage.PortalStorage
import com.taplus.enhance.storage.ShareCache
import com.taplus.enhance.storage.StorageAccess
import com.taplus.enhance.util.L
import io.github.libxposed.api.XposedInterface

/** Supply a storage handle only to the module provider, including on cold reconnect. */
internal object PortalStorageHook {
    fun handle(ctx: Context) = StorageAccess.handle(ctx)

    fun install(api: XposedInterface, cl: ClassLoader) {
        val receive = cl.cls(PortalStorage.RECEIVER)?.method("onReceive", Context::class.java, Intent::class.java) ?: return
        api.hook(receive).intercept { chain ->
            val intent = chain.getArg(1) as? Intent
            if (intent?.action != PortalStorage.ACTION || !intent.getBooleanExtra(PortalStorage.CONNECT, false)) return@intercept chain.proceed()
            runCatching {
                val ctx = (chain.getArg(0) as Context).applicationContext
                checkNotNull(ctx.contentResolver.call(ShareCache.bridge, "connect", null, handle(ctx)))
            }.onFailure { L.w("Storage", "portal connection: ${it.javaClass.simpleName}") }
            null
        }
    }
}
