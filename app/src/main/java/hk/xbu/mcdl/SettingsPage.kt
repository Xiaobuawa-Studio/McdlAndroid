package hk.xbu.mcdl

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import hk.xbu.mcdl.GlassDialog as AlertDialog
import hk.xbu.mcdl.GlassProgress as LinearProgressIndicator
import hk.xbu.mcdl.GlassSecondaryButton as OutlinedButton
import hk.xbu.mcdl.GlassTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

@Composable
internal fun SettingsPage(vm: McdlViewModel, monet: Boolean, onMonet: (Boolean) -> Unit,
                          palette: MonetPalette, onPalette: (MonetPalette) -> Unit) {
    val c = LocalContext.current
    var settings by remember { mutableStateOf(DownloadSettings.load(c)) }
    var error by remember { mutableStateOf("") }
    fun save(value: DownloadSettings) {
        try { value.save(c); settings = value } catch (_: Exception) { error = "设置保存失败" }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) try {
            c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            check(androidx.documentfile.provider.DocumentFile.fromTreeUri(c, uri)?.canWrite() == true)
            save(settings.copy(tree = uri.toString()))
        } catch (_: Exception) { error = "无法保留此目录的写入权限，请重新选择" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp + LocalDockSpace.current), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("设置", style = GlassTheme.typography.headlineSmall)
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("外观", style = GlassTheme.typography.titleLarge)
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("莫奈取色", Modifier.weight(1f))
                    ui.feice.mochi.basic.MochiSwitch(checked = monet && MonetAvailable,
                        onCheckedChange = onMonet, enabled = MonetAvailable)
                }
                Text(if (MonetAvailable) "使用系统壁纸色生成强调色，保留 iOS 毛玻璃和冷灰背景。" else "需 Android 12 或更高版本，当前使用 iOS 默认配色。",
                    style = GlassTheme.typography.bodySmall, color = GlassTheme.colorScheme.onSurfaceVariant)
                AppContentVisibility(monet && MonetAvailable) { MonetPalettePicker(palette, onPalette) }
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
          Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("访问节点", style = GlassTheme.typography.titleLarge)
        Text("节点列表仅由主站提供，验证可用后才切换；已有下载继续使用创建时节点。", style = GlassTheme.typography.bodySmall)
        SiteNodes.nodes.forEach { node ->
            OutlinedButton(enabled = !vm.nodesBusy && !vm.loading && !vm.commentsLoading && node.origin != SiteNodes.origin,
                onClick = { vm.selectNode(node.origin) }, modifier = Modifier.fillMaxWidth()) {
                Column { Text(node.name + if (node.origin == SiteNodes.origin) " · 当前" else ""); Text(node.origin, style = GlassTheme.typography.bodySmall) }
            }
        }
        if (vm.nodesBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.nodesError.isNotBlank()) Text(vm.nodesError, color = GlassTheme.colorScheme.error)
        TextButton(enabled = !vm.nodesBusy, onClick = vm::refreshNodes) { Text("从主站刷新节点列表") }
          }
        }
        GlassCard(Modifier.fillMaxWidth()) {
          Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("下载偏好", style = GlassTheme.typography.titleLarge)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("多线程下载", Modifier.weight(1f))
            GlassToggle(checked = settings.multi, onCheckedChange = { save(settings.copy(multi = it)) })
        }
        SettingNumber("下载线程数量", settings.threads, 1..8) { save(settings.copy(threads = it)) }
        SettingNumber("同时下载文件数", settings.concurrent, 1..5) { save(settings.copy(concurrent = it)) }
        SettingNumber("失败重试次数", settings.retries, 0..10) { save(settings.copy(retries = it)) }
        Text("下载目录：" + if (settings.tree.isEmpty()) "Downloads/Mcdl" else Uri.parse(settings.tree).lastPathSegment.orEmpty())
        TextButton(onClick = { folder.launch(settings.tree.takeIf { it.isNotEmpty() }?.let(Uri::parse)) }) { Text("选择下载文件夹") }
        TextButton(onClick = { save(settings.copy(tree = "")) }) { Text("恢复默认 Downloads/Mcdl") }
          }
        }
        if (error.isNotEmpty()) Text(error, color = GlassTheme.colorScheme.error)
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("应用更新", style = GlassTheme.typography.titleLarge)
                AppUpdateControl()
            }
        }
    }
}

