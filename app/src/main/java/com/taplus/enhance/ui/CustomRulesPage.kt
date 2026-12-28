package com.taplus.enhance.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.taplus.enhance.browser.BrowserRouting
import com.taplus.enhance.config.Config
import com.taplus.enhance.copydirect.CopyDirectCatalog
import com.taplus.enhance.copydirect.CustomRules
import com.taplus.enhance.copydirect.RuleFormat
import com.taplus.enhance.copydirect.RuleRepository
import com.taplus.enhance.popup.SelectAllIconButton
import com.taplus.enhance.util.L
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Data and file actions for the Miuix copy-direct rule pages. */
internal class CustomRulesPage(private val activity: Activity) {
    private val clipboard get() = activity.getSystemService(ClipboardManager::class.java)
    private var repoLoad: java.util.concurrent.Future<*>? = null
    private var repoGeneration = 0
    private var disposed = false
    private var pendingExport: String? = null

    var rules by mutableStateOf<List<RuleFormat.Entry>>(emptyList())
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var repository by mutableStateOf<List<RuleFormat.Entry>>(emptyList())
        private set
    var refreshing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var mirrorEnabled by mutableStateOf(false)
        private set
    var mirrorUrl by mutableStateOf("")
        private set

    fun refreshMirror() {
        mirrorEnabled = Config.globalString(activity, Config.RULE_MIRROR_ENABLED) == "true"
        mirrorUrl = Config.globalString(activity, Config.RULE_MIRROR_URL).orEmpty()
    }

    fun loadRepository(manual: Boolean = false) {
        if (disposed) return
        val generation = ++repoGeneration
        repoLoad?.cancel(false)
        refreshing = manual
        loading = true
        failure = null
        if (repository.isEmpty()) repository = RuleRepository.cached(activity)
        repoLoad = RuleRepository.list(activity.applicationContext, onEntry = { entry ->
            if (!disposed && generation == repoGeneration) {
                repository = repository.filterNot { it.id == entry.id } + entry
            }
        }) { result ->
            if (!disposed && generation == repoGeneration) {
                refreshing = false
                loading = false
                result.onSuccess { repository = RuleRepository.cached(activity) }
                    .onFailure { failure = it.message ?: "网络错误" }
            }
        }
    }

    fun refresh() {
        failure = null
        runCatching { CustomRules.read(activity) }.onSuccess { rules = it }
            .onFailure { failure = it.message ?: "规则文件读取失败" }
    }

    fun toggle(row: RuleFormat.Entry, on: Boolean) {
        attempt { CustomRules.setEnabled(activity, row.id, on) }
        refresh()
    }

    fun install(row: RuleFormat.Entry) = attempt {
        val local = CustomRules.read(activity).firstOrNull { it.id == row.id }
        if (local == null || row.version > local.version) {
            CustomRules.merge(activity, listOf(row.copy(enabled = local?.enabled ?: row.enabled)))
            refresh()
        }
    }

    fun saveRule(row: RuleFormat.Entry): Boolean = attempt {
        CustomRules.merge(activity, listOf(RuleFormat.validateWrite(row)))
        refresh()
    }

    fun delete(entry: RuleFormat.Entry): Boolean = attempt {
        CustomRules.remove(activity, entry.id)
        refresh()
    }

    fun importClipboard() = attempt {
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.text?.toString()
        requireNotNull(text) { "剪贴板没有规则文本" }
        importJson(text)
    }

    fun importFile() = attempt {
        activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"), IMPORT)
    }

