package hk.xbu.mcdl

import android.Manifest
import android.app.DownloadManager
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import hk.xbu.mcdl.GlassCard as Card
import hk.xbu.mcdl.GlassDialog as AlertDialog
import hk.xbu.mcdl.GlassProgress as LinearProgressIndicator
import hk.xbu.mcdl.GlassTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale

 data class DownloadMeta(val cat: String, val type: String, val version: String, val arch: String, val label: String) {
    fun json() = JSONObject().put("cat", cat).put("type", type).put("version", version).put("arch", arch).put("label", label)
    companion object {
        fun from(value: JSONObject) = DownloadMeta(value.getString("cat"), value.getString("type"), value.getString("version"), value.getString("arch"), value.optString("label"))
    }
}
data class PackageOption(val arch: String, val platform: String, val labels: List<String>)

@Composable
internal fun PackagePicker(section: Section, version: Version, visible: Boolean, onSelect: (DownloadMeta) -> Unit, onClose: () -> Unit) {
    CarrierPrompt(active = visible, onSwitch = onClose)
    var platform by remember { mutableStateOf<PackageOption?>(null) }
    AlertDialog(visible = visible, onDismissRequest = onClose, title = { Text("${version.version} · 选择${if (platform == null) "平台" else "变体"}") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            AppPageMotion(platform) { selectedPlatform ->
            Column {
            if (selectedPlatform == null) {
                if (version.packages.isEmpty()) Text("暂无可下载包体，请刷新版本后重试。")
                version.packages.forEach { option -> TextButton(onClick = { platform = option }) { Text(option.platform) } }
            } else {
                TextButton(onClick = { platform = null }) { Text("重新选择平台") }
                selectedPlatform.labels.ifEmpty { listOf("") }.forEach { label ->
                    TextButton(onClick = { onSelect(DownloadMeta(if (section.route.startsWith("/bds")) "bds" else "be",
                        if (section == Section.BE_BETA || section == Section.BDS_BETA) "beta" else "stable", version.version, selectedPlatform.arch, label)) }) {
                        Text("${selectedPlatform.platform} · ${label.ifBlank { "默认包体" }}")
                    }
                }
            }
        }
            }
            }
    }, confirmButton = {}, dismissButton = { TextButton(onClick = onClose) { Text("取消") } })
}

@Composable
internal fun DownloadVerification(meta: DownloadMeta, visible: Boolean, onClose: () -> Unit, onStarted: () -> Unit) {
    val context = LocalContext.current
    val origin = remember { SiteNodes.origin }
    val scope = rememberCoroutineScope()
    var permissionsReady by remember { mutableStateOf(false) }
    var permissionError by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionsReady = DownloadSettings.load(context).tree.isNotEmpty() || Build.VERSION.SDK_INT > 28 || ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        permissionError = if (permissionsReady) "" else "存储权限未授权；授权后才能验证并下载，不会提前消耗授权。"
    }
    fun requestPermissions() {
        val required = buildList {
            if (Build.VERSION.SDK_INT <= 28 && DownloadSettings.load(context).tree.isEmpty() && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (required.isEmpty()) permissionsReady = true else launcher.launch(required.toTypedArray())
    }
    LaunchedEffect(Unit) { requestPermissions() }
    AlertDialog(visible = visible, onDismissRequest = { if (!busy) onClose() }, title = { Text("应用内验证 · ${meta.version}") }, text = {
        Column(Modifier.heightIn(max = 450.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${meta.arch} · ${meta.label.ifBlank { "默认包体" }}")
            Text("使用应用前台服务下载到 Downloads/Mcdl；离开页面仍继续。通知被拒绝不影响启动，可在系统活动应用中查看服务。")
            if (!permissionsReady) {
                Text(permissionError.ifBlank { "正在检查下载权限…" })
                TextButton(onClick = { requestPermissions() }) { Text("授予下载权限") }
            } else if (!busy && error.isEmpty()) key(attempt) {
                Turnstile(origin) { token ->
                    if (visible && !busy) {
                        busy = true
                        scope.launch {
                            try {
                                val url = Api.downloadUrl(meta, token, origin)
                                // 服务必须在可见页面启动；授权只消费一次，不再探测 HEAD/gate。
                                DownloadStore.enqueue(context, url, meta, origin)
                                onStarted()
                            } catch (e: CancellationException) { throw e }
                            catch (e: ApiFailure) { error = e.message.orEmpty() }
                            catch (_: java.io.IOException) { error = "网络请求失败，授权结果可能不明，请到下载中心检查后重新验证。" }
                            catch (_: Exception) { error = "无法创建下载任务，请检查前台服务、存储与权限。" }
                            finally { busy = false }
                        }
                    }
                }
            }
            if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("正在验证授权并创建下载任务，请勿重复操作。") }
            if (error.isNotEmpty()) {
                Text(error, color = GlassTheme.colorScheme.error)
                TextButton(onClick = { error = ""; attempt++ }) { Text("重新验证并重试") }
            }
        }
    }, confirmButton = {}, dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("取消") } })
}

