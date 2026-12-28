package com.taplus.enhance.hooks

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import com.taplus.enhance.reflect.cls
import com.taplus.enhance.ui.PortalSettingsPage
import com.taplus.enhance.util.L
import io.github.libxposed.api.XposedInterface
import java.util.IdentityHashMap

/** Mount only on the portal's own main settings Activity, regardless of the caller. */
internal object PortalEntry {
    private const val TARGET = "com.miui.contentextension.setting.activity.MainSettingsActivity"
    private val pages = IdentityHashMap<Activity, PortalSettingsPage>()
    fun hasLivePage() = pages.isNotEmpty()

    fun install(api: XposedInterface, loader: ClassLoader) {
        val host = checkNotNull(loader.cls(TARGET))
        fun method(name: String, vararg args: Class<*>) = generateSequence<Class<*>>(host) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredMethod(name, *args) }.getOrNull() }.first()
        api.hook(method("onActivityResult", Integer.TYPE, Integer.TYPE, Intent::class.java)).intercept { chain ->
            val page = pages[chain.getThisObject() as? Activity]
            if (page != null && page.onFileResult(chain.getArg(0) as Int, chain.getArg(1) as Int, chain.getArg(2) as? Intent)) null
            else chain.proceed()
        }
        api.hook(method("onBackPressed")).intercept { chain ->
            val page = pages[chain.getThisObject() as? Activity]
            if (page == null) chain.proceed() else { page.back(); null }
        }
        api.hook(method("onCreate", Bundle::class.java)).intercept { chain ->
            val result = chain.proceed()
            val activity = chain.getThisObject() as? Activity ?: return@intercept result
            if (activity.javaClass != host || activity.isFinishing || pages.containsKey(activity)) return@intercept result
            val page = PortalSettingsPage(activity)
            runCatching {
                page.mount()
                pages[activity] = page
                activity.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(a: Activity, state: Bundle?) = Unit
                    override fun onActivityStarted(a: Activity) = page.moveTo(Lifecycle.State.STARTED)
                    override fun onActivityResumed(a: Activity) = page.moveTo(Lifecycle.State.RESUMED)
                    override fun onActivityPaused(a: Activity) = page.moveTo(Lifecycle.State.STARTED)
                    override fun onActivityStopped(a: Activity) = page.moveTo(Lifecycle.State.CREATED)
                    override fun onActivitySaveInstanceState(a: Activity, state: Bundle) = Unit
                    override fun onActivityDestroyed(a: Activity) {
                        pages.remove(a)?.dispose()
                        a.unregisterActivityLifecycleCallbacks(this)
                    }
                })
            }.onFailure {
                pages.remove(activity)
                page.dispose()
                L.w("PortalEntry", "Cannot mount settings: $it")
            }
            result
        }
    }
}
