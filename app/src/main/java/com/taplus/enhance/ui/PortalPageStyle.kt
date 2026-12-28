package com.taplus.enhance.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PortalPageTopBar(
    title: String,
    onBack: () -> Unit,
    backdrop: LayerBackdrop?,
    listState: LazyListState,
    expandable: Boolean = false,
    actions: @Composable (Float) -> Unit = {},
    titleColor: Color = MiuixTheme.colorScheme.onSurface,
    scrollBehavior: ScrollBehavior? = null,
) {
    // The large title can consume the scroll before the list moves.
    val scrolled = remember(listState, expandable, scrollBehavior) {
        derivedStateOf {
            listState.canScrollBackward ||
                (expandable && (scrollBehavior?.state?.collapsedFraction ?: 0f) > 0f)
        }
    }
    val surfaceAlpha = if (scrolled.value) 1f else 0f
    GlassTopAppBar(
        title = title,
        isContentScrolled = scrolled.value,
        expandable = expandable,
        actions = { actions(surfaceAlpha) },
        progressiveBlur = true,
        backdrop = backdrop,
        scrollBehavior = scrollBehavior,
        titleAlpha = { titleColor.alpha },
        navigationIcon = {
            PortalBackButton(backdrop, onBack, surfaceAlpha)
        },
    )
}

@Composable
internal fun PortalBarButton(
    backdrop: LayerBackdrop?, surfaceAlpha: Float, onClick: () -> Unit,
    modifier: Modifier = Modifier, content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        surfaceAlpha = surfaceAlpha,
        inheritTopBarMaterial = false,
        backdrop = backdrop,
        size = GlassTopAppBarDefaults.ButtonSize,
        style = GlassDefaults.style(isSystemInDarkTheme()),
        content = content,
    )
}

@Composable
internal fun PortalBackButton(backdrop: LayerBackdrop?, onBack: () -> Unit, surfaceAlpha: Float = 1f) {
    val direction = LocalLayoutDirection.current
    PortalBarButton(backdrop, surfaceAlpha, onBack) {
        Icon(MiuixIcons.Symbol.ChevronForward.toImageVector(), contentDescription = "返回",
            modifier = Modifier.size(24.dp).offset(x = (-2).dp).graphicsLayer {
                scaleX = if (direction == LayoutDirection.Ltr) -1f else 1f
            },
            tint = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun PortalPageCard(
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    shape: RoundedCornerShape? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = isSystemInDarkTheme()
    // Match AppMarket's about cards: background sampling, then its light/dark color blends.
    val blends = remember(dark) {
        if (dark) listOf(BlendColorEntry(Color(0x757A7A7A), BlurBlendMode.Luminosity))
        else listOf(
            BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
            BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
        )
    }
    Card(
        modifier = modifier.then(if (shape != null) Modifier.clip(shape) else Modifier)
            .then(if (backdrop != null) Modifier.textureBlur(
            backdrop = backdrop,
            shape = shape ?: RoundedCornerShape(16.dp),
            blurRadius = 60f,
            colors = BlurColors(blendColors = blends),
        ) else Modifier),
        colors = CardDefaults.defaultColors(
            color = if (backdrop != null) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer,
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
        cornerRadius = if (shape != null) 0.dp else CardDefaults.CornerRadius,
        insideMargin = insideMargin,
        content = content,
    )
}