private fun size(bytes: Long): String = when {
    bytes < 0 -> "未知"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}

@Composable
internal fun DownloadTransferCard(title: String, status: String, rate: String, progress: Float?, active: Boolean, onOpen: (() -> Unit)? = null) {
    // Same Mochi task-card tokens and progress components, but no animated title/status.
    val defaults = ui.feice.mochi.basic.MochiTaskProgressCardDefaults
    val colors = defaults.colors()
    val theme = ui.feice.mochi.theme.MochiTheme
    ui.feice.mochi.basic.MochiSurface(shape = theme.shapes.extraLarge, modifier = Modifier.fillMaxWidth(),
        color = colors.container, contentColor = colors.title, onClick = onOpen) {
        Column(Modifier.fillMaxWidth().padding(defaults.Padding), verticalArrangement = Arrangement.spacedBy(defaults.Spacing)) {
            Column(verticalArrangement = Arrangement.spacedBy(defaults.DetailSpacing)) {
                Text(title, color = colors.title, style = theme.textStyles.body, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(status, color = colors.detail, style = theme.textStyles.subhead)
                Text(rate, color = colors.detail, style = theme.textStyles.subhead)
            }
            if (progress == null) {
                ui.feice.mochi.basic.MochiProgressBar(Modifier.fillMaxWidth(), color = colors.progress, trackColor = colors.track)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(defaults.Spacing),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    ui.feice.mochi.basic.MochiProgressBar(progress, Modifier.weight(1f), color = colors.progress, trackColor = colors.track)
                    val percent = (progress * 100f).toLong()
                    if (active) ui.feice.mochi.effect.content.MochiCounterText(percent, color = colors.detail,
                        style = theme.textStyles.footnote) { "$it%" }
                    else Text("$percent%", color = colors.detail, style = theme.textStyles.footnote)
                }
            }
        }
    }
}

internal const val APK_OPEN_MIME = "application/vnd.android.package-archive"

internal fun downloadOpenMime(title: String, stored: String?, provider: String?): String {
    val types = listOfNotNull(stored, provider).map { it.substringBefore(';').trim().lowercase(Locale.ROOT) }
    if (title.trimEnd().endsWith(".apk", ignoreCase = true) || APK_OPEN_MIME in types) return APK_OPEN_MIME
    return types.firstOrNull { it.isNotEmpty() && it != "application/octet-stream" } ?: "application/octet-stream"
}

internal fun DownloadStatus.canDeleteDownloadedFile(): Boolean =
    owned && status == DownloadManager.STATUS_SUCCESSFUL && uri.isNotBlank()

internal enum class DownloadBatchAction(val label: String, val confirm: Boolean = false) {
    Pause("暂停"), Resume("继续"), Cancel("取消下载", true), RemoveHistory("删除历史", true);