    fun beginExportFile(rows: List<RuleFormat.Entry>) {
        val json = RuleFormat.encode(rows)
        pendingExport = json
        activity.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "taplus-custom-rules.json"), EXPORT)
    }

    fun exportClipboard(rows: List<RuleFormat.Entry>) {
        val json = RuleFormat.encode(rows)
        clipboard.setPrimaryClip(ClipData.newPlainText("传送门自定义规则", json))
        notify("已复制 ${rows.size} 条规则")
    }

    fun saveMirror(value: String, enable: Boolean) {
        val address = if (!enable && value.isBlank()) "" else RuleRepository.mirrorAddress(value)
        val reload = enable != mirrorEnabled || (enable && address != mirrorUrl)
        if (address != mirrorUrl) {
            check(Config.putGlobalString(activity, Config.RULE_MIRROR_URL, address)) { "无法保存镜像设置" }
            mirrorUrl = address
        }
        if (enable != mirrorEnabled) {
            check(Config.putGlobalString(activity, Config.RULE_MIRROR_ENABLED, enable.toString())) { "无法保存镜像设置" }
            mirrorEnabled = enable
        }
        if (reload) loadRepository()
    }

    fun openRepoSite() = attempt {
        val browser = BrowserRouting.defaultBrowser(activity)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        browser?.let { intent.setPackage(it) }
        if (intent.resolveActivity(activity.packageManager) == null) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else activity.startActivity(intent)
    }

    fun onFileResult(request: Int, result: Int, data: Intent?) {
        val export = pendingExport
        if (request == EXPORT) pendingExport = null
        if (result != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        attempt {
            when (request) {
                IMPORT -> importJson(checkNotNull(activity.contentResolver.openInputStream(uri)).use(RuleFormat::readText))
                EXPORT -> {
                    checkNotNull(activity.contentResolver.openOutputStream(uri, "wt")).use {
                        it.write(checkNotNull(export) { "导出已失效，请重新选择规则" }.toByteArray())
                    }
                    notify("已保存 JSON")
                }
                else -> return@attempt
            }
        }
    }

    private fun importJson(text: String) {
        val rows = RuleFormat.decode(text)
        require(rows.isNotEmpty()) { "JSON 中没有规则" }
        CustomRules.merge(activity, rows)
        refresh()
        notify("已导入 ${rows.size} 条规则")
    }

    private fun attempt(block: () -> Unit): Boolean = runCatching(block).onFailure {
        val error = it.cause ?: it
        L.w("Settings", "custom rule action failed: $error")
        notify(error.message ?: "操作失败")
    }.isSuccess

    private fun notify(text: String) = Toast.makeText(activity, text, Toast.LENGTH_SHORT).show()

    fun dispose() {
        disposed = true
        repoGeneration++
        repoLoad?.cancel(true)
        repoLoad = null
    }

    companion object {
        const val IMPORT = 0x5441
        const val EXPORT = 0x5442
        private const val REPO_URL = "https://github.com/peacegm365/TaplusEnhance-modules"
    }
}

