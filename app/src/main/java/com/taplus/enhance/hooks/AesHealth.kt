package com.taplus.enhance.hooks

import com.taplus.enhance.reflect.*

import android.app.Activity
import android.os.Handler
import android.os.IInterface
import android.os.Process
import com.taplus.enhance.util.L
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.random.Random

/** Checks the AES client attached to the settings Activity by the system. */
internal object AesHealth {
    data class Status(
        val serviceVersion: String?,
        val clientVersion: String?,
        val serviceConnected: Boolean,
        val clientLoaded: Boolean,
    ) {
        val connected: Boolean get() = serviceConnected && clientLoaded
    }

    private val proxies = WeakHashMap<Activity, WeakReference<Any>>()
    private val observers = WeakHashMap<Activity, MutableSet<(Status) -> Unit>>()
    private var proxyClass: Class<*>? = null

    // Independent activity: use a local framework client, never a settings Fragment.
    fun connect(activity: Activity): Any? = runCatching {
        val cls = Class.forName("miui.contentcatcher.InterceptorProxy")
        proxyClass = cls
        val proxy = cls.getMethod("create", Activity::class.java).invoke(null, activity) ?: return null
        proxies[activity] = WeakReference(proxy)
        proxy
    }.getOrNull()

    fun observe(activity: Activity, observer: (Status) -> Unit): () -> Unit {
        observers.getOrPut(activity) { linkedSetOf() }.add(observer)
        refresh(activity)
        return {
            observers[activity]?.let { callbacks ->
                callbacks.remove(observer)
                if (callbacks.isEmpty()) observers.remove(activity)
            }
        }
    }

    private fun refresh(activity: Activity) {
        val callbacks = observers[activity]?.toList()?.takeIf { it.isNotEmpty() } ?: return
        val cls = proxyClass
        val proxy = proxies[activity]?.get()
        val worker = if (proxy == null) null else runCatching {
            cls?.field("mHandler")?.get(proxy) as? Handler
        }.getOrNull()
        val check = Runnable {
            val helper = checkClient(activity, cls, proxy, worker)
            val status = Status(
                serviceVersion(activity),
                clientVersion(helper),
                checkService(cls?.classLoader ?: activity.classLoader),
                helper != null,
            )
            activity.runOnUiThread {
                if (activity.isDestroyed || proxies[activity]?.get() !== proxy) return@runOnUiThread
                val active = observers[activity] ?: return@runOnUiThread
                callbacks.forEach { callback ->
                    if (callback in active) callback(status)
                }
            }
        }
        if (worker == null || !worker.post(check)) Thread(check, "TaplusAesHealth").start()
    }

    private fun checkService(loader: ClassLoader?): Boolean = runCatching {
        val manager = Class.forName("miui.contentcatcher.sdk.ContentCatcherManager", false, loader)
        val instance = manager.getMethod("getInstance").invoke(null)
        val service = manager.getDeclaredMethod("getContentCatcherService")
            .apply { isAccessible = true }.invoke(instance) as? IInterface
        service?.asBinder()?.pingBinder() == true
    }.getOrElse {
        L.w("AesHealth", "AES service check: ${it.cause ?: it}")
        false
    }

    @Suppress("DEPRECATION")
    private fun serviceVersion(activity: Activity): String? = runCatching {
        activity.packageManager.getPackageInfo(com.taplus.enhance.config.Config.CATCHER, 0)
            .versionName?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun clientVersion(helper: Class<*>?): String? = runCatching {
        val client = helper ?: run {
            if (!com.taplus.enhance.config.Config.addonAvailable()) return null
            val loader = dalvik.system.PathClassLoader("/dev/taplus/client.jar", Activity::class.java.classLoader)
            Class.forName("com.taplus.inject.ClientHealth", false, loader)
        }
        (client.getMethod("version").invoke(null) as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun checkClient(activity: Activity, cls: Class<*>?, proxy: Any?, worker: Handler?): Class<*>? {
        if (cls == null || proxy == null || worker == null || activity.isDestroyed) return null
        return runCatching {
            val get = cls.getMethod("getInterceptor")
            if (get.invoke(proxy) == null) {
                val state = cls.field("mState")?.get(proxy) ?: return null
                val ensure = worker.javaClass.methodsAny("ensureInterceptorCreatedAndReplayState")
                    .singleOrNull { it.parameterCount == 3 } ?: return null
                ensure.invoke(worker, proxy, activity, state)
            }
            val interceptor = get.invoke(proxy) ?: return null
            val loader = interceptor.javaClass.classLoader
            val helper = Class.forName("com.taplus.inject.ClientHealth", false, loader)
            if (helper.classLoader !== loader) return null
            val ping = helper.getMethod("ping", Any::class.java, Long::class.javaPrimitiveType)
            val challenge = Random.nextLong()
            val actual = ping.invoke(null, interceptor, challenge)
            helper.takeIf { actual == (challenge xor Process.myPid().toLong()) }
        }.getOrElse {
            L.w("AesHealth", "Client DEX check: ${it.cause ?: it}")
            null
        }
    }
}