    fun applies(item: DownloadStatus): Boolean = when (this) {
        Pause -> item.owned && item.active
        Resume -> item.owned && item.status in listOf(DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_FAILED)
        Cancel -> item.active
        RemoveHistory -> !item.active && (item.owned || item.status != DownloadManager.STATUS_PAUSED)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadPage(onRetry: (DownloadMeta) -> Unit) {
    val context = LocalContext.current
    var downloads by remember { mutableStateOf(emptyList<DownloadStatus>()) }
    var error by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var pending by remember { mutableStateOf<Pair<DownloadBatchAction, Set<Long>>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ids = downloads.mapTo(linkedSetOf()) { it.id }
    val selection = selected.intersect(ids)
    val chosen = downloads.filter { it.id in selection }
    val single = chosen.singleOrNull()

    var awaitingInstallPermission by androidx.compose.runtime.saveable.rememberSaveable { mutableLongStateOf(0L) }
    var opening by remember { mutableStateOf(false) }

    fun openFile(item: DownloadStatus, promptPermission: Boolean = true) {
        if (opening || item.status != DownloadManager.STATUS_SUCCESSFUL) return
        opening = true
        scope.launch {
            try {
                val (uri, mime) = withContext(Dispatchers.IO) {
                    val (uri, storedMime) = DownloadStore.content(context, item)
                    check(uri.scheme == "content")
                    val resolved = downloadOpenMime(item.title, storedMime, context.contentResolver.getType(uri))
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { }
                        ?: throw java.io.FileNotFoundException()
                    uri to resolved
                }
                val apk = mime == APK_OPEN_MIME
                if (apk && !context.packageManager.canRequestPackageInstalls()) {
                    if (promptPermission) {
                        awaitingInstallPermission = item.id
                        try {
                            context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                android.net.Uri.parse("package:${context.packageName}")))
                            Toast.makeText(context, "允许本应用安装未知应用后返回", Toast.LENGTH_LONG).show()
                        } catch (e: RuntimeException) {
                            awaitingInstallPermission = 0L
                            Toast.makeText(context, "请在系统设置中允许本应用安装未知应用，再点击安装。", Toast.LENGTH_LONG).show()
                        }
                    } else Toast.makeText(context, "未授予安装权限，未启动安装。", Toast.LENGTH_LONG).show()
                    return@launch
                }
                context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    clipData = ClipData.newRawUri("下载文件", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                })
            } catch (e: CancellationException) { throw e }
            catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(context, if (downloadOpenMime(item.title, item.mime, null) == APK_OPEN_MIME)
                    "系统安装器不可用，请检查系统应用。" else "没有可打开此格式的应用。", Toast.LENGTH_LONG).show()
            } catch (_: java.io.FileNotFoundException) {
                Toast.makeText(context, "文件不存在或已被移动，请重新下载。", Toast.LENGTH_LONG).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, "无法读取文件或启动安装，请检查文件和安装权限。", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(context, "无法打开该下载文件。", Toast.LENGTH_LONG).show()
            } finally { opening = false }
        }
    }

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        val id = awaitingInstallPermission
        if (id != 0L) {
            awaitingInstallPermission = 0L
            scope.launch {
                val item = withContext(Dispatchers.IO) { runCatching { DownloadStore.query(context).firstOrNull { it.id == id } }.getOrNull() }
                if (item != null) openFile(item, promptPermission = false)
            }
        }
    }

    fun runBatch(action: DownloadBatchAction, requested: Set<Long>, deleteFiles: Set<Long> = emptySet()) {
        if (busy || requested.isEmpty()) return
        busy = true
        error = ""
        scope.launch {
            try {
                val (done, skipped, failed) = withContext(Dispatchers.IO) {
                    val latest = DownloadStore.query(context).associateBy { it.id }
                    val done = mutableSetOf<Long>()
                    var skipped = 0
                    var failed = 0
                    for (id in requested) {
                        val item = latest[id]
                        if (item == null || !action.applies(item)) { skipped++; continue }
                        try {
                            when (action) {
                                DownloadBatchAction.Pause -> DownloadStore.pause(context, id)
                                DownloadBatchAction.Resume -> DownloadStore.resume(context, id)
                                DownloadBatchAction.Cancel -> {
                                    if (!item.owned && DownloadStore.query(context).none { it.id == id && it.active }) {
                                        skipped++
                                        continue
                                    }
                                    DownloadStore.cancel(context, id)
                                }
                                DownloadBatchAction.RemoveHistory -> {
                                    val deleteFile = id in deleteFiles
                                    if (deleteFile && !item.canDeleteDownloadedFile()) { skipped++; continue }
                                    DownloadStore.remove(context, item, deleteFile)
                                }
                            }
                            done += id
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failed++ }
                    }
                    Triple(done, skipped, failed)
                }
                selected = selected - done
                if (skipped != 0 || failed != 0) error = "${action.label}：成功 ${done.size} 项，跳过 $skipped 项，失败 $failed 项。"
                else Toast.makeText(context, "${action.label}：已处理 ${done.size} 项", Toast.LENGTH_SHORT).show()
                downloads = withContext(Dispatchers.IO) { DownloadStore.query(context) }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "${action.label}未完成，请刷新列表后重试。" }
            finally { busy = false }
        }
    }
    LaunchedEffect(Unit) {
        DownloadStore.changes.collect {
            try { downloads = withContext(Dispatchers.IO) { DownloadStore.query(context) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "无法读取下载记录，请稍后重试。" }
        }
    }
    // 兼容旧系统DownloadManager任务；自管下载由进度事件立即刷新。
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            try { downloads = withContext(Dispatchers.IO) { DownloadStore.query(context) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "无法读取下载记录，请稍后重试。" }
        }
    }
    RetainedDialog(pending) { (action, requested), visible ->
        val fileIds = downloads.filter { it.id in requested && it.canDeleteDownloadedFile() }.mapTo(linkedSetOf()) { it.id }
        var deleteFile by remember(action, requested) { mutableStateOf(false) }
        AlertDialog(visible = visible, onDismissRequest = { pending = null }, title = { Text("${action.label} ${requested.size} 项？") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (action == DownloadBatchAction.Cancel) Text("取消所选下载并清理未完成的文件，记录仍保留。")
                else {
                    Text("移除所选已暂停或已结束的任务记录。已暂停任务的未完成缓存会清理。")
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        ui.feice.mochi.basic.MochiCheckbox(checked = deleteFile && fileIds.isNotEmpty(),
                            enabled = fileIds.isNotEmpty(), onCheckedChange = { deleteFile = it },
                            modifier = Modifier.semantics { contentDescription = "同时删除已下载文件" })
                        Text(if (fileIds.isEmpty()) "同时删除已下载文件（无可删除文件）" else "同时删除已下载文件（${fileIds.size} 项）")
                    }
                    Text(if (deleteFile && fileIds.isNotEmpty()) "勾选的文件将永久删除，无法从下载中心恢复。"
                        else "不勾选则保留所有已下载完成的文件。", style = GlassTheme.typography.bodySmall)
                }
            }
        }, confirmButton = { TextButton(onClick = {
            val files = if (action == DownloadBatchAction.RemoveHistory && deleteFile) fileIds else emptySet()
            pending = null
            runBatch(action, requested, files)
        }) { Text(if (action == DownloadBatchAction.RemoveHistory && deleteFile && fileIds.isNotEmpty()) "删除记录和文件" else "确认") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("返回") } })
    }
    Column(Modifier.fillMaxSize()) {
        Text("下载中心", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), style = GlassTheme.typography.headlineSmall)
        if (ids.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(enabled = !busy && selection != ids, onClick = { selected = ids }) { Text("全选") }
                    TextButton(enabled = !busy, onClick = { selected = ids - selection }) { Text("反选") }
                    TextButton(enabled = !busy && selection.isNotEmpty(), onClick = { selected = emptySet() }) { Text("清空选择") }
                }
                Text(if (busy) "正在处理…" else "已选 ${selection.size} / ${ids.size} 项", style = GlassTheme.typography.bodySmall)
                if (selection.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DownloadBatchAction.entries.forEach { action ->
                        val eligible = chosen.filter { action.applies(it) }.mapTo(linkedSetOf()) { it.id }
                        if (eligible.isNotEmpty()) TextButton(enabled = !busy, onClick = {
                            if (action.confirm) pending = action to eligible else runBatch(action, eligible)
                        }) { Text("${action.label} (${eligible.size})") }
                    }
                    if (single?.status == DownloadManager.STATUS_SUCCESSFUL)
                        TextButton(enabled = !busy && !opening, onClick = { openFile(single) }) {
                            Text(if (downloadOpenMime(single.title, single.mime, null) == APK_OPEN_MIME) "安装 APK" else "打开文件")
                        }
                    val meta = single?.takeUnless { it.active }?.meta?.takeUnless { it.cat == "app" }
                    if (meta != null) TextButton(enabled = !busy, onClick = { onRetry(meta) }) { Text("重新验证下载") }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalDockSpace.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (error.isNotEmpty()) item { Text(error, color = GlassTheme.colorScheme.error) }
            if (downloads.isEmpty()) item { Text("暂无下载记录") }
            items(downloads, key = { it.id }) { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    ui.feice.mochi.basic.MochiCheckbox(checked = item.id in selection, enabled = !busy,
                        onCheckedChange = { checked ->
                            val current = selected.intersect(ids)
                            selected = if (checked) current + item.id else current - item.id
                        }, modifier = Modifier.semantics { contentDescription = "选择 ${item.title}" })
                    Column(Modifier.weight(1f)) {
                        val status = if (item.owned) item.detail else "旧系统任务 · " + when (item.status) {
                            DownloadManager.STATUS_PENDING -> "系统排队中（reason=${item.reason}）；可手动取消移除"
                            DownloadManager.STATUS_RUNNING -> "下载中"
                            DownloadManager.STATUS_PAUSED -> "已暂停（reason=${item.reason}）"
                            DownloadManager.STATUS_SUCCESSFUL -> "下载完成"
                            DownloadManager.STATUS_FAILED -> "下载失败（reason=${item.reason}）"
                            -1 -> "已取消"
                            else -> "任务已被系统移除"
                        }
                        val completed = item.status == DownloadManager.STATUS_SUCCESSFUL
                        val fraction = when {
                            completed -> 1f
                            item.total > 0 -> (item.bytes.toDouble() / item.total).coerceIn(0.0, .9999).toFloat()
                            item.active -> null
                            else -> 0f
                        }
                        DownloadTransferCard(
                            title = item.title, progress = fraction, status = buildString {
                                append(status)
                                if (item.owned && !completed) append("\n额外重试 ${item.currentRetry}/${item.retryLimit} 次")
                            }, rate = "${size(item.bytes)} / ${if (item.total > 0) size(item.total) else "未知大小"}" +
                                if (item.active) " · ${size(item.speed)}/s" else "",
                            active = item.active,
                            onOpen = if (completed && !busy && !opening) ({ openFile(item) }) else null
                        )
                    }
                }
            }
        }
    }
}
