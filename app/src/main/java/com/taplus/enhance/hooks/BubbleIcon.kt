package com.taplus.enhance.hooks

import com.taplus.enhance.reflect.*

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.view.View
import com.taplus.enhance.browser.BrowserRouting
import com.taplus.enhance.util.L
import io.github.libxposed.api.XposedInterface

/** Bind action bubbles to the installed app icon before the host queues its image load. */
internal object BubbleIcon {
    private val bindingIcon = ThreadLocal<Drawable>()

    const val WEBSITE_ENABLED = BrowserRouting.WEBSITE_ENABLED
    const val SYSTEM_BROWSER = BrowserRouting.SYSTEM_BROWSER

    fun browserChoices(ctx: Context) = BrowserRouting.browserChoices(ctx)
    fun browserChoice(ctx: Context) = BrowserRouting.browserChoice(ctx)
    fun saveBrowserChoice(ctx: Context, choice: String) = BrowserRouting.saveBrowserChoice(ctx, choice)
    fun defaultBrowser(ctx: Context) = BrowserRouting.defaultBrowser(ctx)
    fun selectedBrowser(ctx: Context, choice: String = BrowserRouting.browserChoice(ctx)) =
        BrowserRouting.selectedBrowser(ctx, choice)
    fun websiteIntent(ctx: Context, intent: Intent) = BrowserRouting.websiteIntent(ctx, intent)
    fun localIcon(ctx: Context, intent: Intent?, website: Boolean = false) =
        BrowserRouting.localIcon(ctx, intent, website)

    fun <T> withLocalIcon(icon: Drawable, bind: () -> T): T {
        val previous = bindingIcon.get()
        bindingIcon.set(icon)
        return try {
            bind()
        } finally {
            if (previous == null) bindingIcon.remove() else bindingIcon.set(previous)
        }
    }

    fun install(api: XposedInterface, cl: ClassLoader) {
        val clipboardUtils = cl.cls("com.miui.contentextension.clipboard.utils.ClipboardUtils") ?: return
        // The host adds its own URL card for clipboard NER type 2 before the rule cards.
        clipboardUtils.method("generateNerEntityListByType", Context::class.java, String::class.java, INT)?.let { entities ->
            api.hook(entities).intercept { chain ->
                val ctx = chain.getArg(0) as? Context
                if (chain.getArg(2) == 2 && ctx != null && browserChoice(ctx) == "off") emptyList<Any>()
                else chain.proceed()
            }
        }
        val buildIntent = clipboardUtils.method("generateNerIntent", Context::class.java, String::class.java, String::class.java) ?: return
        api.hook(buildIntent).intercept { chain ->
            val intent = chain.proceed()
            if (intent !is Intent || chain.getArg(1) != "URL") return@intercept intent
            val ctx = chain.getArg(0) as? Context ?: return@intercept intent
            runCatching { websiteIntent(ctx, intent) }.getOrDefault(intent)
        }

        val entity = cl.cls("com.miui.contentextension.data.recognition.Entity") ?: return
        val base = cl.cls("com.miui.contentextension.text.cardview.TaplusRecommendBaseCard") ?: return
        val shrink = cl.cls("com.miui.contentextension.text.cardview.TaplusRecommendShrinkCard") ?: return
        val bind = base.method("bindNerInfo", entity) ?: return
        val load = cl.cls("com.miui.contentextension.view.SourceIcon")
            ?.method("loadIcon", Drawable::class.java, String::class.java) ?: return
        val clipboard = cl.cls("com.miui.contentextension.services.TextContentExtensionService")
            ?.method("getClipboardContent") ?: return

        api.hook(load).intercept { chain ->
            val local = bindingIcon.get()
            if (local == null) chain.proceed() else chain.proceed(arrayOf<Any>(local, ""))
        }
        api.hook(bind).intercept { chain ->
            val card = chain.getThisObject() as? View ?: return@intercept chain.proceed()
            if (!shrink.isInstance(card) || bindingIcon.get() != null) return@intercept chain.proceed()
            val icon = runCatching {
                val category = chain.getArg(0).callNoArgs("getEntityClass") as? String ?: return@runCatching null
                if (category !in setOf("URL", "LOC", "TEL", "MAIL")) return@runCatching null
                val text = clipboard.invoke(null) as? String
                val intent = buildIntent.invoke(null, card.context, category, text) as? Intent
                localIcon(card.context, intent, website = category == "URL")
            }.onFailure { L.w("BubbleIcon", "local icon unavailable: ${it.javaClass.simpleName}") }.getOrNull()
            if (icon == null) chain.proceed() else withLocalIcon(icon) { chain.proceed() }
        }
        L.i("BubbleIcon", "local action icon binding installed")
    }
}