@Composable
private fun MonetPalettePicker(selected: MonetPalette, onSelect: (MonetPalette) -> Unit) {
    val dark = GlassTheme.colorScheme.isDark
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("颜色组合", style = GlassTheme.typography.titleMedium)
    Column(Modifier.selectableGroup()) {
        MonetPalette.entries.forEach { option ->
            val colors = wallpaperColors(dark, option)
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(GlassPillShape)
                .selectable(selected = selected == option, role = androidx.compose.ui.semantics.Role.RadioButton,
                    onClick = { onSelect(option) }).padding(horizontal = 8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(option.label, Modifier.weight(1f))
                listOf(colors.primary, colors.secondary, colors.tertiary).forEach { color ->
                    Box(Modifier.size(19.dp).background(color, GlassPillShape))
                }
                Text(if (selected == option) "已选" else "", Modifier.width(32.dp),
                    color = GlassTheme.colorScheme.primary, style = GlassTheme.typography.labelSmall)
            }
        }
    }
    }
}

@Composable
private fun SettingNumber(title: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        ui.feice.mochi.basic.MochiStepper(value = value, onValueChange = change, range = range,
            modifier = Modifier.semantics { contentDescription = title })
    }
}

internal data class AppRelease(val version: String, val code: Long, val url: String?, val log: String, val previous: List<Pair<String, String>>, val origin: String) {
    companion object {
        fun parse(root: JSONObject, origin: String): AppRelease {
            val r = root.optJSONObject("release") ?: root.optJSONObject("data") ?: root
            val version = r.optString("version").takeUnless { it.isBlank() || it == "null" } ?: throw ApiFailure("更新数据尚未发布")
            val raw = r.optString("downloadUrl")
            val url = runCatching { origin.toHttpUrl().resolve(raw) }.getOrNull()?.takeIf {
                raw.isNotBlank() && it.scheme == "https" && it.username.isEmpty() && it.password.isEmpty() &&
                    it.encodedPath != "/api/dl-gate" && it.encodedPath != "/"
            }?.toString()
            val array = r.optJSONArray("previousVersions")
            val history = if (array == null) emptyList() else (0 until minOf(array.length(), 100)).mapNotNull { i ->
                array.optJSONObject(i)?.let { it.optString("version") to it.optString("changelog") }
            }
            return AppRelease(version, r.optLong("versionCode", -1), url, r.optString("changelog"), history, origin)
        }
    }
}

internal fun shouldPromptAppUpdate(installed: Long, available: Long, ignored: Long?, downloadable: Boolean): Boolean =
    downloadable && available > installed && available != ignored

