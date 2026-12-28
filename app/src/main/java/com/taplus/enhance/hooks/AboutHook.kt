package com.taplus.enhance.hooks

import com.taplus.enhance.reflect.*

import android.app.Activity
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import com.taplus.enhance.ui.AboutPage
import com.taplus.enhance.update.UpdateMonitor
import com.taplus.enhance.runtime.Runtime
import com.taplus.enhance.util.L
import io.github.libxposed.api.XposedInterface
import java.util.IdentityHashMap

/** Use the host AboutActivity for lifecycle and back navigation, with a full miuix surface. */
object AboutHook {
    private const val ACTIVITY = "com.miui.contentextension.setting.activity.AboutActivity"
    private val pages = IdentityHashMap<Activity, AboutPage>()
    private var installed = false

    internal fun hasLivePage(): Boolean = pages.keys.any { !it.isDestroyed }

    fun install(api: XposedInterface, cl: ClassLoader) {
        if (installed) return
        cl.cls("com.miui.contentextension.App")?.method("onCreate")?.let { method ->
            api.hook(method).intercept { chain ->
                val result = chain.proceed()
                (chain.getThisObject() as? android.content.Context)?.let(UpdateMonitor::start)
                result
            }
        }
        Runtime.ctx()?.let(UpdateMonitor::start)
        val activity = cl.cls(ACTIVITY) ?: return
        val create = activity.method("onCreate", Bundle::class.java) ?: return
        val destroy = activity.methodDeep("onDestroy")?.second ?: return
        val transitions = listOf(
            "onStart" to Lifecycle.State.STARTED,
            "onResume" to Lifecycle.State.RESUMED,
            "onPause" to Lifecycle.State.STARTED,
            "onStop" to Lifecycle.State.CREATED,
        ).map { (name, state) ->
            (activity.methodDeep(name)?.second ?: return) to state
        }

        api.hook(destroy).intercept { chain ->
            val target = chain.getThisObject() as? Activity
            runCatching { pages.remove(target)?.dispose() }
                .onFailure { L.w("About", "dispose: $it") }
            chain.proceed()
        }
        for ((method, state) in transitions) {
            api.hook(method).intercept { chain ->
                val result = chain.proceed()
                pages[chain.getThisObject() as? Activity]?.moveTo(state)
                result
            }
        }
        api.hook(create).intercept { chain ->
            val result = chain.proceed()
            val target = chain.getThisObject() as? Activity ?: return@intercept result
            runCatching {
                pages.remove(target)?.dispose()
                val page = AboutPage(target)
                page.mount()
                pages[target] = page
            }.onFailure { L.w("About", "mount: $it") }
            result
        }
        installed = true
        L.i("About", "miuix about page hooked")
    }
}
