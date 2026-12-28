package com.taplus.enhance.popup

import com.taplus.enhance.compose.applyMiuixGlass

import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DropdownSurface(modifier: Modifier, radiusDp: Int) {
    val fallback = MiuixTheme.colorScheme.surfaceContainer.toArgb()
    AndroidView(modifier = modifier, factory = { ctx ->
        View(ctx).apply {
            background = GradientDrawable().apply {
                cornerRadius = radiusDp * ctx.resources.displayMetrics.density
                setColor(fallback)
            }
            clipToOutline = true
            doOnAttach { applyMiuixGlass(passWindowBlur = false) }
        }
    })
}
