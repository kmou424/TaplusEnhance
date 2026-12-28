package com.taplus.enhance.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.taplus.enhance.R
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils

/** The same anchored icon-to-menu transform used by AppMarket's download manager. */
@Composable
internal fun UpdateMenu(backdrop: Backdrop?, onSettings: () -> Unit) {
    var show by remember { mutableStateOf(false) }
    var panelAttached by remember { mutableStateOf(false) }
    val anchor = rememberGlassPopupAnchor()
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val description = stringResource(R.string.update_more)
    val settings = stringResource(R.string.update_settings)
    val tint = MiuixTheme.colorScheme.onSurface
    val icon: @Composable () -> Unit = {
        Canvas(Modifier.size(24.dp)) {
            for (i in 0..2) drawCircle(tint, 1.6.dp.toPx(), Offset(size.width / 2, size.height * (i + 1) / 4))
        }
    }
    GlassIconButton(
        onClick = { show = true },
        modifier = Modifier.glassPopupAnchor(anchor, cornerRadius = buttonSize / 2)
            .semantics { contentDescription = description; role = Role.Button },
        size = buttonSize,
        inheritTopBarMaterial = false,
        backdrop = backdrop,
    ) {
        Box(Modifier.glassPopupAnchorContent(anchor)) { icon() }
    }
    // The full-screen menu must be outside the top bar's bounds and recorded backdrop.
    // Retain its host until the panel leaves composition so the closing animation completes.
    if (show || panelAttached) {
        val panel = remember {
            Modifier.composed {
                DisposableEffect(Unit) {
                    panelAttached = true
                    onDispose { panelAttached = false }
                }
                Modifier
            }
        }
        MiuixPopupUtils.PopupLayout(
            visible = remember { mutableStateOf(true) },
            enableWindowDim = false,
            enableBackHandler = false,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
        ) {
            Box(Modifier.fillMaxSize()) {
                GlassIconDropdownMenu(
                    show = show,
                    onDismissRequest = { show = false },
                    anchor = anchor,
                    anchorContent = icon,
                    entries = listOf(DropdownEntry(items = listOf(DropdownItem(text = settings, onClick = onSettings)))),
                    backdrop = backdrop,
                    modifier = panel,
                )
            }
        }
    }
}
