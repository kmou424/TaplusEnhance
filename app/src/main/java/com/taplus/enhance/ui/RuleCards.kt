package com.taplus.enhance.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.taplus.enhance.copydirect.CustomRules
import com.taplus.enhance.copydirect.RuleFormat
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SearchBarDefaults
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Layout adapted from KernelSU's Miuix ModuleItem (GPL-3.0).
@Composable
internal fun RuleCard(
    entry: RuleFormat.Entry,
    details: String,
    onDetails: () -> Unit,
    onToggle: ((Boolean) -> Unit)? = null,
    action: String,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val tint = colors.onSurfaceContainer.copy(alpha = if (isSystemInDarkTheme()) 0.7f else 0.9f)
    val secondary = colors.secondaryContainer.copy(alpha = 0.8f)
    val hasDescription = entry.desc.isNotBlank()
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
        onClick = if (hasDescription) ({ expanded = !expanded }) else null,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                Text(entry.name, fontSize = 17.sp, fontWeight = FontWeight(550), color = colors.onSurfaceContainer)
                val version = entry.versionName.ifBlank { entry.version.toString() }
                Text("版本: $version", Modifier.padding(top = 2.dp), fontSize = 12.sp,
                    fontWeight = FontWeight(550), color = colors.onSurfaceVariantSummary)
                Text("作者: ${entry.author.ifBlank { "—" }}", Modifier.padding(bottom = 1.dp), fontSize = 12.sp,
                    fontWeight = FontWeight(550), color = colors.onSurfaceVariantSummary)
            }
            if (onToggle != null) Switch(checked = entry.enabled, onCheckedChange = onToggle)
        }
        if (hasDescription) {
            Text(entry.desc, Modifier.fillMaxWidth().padding(top = 2.dp).animateContentSize(tween(280)),
                fontSize = 14.sp, color = colors.onSurfaceVariantSummary,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), thickness = 0.5.dp,
            color = colors.dividerLine)
        Row {
            CardAction(details, CodeIcon, 22, secondary, tint, onDetails)
            Spacer(Modifier.weight(1f))
            val update = action == "更新"
            val icon = when (action) {
                "删除" -> MiuixIcons.Symbol.Delete.toImageVector()
                "更新" -> MiuixIcons.Symbol.UploadCloud.toImageVector()
                "安装" -> MiuixIcons.Symbol.Download.toImageVector()
                else -> null
            }
            CardAction(action, icon, 20, if (update) colors.tertiaryContainer.copy(alpha = 0.6f) else secondary,
                if (update) colors.onTertiaryContainer.copy(alpha = 0.8f) else tint, onAction)
        }
    }
}

@Composable
private fun CardAction(label: String, image: ImageVector?, size: Int, background: Color, tint: Color, click: (() -> Unit)?) {
    Row(
        modifier = Modifier.heightIn(min = 35.dp).widthIn(min = 35.dp).clip(CircleShape)
            .background(background).then(if (click == null) Modifier else Modifier.clickable(onClick = click))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (image != null) Icon(image, null, Modifier.size(size.dp), tint = tint)
        Text(label, Modifier.padding(start = if (image == null) 0.dp else 4.dp, end = 2.dp),
            color = if (click == null) tint.copy(alpha = 0.55f) else tint,
            fontWeight = FontWeight.Medium, fontSize = 15.sp)
    }
}

private val CodeIcon = ImageVector.Builder("Code", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(9.4f, 16.6f); lineTo(4.8f, 12f); lineTo(9.4f, 7.4f); lineTo(8f, 6f)
        lineTo(2f, 12f); lineTo(8f, 18f); close()
        moveTo(14.6f, 16.6f); lineTo(19.2f, 12f); lineTo(14.6f, 7.4f); lineTo(16f, 6f)
        lineTo(22f, 12f); lineTo(16f, 18f); close()
    }
}.build()