@Composable
internal fun CopyRuleEditorDialog(
    activity: Activity,
    existing: RuleFormat.Entry?,
    readOnly: Boolean,
    onDismiss: () -> Unit,
    onSave: (RuleFormat.Entry) -> Boolean,
    onDelete: (() -> Unit)? = null,
) {
    val row = remember(existing) { existing ?: RuleFormat.Entry() }
    val name = remember(row) { mutableStateOf(row.name) }
    val pkg = remember(row) { mutableStateOf(row.pkg) }
    val trigger = remember(row) { mutableStateOf(row.trigger) }
    val extract = remember(row) { mutableStateOf(row.extract) }
    val template = remember(row) { mutableStateOf(row.template) }
    val pageName = remember(row) {
        CopyDirectCatalog.read(activity).sections.firstOrNull { it.key == row.pageId }?.title ?: row.pageId
    }
    val pageId = remember(row) { mutableStateOf(pageName) }
    val switchTitle = remember(row) { mutableStateOf(row.switchTitle) }
    val author = remember(row) { mutableStateOf(row.author) }
    val version = remember(row) { mutableStateOf(if (row.version > 0) row.version.toString() else "") }
    val versionName = remember(row) { mutableStateOf(row.versionName) }
    val desc = remember(row) { mutableStateOf(row.desc) }
    var error by remember { mutableStateOf<String?>(null) }
    val fields = listOf(
        "规则名称" to name, "目标应用包名（可选）" to pkg, "匹配正则" to trigger,
        "提取正则（可选）" to extract, "跳转模板" to template,
        "设置页面（可选）" to pageId, "设置页开关标题" to switchTitle,
        "作者名（可选）" to author, "版本号" to version, "版本名" to versionName,
        "规则说明（可选）" to desc,
    )
    val title = when {
        readOnly -> "规则参数"
        existing == null -> "添加规则"
        else -> "编辑规则"
    }
    val save: () -> Unit = {
        val versionText = version.value.trim()
        val versionInt = if (versionText.isEmpty()) 0 else versionText.toIntOrNull()
        if (versionInt == null || versionInt < 0) {
            error = "版本号必须是非负整数"
        } else {
            error = null
            if (onSave(row.copy(
                name = name.value, pkg = pkg.value, trigger = trigger.value, extract = extract.value,
                template = template.value, pageId = pageId.value, switchTitle = switchTitle.value,
                author = author.value, version = versionInt, versionName = versionName.value, desc = desc.value,
            ))) onDismiss()
        }
    }
    GlassDialog(
        onDismissRequest = onDismiss,
        show = true,
        backdrop = null,
        title = title,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                fields.forEach { (label, value) ->
                    TextField(value = value.value, onValueChange = { value.value = it }, label = label,
                        singleLine = true, enabled = !readOnly, modifier = Modifier.fillMaxWidth())
                }
            }
            error?.let { message ->
                Text(message, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    readOnly -> GlassDialogButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Primary,
                    ) { Text("关闭") }
                    existing == null -> {
                        GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                        GlassDialogButton(onClick = save, modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary) { Text("保存") }
                    }
                    else -> {
                        if (onDelete != null) GlassDialogButton(
                            onClick = { error = null; onDelete() },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Destructive,
                        ) { Text("删除") }
                        GlassDialogButton(onClick = save, modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary) { Text("保存") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CopyDeleteDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Boolean,
) {
    GlassDialog(
        onDismissRequest = onDismiss,
        show = true,
        backdrop = null,
        title = "删除规则？",
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
            GlassDialogButton(
                onClick = { if (onConfirm()) onDismiss() },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) { Text("删除") }
        }
    }
}

@Composable
internal fun CopyExportDialog(
    rows: List<RuleFormat.Entry>,
    onDismiss: () -> Unit,
    onConfirm: (List<RuleFormat.Entry>) -> Unit,
) {
    var selected by remember(rows) { mutableStateOf(emptySet<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val allSelected = rows.isNotEmpty() && selected.size == rows.size
    val confirm: () -> Unit = {
        val chosen = rows.filter { it.id in selected }
        if (chosen.isEmpty()) error = "请至少选择一条规则"
        else runCatching { onConfirm(chosen) }
            .onFailure { error = (it.cause ?: it).message ?: "操作失败" }
            .onSuccess { onDismiss() }
    }
    GlassDialog(
        onDismissRequest = onDismiss,
        show = true,
        backdrop = null,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("选择要导出的规则", style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                SelectAllIconButton(allSelected) {
                    selected = if (allSelected) emptySet() else rows.map { it.id }.toSet()
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                rows.forEach { row ->
                    val checked = row.id in selected
                    val toggle: () -> Unit = {
                        selected = if (checked) selected - row.id else selected + row.id
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable(onClick = toggle).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(state = if (checked) ToggleableState.On else ToggleableState.Off, onClick = toggle)
                        Spacer(Modifier.width(12.dp))
                        Text(row.name, modifier = Modifier.weight(1f))
                    }
                }
            }
            error?.let { message ->
                Text(message, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                GlassDialogButton(onClick = confirm, modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary) { Text("导出") }
            }
        }
    }
}

@Composable
internal fun CopyMirrorDialog(
    initialUrl: String,
    initialEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, Boolean) -> Unit,
) {
    var enabled by remember { mutableStateOf(initialEnabled) }
    var value by remember(initialUrl) { mutableStateOf(initialUrl) }
    var error by remember { mutableStateOf<String?>(null) }
    val save: () -> Unit = {
        runCatching { onSave(value, enabled) }
            .onFailure { error = (it.cause ?: it).message ?: "操作失败" }
            .onSuccess { onDismiss() }
    }
    GlassDialog(
        onDismissRequest = onDismiss,
        show = true,
        backdrop = null,
        title = "镜像站地址",
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("镜像下载", modifier = Modifier.weight(1f), color = MiuixTheme.colorScheme.onSurface)
                Switch(checked = enabled, onCheckedChange = { enabled = it })
            }
            TextField(value = value, onValueChange = { value = it }, label = "https://",
                singleLine = true, modifier = Modifier.fillMaxWidth())
            error?.let { message ->
                Text(message, color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("取消") }
                GlassDialogButton(onClick = save, modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary) { Text("保存") }
            }
        }
    }
}
