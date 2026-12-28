package com.taplus.enhance.hooks

import android.content.Context
import android.view.View
import com.taplus.enhance.config.Config
import com.taplus.enhance.reflect.*
import com.taplus.enhance.runtime.Runtime
import com.taplus.enhance.util.L
import io.github.libxposed.api.XposedInterface

/** Host clipboard editor hooks. */
object SettingsHook {
    internal fun installClipboardEditor(api: XposedInterface, cl: ClassLoader) {
        val splash = cl.cls("com.miui.contentextension.text.floatview.TaplusSplashFloatView") ?: return
        val showEditor = splash.method("showEditorCards") ?: return
        val clipboardCard = splash.field("mClipboardCard") ?: return
        val loadingCard = splash.field("mLoadingCard") ?: return
        val showClipboard = splash.method("showClipboardFloatView") ?: return
        val startLoading = splash.method("lambda\$initView\$0") ?: return
        val isClipboard = splash.field("mIsClipboardView") ?: return
        val hide = splash.method("hideSplashFloatView", BOOL) ?: return
        val base = cl.cls("com.miui.contentextension.text.floatview.BaseFloatView") ?: return
        val context = base.field("mContext") ?: return
        val finishing = base.field("mIsFinishing") ?: return

        fun editorEnabled(popup: Any): Boolean {
            if (Runtime.retired) return true
            val setting = Config.EDIT_CLIPBOARD
            return Config.globalString(context.get(popup) as? Context, setting.key)
                ?.toBooleanStrictOrNull() ?: setting.default
        }

        api.hook(startLoading).intercept { chain ->
            val popup = chain.getThisObject() ?: return@intercept chain.proceed()
            if (!isClipboard.getBoolean(popup) || editorEnabled(popup)) return@intercept chain.proceed()
            if (!finishing.getBoolean(popup)) {
                // Start the clipboard cards directly, without the loading card's entrance animation.
                showClipboard.invoke(popup)
                L.i("Settings", "clipboard loading skipped")
            }
            null
        }
        api.hook(showEditor).intercept { chain ->
            val popup = chain.getThisObject() ?: return@intercept chain.proceed()
            if (editorEnabled(popup)) return@intercept chain.proceed()
            val card = clipboardCard.get(popup) as? View ?: return@intercept chain.proceed()
            val loading = loadingCard.get(popup) as? View ?: return@intercept chain.proceed()
            card.visibility = View.GONE
            loading.visibility = View.GONE

            // Allow asynchronous recommendations to populate the window before releasing an empty task.
            val root = loading.rootView
            val ctx = root.context
            val nerGroup = root.findViewById<android.view.ViewGroup>(
                ctx.resources.getIdentifier("ner_group", "id", ctx.packageName)
            )
            loading.postDelayed({
                if (Runtime.retired || !loading.isAttachedToWindow) return@postDelayed
                runCatching {
                    val hasNativeCards = listOf("mDeviceRecommendCards", "mRecommendCards").any { field ->
                        (popup.fieldDeep(field)?.get(popup) as? List<*>)?.isNotEmpty() == true
                    }
                    if (nerGroup?.childCount == 0 && !hasNativeCards) hide.invoke(popup, true)
                }.onFailure { L.w("Settings", "dismiss empty clipboard window: ${it.cause ?: it}") }
            }, 6000L)
            null
        }
    }
}