@Composable
internal fun RuleRepoList(
    entries: List<RuleFormat.Entry>,
    installed: List<RuleFormat.Entry>,
    loading: Boolean,
    refreshing: Boolean,
    failure: String?,
    onRefresh: () -> Unit,
    onDetails: (RuleFormat.Entry) -> Unit,
    onInstall: (RuleFormat.Entry) -> Unit,
    padding: PaddingValues,
    listState: LazyListState,
    scroll: ScrollBehavior,
    backdrop: LayerBackdrop,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyword = query.trim()
    val filtered = entries.filter { it.name.contains(keyword, ignoreCase = true) || it.author.contains(keyword, ignoreCase = true) }
    val local = installed.associateBy { it.id }
    val pullToRefreshState = rememberPullToRefreshState()
    val searchTop = padding.calculateTopPadding() + 12.dp
    val listPadding = PaddingValues(start = 12.dp, end = 12.dp,
        top = searchTop + SearchBarDefaults.InputFieldMinHeight + 18.dp,
        bottom = padding.calculateBottomPadding() + 28.dp)
    Box(Modifier.fillMaxSize()) {
        PullToRefresh(
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface),
            topAppBarScrollBehavior = scroll,
            isRefreshing = refreshing,
            pullToRefreshState = pullToRefreshState,
            onRefresh = onRefresh,
            refreshTexts = listOf("继续下拉刷新", "松开立即刷新", "正在刷新…", "刷新完成"),
            contentPadding = listPadding,
        ) {
            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                    when {
                        loading && entries.isEmpty() -> Text("正在加载规则…", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        entries.isEmpty() && failure != null -> Text("网络拉取失败",
                            color = MiuixTheme.colorScheme.error)
                        entries.isEmpty() -> Text("仓库暂无有效规则", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        else -> Text("没有匹配的规则", color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            } else {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(),
                    contentPadding = listPadding) {
                    if (failure != null) item {
                        Text("网络拉取失败，显示本地缓存", fontSize = 12.sp, textAlign = TextAlign.End,
                            color = MiuixTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp))
                    }
                    items(filtered, key = { it.id }) { entry ->
                        val version = local[entry.id]?.version
                        val action = when {
                            version == null -> "安装"
                            entry.version > version -> "更新"
                            else -> "已安装"
                        }
                        RuleCard(entry, "查看参数", { onDetails(entry) }, action = action,
                            onAction = if (action == "已安装") null else ({ onInstall(entry) }),
                            modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp))
                    }
                }
            }
        }
        Box(Modifier.padding(top = searchTop, start = 12.dp, end = 12.dp)) {
            RepoSearchField(query, { query = it }, backdrop)
        }
    }
}

// InputField and the expanding cancel action follow AppMarket's SearchScreen (GPL-3.0).
@Composable
private fun RepoSearchField(query: String, onQueryChange: (String) -> Unit, backdrop: LayerBackdrop) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var expanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissSearchInput = {
        focusManager.clearFocus()
        keyboardController?.hide()
        Unit
    }
    val size = SearchBarDefaults.InputFieldMinHeight
    val glass = Modifier.glassPanel(
        backdrop = backdrop, shape = GlassShape(size / 2),
        style = GlassDefaults.style(isSystemInDarkTheme()), shading = false,
        material = GlassTopAppBarDefaults.buttonMaterial(), stroke = GlassTopAppBarDefaults.buttonStroke(),
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        InputField(query = query, onQueryChange = onQueryChange, onSearch = { dismissSearchInput() },
            expanded = expanded, onExpandedChange = { expanded = it }, label = "搜索规则",
            interactionSource = interactionSource, color = Color.Transparent, trailingIcon = {},
            modifier = Modifier.weight(1f).then(glass))
        AnimatedVisibility(
            visible = focused || query.isNotEmpty(),
            enter = expandHorizontally(folmeSpring(0.9f, 0.38f), expandFrom = Alignment.End, clip = false),
            exit = shrinkHorizontally(folmeSpring(0.9f, 0.38f), shrinkTowards = Alignment.End, clip = false),
        ) {
            val opacity = transition.animateFloat(label = "cancelOpacity") {
                if (it == androidx.compose.animation.EnterExitState.Visible) 1f else 0f
            }
            IconButton(modifier = Modifier.padding(start = 8.dp).size(size).graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = opacity.value
            }.then(glass), onClick = {
                onQueryChange("")
                expanded = false
                dismissSearchInput()
            }) {
                Icon(MiuixIcons.Symbol.Close1.toImageVector(), "取消搜索", Modifier.size(22.dp),
                    tint = MiuixTheme.colorScheme.onSurface)
            }
        }
    }
}
