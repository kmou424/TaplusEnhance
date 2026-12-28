package com.taplus.enhance.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import com.taplus.enhance.util.L

/** Host-independent browser preference and URL routing shared by rules, UI and the bubble hook. */
internal object BrowserRouting {
    const val WEBSITE_ENABLED = "copy_website_enabled"
    private const val BROWSER_PACKAGE = "taplus_copy_website_browser"
    const val SYSTEM_BROWSER = "default"
    private const val OFF = "off"

    // A hostless URL excludes apps registered only for their own domains.
    private fun browserProbe() = Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE)

    fun browserChoices(ctx: Context): Map<String, String> {
        val pm = ctx.packageManager
        val choices = linkedMapOf(OFF to "关闭", SYSTEM_BROWSER to "系统默认")
        pm.queryIntentActivities(browserProbe(), PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo }.filter { it.exported && it.packageName != "android" && it.packageName != "com.android.intentresolver" }
            .distinctBy { it.packageName }
            .map { it.packageName to it.applicationInfo.loadLabel(pm).toString() }
            .sortedBy { it.second }.toMap(choices)
        return choices
    }

    fun browserChoice(ctx: Context): String {
        val resolver = ctx.contentResolver
        if (Settings.Secure.getInt(resolver, WEBSITE_ENABLED, 1) == 0) return OFF
        return Settings.Secure.getString(resolver, BROWSER_PACKAGE) ?: SYSTEM_BROWSER
    }

    fun saveBrowserChoice(ctx: Context, choice: String): Boolean = runCatching {
        val resolver = ctx.contentResolver
        if (choice != OFF && !Settings.Secure.putString(resolver, BROWSER_PACKAGE, choice)) return false
        Settings.Secure.putInt(resolver, WEBSITE_ENABLED, if (choice == OFF) 0 else 1)
    }.onFailure { L.w("BubbleIcon", "browser choice: $it") }.getOrDefault(false)

    fun defaultBrowser(ctx: Context): String? {
        return ctx.packageManager.resolveActivity(browserProbe(), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeUnless { it == "android" || it == "com.android.intentresolver" }
    }

    fun selectedBrowser(ctx: Context, choice: String = browserChoice(ctx)): String? {
        if (choice == OFF) return null
        if (choice != SYSTEM_BROWSER && browserProbe().setPackage(choice).resolveActivity(ctx.packageManager) != null) return choice
        return defaultBrowser(ctx)
    }

    /** Only for the dedicated open-website action, never an app-specific rule. */
    fun websiteIntent(ctx: Context, intent: Intent): Intent? {
        if (intent.action != Intent.ACTION_VIEW || (intent.scheme != "https" && intent.scheme != "http")) return intent
        val choice = browserChoice(ctx)
        if (choice == OFF) return null
        val browser = selectedBrowser(ctx, choice) ?: return intent
        val target = Intent(intent).setComponent(null).setPackage(browser).addCategory(Intent.CATEGORY_BROWSABLE)
        return if (target.resolveActivity(ctx.packageManager) != null) target else intent
    }

    fun localIcon(ctx: Context, intent: Intent?, website: Boolean = false): Drawable {
        val pm = ctx.packageManager
        val pkg = (if (website) intent?.`package` ?: selectedBrowser(ctx) else null) ?: intent?.let {
            it.component?.packageName ?: it.`package`
                ?: pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }
        val icon = pkg?.takeUnless { it == "android" || it == "com.android.intentresolver" }
            ?.let { runCatching { pm.getApplicationIcon(it) }.getOrNull() }
        L.d("BubbleIcon", "action icon: ${if (icon != null) pkg else "system fallback"}")
        return icon ?: pm.defaultActivityIcon
    }
}
