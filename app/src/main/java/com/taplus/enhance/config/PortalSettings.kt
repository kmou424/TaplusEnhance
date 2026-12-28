package com.taplus.enhance.config

import com.taplus.enhance.browser.BrowserRouting
import android.content.Context
import android.provider.Settings
import com.taplus.enhance.hooks.ScreenHoldHook

/** Settings are written by the portal's own settings Activity. */
internal object PortalSettings {
    const val ENABLE = ScreenHoldHook.K_ENABLED
    const val MODE = "support_long_press_mode"
    const val BROWSER = "browser_choice"
    const val CLIP = "taplus_clipboard_mode"
    val addon = listOf(Config.APP_HOLD, Config.LAYOUT, Config.FORMAT_CONVERSION, Config.STICKER_FRAME_CAPTURE)
    private val toggles = (Config.SWITCHES + addon + Config.EDIT_CLIPBOARD).map { it.key }.toSet()
    private val sections = setOf("copy_password_enabled", "copy_address_enabled", "copy_tracking_number_enabled", "copy_link_enabled", "copy_website_enabled")
    private val apps = Regex("copy_app_check_[A-Za-z0-9._]{1,200}")

    fun write(ctx: Context, key: String, value: String): Boolean {
        val cr = ctx.contentResolver
        fun mode(n: Int) = Settings.System.putInt(cr, MODE, n) && Settings.Global.putInt(cr, MODE, n)
        val flag = value.toBooleanStrictOrNull()
        val n = value.toIntOrNull()
        return when (key) {
            BROWSER -> value in BrowserRouting.browserChoices(ctx) && BrowserRouting.saveBrowserChoice(ctx, value)
            ENABLE, CLIP -> {
                if (flag == null || !Settings.System.putInt(cr, key, if (flag) 1 else 0)) return false
                val keep = Settings.System.getInt(cr, CLIP, 0) == 1 ||
                    (ctx.resources.configuration.smallestScreenWidthDp < 600 && Settings.System.getInt(cr, ENABLE, 0) == 1)
                Settings.System.putInt(cr, "open_content_extension_clipboard_mode", if (keep) 1 else 0)
            }
            MODE -> n != null && n in 0..2 && (n != 1 || Config.set(ctx, Config.LONG_PRESS_DRAG, false)) && mode(n)
            Config.LONG_PRESS_DRAG -> flag != null && (!flag || Settings.System.getInt(cr, MODE, 1) != 1 || mode(2)) && Config.set(ctx, key, flag)
            Config.NATIVE_HOLD_DELAY, Config.DRAG_HOLD_DELAY -> n != null && n in Config.NATIVE_HOLD_CHOICES &&
                Config.putGlobalString(ctx, key, value) && (key != Config.NATIVE_HOLD_DELAY || Settings.System.putInt(cr, "support_long_press_time_out", n))
            Config.FORCE_HOLD_EXTRA -> n != null && n in Config.FORCE_HOLD_EXTRA_CHOICES && Config.putGlobalString(ctx, key, value)
            Config.DOUBLE_PRESS_INTERVAL -> n != null && n in Config.DOUBLE_PRESS_CHOICES && Config.putGlobalString(ctx, key, value)
            in toggles -> flag != null && Config.set(ctx, key, flag)
            else -> flag != null && (key in sections || apps.matches(key)) && Settings.Secure.putInt(cr, key, if (flag) 1 else 0)
        }
    }
}