internal suspend fun fetchAppRelease(): AppRelease {
    for (path in listOf("api/app-download", "api/app-release")) {
        try {
            val release = AppRelease.parse(Api.json(path, origin = MAIN_ORIGIN), MAIN_ORIGIN)
            if (release.code > 0) return release
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
    }
    throw ApiFailure("更新信息暂不可用或尚未发布，请稍后重试。")
}

@Composable
internal fun AutomaticAppUpdatePrompt(canShow: Boolean, onDownload: () -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("app_updates", android.content.Context.MODE_PRIVATE) }
    var checked by remember { mutableStateOf(false) }
    var dismissedCode by androidx.compose.runtime.saveable.rememberSaveable { mutableLongStateOf(-1L) }
    var release by remember { mutableStateOf<AppRelease?>(null) }
    var failure by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var awaitingPermission by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val showDownloads by rememberUpdatedState(onDownload)
    fun startDownload(update: AppRelease) {
        val url = update.url ?: return
        if (downloading) return
        downloading = true
        failure = ""
        scope.launch {
            try {
                DownloadStore.enqueue(context, url, DownloadMeta("app", "stable", update.version, "android", "McdlAndroid-${update.version}.apk"), update.origin)
                dismissedCode = update.code
                release = null
                showDownloads()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failure = "无法启动更新下载，请检查下载目录和权限后重试。" }
            finally { downloading = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        awaitingPermission = false
        if (granted) release?.let(::startDownload) else failure = "未授予存储权限，未开始下载。"
    }
    LaunchedEffect(Unit) {
        if (checked) return@LaunchedEffect
        try {
            val update = fetchAppRelease()
            val ignored = preferences.getLong("ignored_release", -1L)
            if (update.code != dismissedCode && shouldPromptAppUpdate(BuildConfig.VERSION_CODE.toLong(), update.code, ignored, update.url != null)) release = update
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* Automatic checks must not interrupt offline startup. */ }
        checked = true
    }
    RetainedDialog(release.takeIf { canShow }) { update, visible ->
    fun dismissUpdate() { dismissedCode = update.code; release = null }
    AlertDialog(visible = visible, onDismissRequest = { if (!downloading && !awaitingPermission) dismissUpdate() },
        title = { Text("发现新版本 ${update.version}") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("当前版本 ${BuildConfig.VERSION_NAME}")
                Markdown(update.log.ifBlank { "暂无更新说明" }.take(12000))
                Text("下载完成后，可从下载中心打开安装包。", style = GlassTheme.typography.bodySmall)
                if (failure.isNotEmpty()) Text(failure, color = GlassTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !downloading && !awaitingPermission, onClick = {
                if (android.os.Build.VERSION.SDK_INT <= 28 && DownloadSettings.load(context).tree.isEmpty() &&
                    androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    awaitingPermission = true
                    permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else startDownload(update)
            }) { Text(if (downloading) "正在启动…" else "更新") }
        }, dismissButton = {
            TextButton(enabled = !downloading && !awaitingPermission, onClick = ::dismissUpdate) { Text("取消") }
            TextButton(enabled = !downloading && !awaitingPermission, onClick = {
                preferences.edit().putLong("ignored_release", update.code).apply()
                release = null
            }) { Text("忽略该版本") }
        })
    }
}

@Composable
internal fun AppUpdateControl() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AppRelease?>(null) }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    TextButton(enabled = !busy, onClick = {
        busy = true; error = ""
        scope.launch {
            try {
                result = fetchAppRelease()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "检查更新失败" }
            finally { busy = false }
        }
    }) { Text(if (busy) "正在检查…" else "检查App更新") }
    if (error.isNotEmpty()) Text(error, color = GlassTheme.colorScheme.error)
    RetainedDialog(result) { release, visible ->
        AlertDialog(visible = visible, onDismissRequest = { result = null }, title = { Text("App ${release.version}") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (release.code > BuildConfig.VERSION_CODE) "发现新版本" else if (release.code >= 0) "当前已是最新版本" else "当前版本 ${BuildConfig.VERSION_NAME}；服务端尚未提供版本编号")
                Markdown(release.log.ifBlank { "暂无更新日志" })
                release.previous.forEach { (version, log) -> Text("历史版本 $version"); Markdown(log) }
            }
        }, confirmButton = {
            if (release.url != null && release.code > BuildConfig.VERSION_CODE) TextButton(onClick = { confirm = true }) { Text("下载更新") }
        }, dismissButton = { TextButton(onClick = { result = null }) { Text("关闭") } })
        AlertDialog(visible = visible && confirm, onDismissRequest = { confirm = false }, title = { Text("确认下载更新？") }, text = { Text("下载 App ${release.version} 到已设置的目录，不会自动安装。") },
            confirmButton = { TextButton(onClick = {
                val needed = buildList {
                    if (android.os.Build.VERSION.SDK_INT <= 28 && DownloadSettings.load(c).tree.isEmpty() &&
                        androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                        add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
                if (needed.isNotEmpty()) { permission.launch(needed.toTypedArray()); return@TextButton }
                confirm = false
                try {
                    DownloadStore.enqueue(c, release.url!!, DownloadMeta("app", "stable", release.version, "android", "McdlAndroid-${release.version}.apk"), release.origin)
                    result = null
                } catch (_: Exception) { error = "无法启动更新下载，请检查下载权限与前台服务。" }
            }) { Text("开始下载") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
    }
}
