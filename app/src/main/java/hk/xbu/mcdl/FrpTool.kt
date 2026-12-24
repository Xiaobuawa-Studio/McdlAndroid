package hk.xbu.mcdl

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.TimeUnit

private val downloadHttp = OkHttpClient.Builder().callTimeout(20, TimeUnit.MINUTES)
    .readTimeout(45, TimeUnit.SECONDS).followSslRedirects(false).build()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FrpTool() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var transfer by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("frp_tool", android.content.Context.MODE_PRIVATE) }
    var mirror by remember { mutableStateOf(prefs.getString("mirror", "https://ghproxy.net/").orEmpty()) }
    var showMirror by remember { mutableStateOf(false) }
    var received by remember { mutableLongStateOf(0L) }
    var bytesPerSecond by remember { mutableLongStateOf(0L) }
    var verifying by remember { mutableStateOf(false) }
    var runtimeReady by remember { mutableStateOf(FrpRuntime.present(context)) }
    val runtime by FrpRuntimeService.state.collectAsState()
    var confirmRemove by remember { mutableStateOf(false) }
    fun downloadRuntime(url: String) {
        if (downloading) return
        downloading = true
        received = 0L
        bytesPerSecond = 0L
        verifying = false
        transfer = "正在连接…"
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val temp = File.createTempFile("frp-runtime-", ".aar", context.cacheDir)
                    try {
                        downloadHttp.newCall(Request.Builder().url(url).build()).execute().use { response ->
                            check(response.isSuccessful)
                            val body = checkNotNull(response.body)
                            var bytes = 0L
                            var last = android.os.SystemClock.elapsedRealtime()
                            var lastBytes = 0L
                            temp.outputStream().buffered().use { out ->
                                body.byteStream().use { input ->
                                    val buffer = ByteArray(32768)
                                    while (true) {
                                        kotlin.coroutines.coroutineContext.ensureActive()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        bytes += read
                                        check(bytes <= FrpRuntime.size)
                                        out.write(buffer, 0, read)
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (now - last >= 200) {
                                            val speed = (bytes - lastBytes) * 1000 / (now - last)
                                            withContext(Dispatchers.Main) {
                                                received = bytes
                                                bytesPerSecond = speed
                                                transfer = "正在下载…"
                                            }
                                            last = now
                                            lastBytes = bytes
                                        }
                                    }
                                }
                            }
                        }
                        withContext(Dispatchers.Main) {
                            received = temp.length()
                            bytesPerSecond = 0L
                            verifying = true
                            transfer = "正在校验并解压…"
                        }
                        FrpRuntime.install(context, temp)
                    } finally { temp.delete() }
                }
                runtimeReady = true
                transfer = "运行库已准备好。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { transfer = "运行库下载或校验失败，请重试或切换镜像。" }
            finally { downloading = false }
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FRP 客户端", style = GlassTheme.typography.titleLarge)
            Text("需搭配 FRP 服务端（frps）。")
            if (FrpRuntime.abi != null) {
                if (runtimeReady) {
                    Text("应用内运行库已就绪")
                    GlassTextButton(enabled = !runtime.active && !downloading, onClick = { confirmRemove = true }) { Text("删除运行库") }
                }
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton(enabled = !downloading, onClick = { downloadRuntime(FrpRuntime.source) }) { Text("下载运行库") }
                    GlassTextButton(enabled = !downloading, onClick = { showMirror = true }) { Text("镜像下载运行库") }
                }
            } else Text("当前设备无兼容运行库。")
            if (downloading) DownloadTransferCard(
                title = "FRP 运行库", status = transfer,
                rate = "${frpSize(received)} / ${frpSize(FrpRuntime.size)}" +
                    if (bytesPerSecond > 0) " · ${frpSize(bytesPerSecond)}/s" else "",
                progress = (received.toFloat() / FrpRuntime.size).coerceIn(0f, 1f).takeUnless { verifying },
                active = true,
            ) else if (transfer.isNotEmpty()) Text(transfer)
            GlassTextButton(onClick = { openPublicLink(context, "https://gofrp.org/zh-cn/docs/") }) { Text("使用文档") }
        }
    }
    var mirrorError by remember { mutableStateOf("") }
    GlassDialog(visible = showMirror, onDismissRequest = { showMirror = false }, title = { Text("加速镜像") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassField(mirror, { mirror = it.take(400); mirrorError = "" }, Modifier.fillMaxWidth(), label = { Text("镜像前缀") }, singleLine = true)
            if (mirrorError.isNotEmpty()) Text(mirrorError, color = GlassTheme.colorScheme.error)
        }
    }, confirmButton = {
        GlassTextButton(onClick = {
            val prefix = mirror.trim().toHttpUrlOrNull()
            if (prefix == null || prefix.encodedQuery != null || prefix.fragment != null || prefix.username.isNotEmpty() || prefix.password.isNotEmpty()) {
                mirrorError = "请输入有效的 HTTP 或 HTTPS 镜像前缀。"
                return@GlassTextButton
            }
            val saved = prefix.toString().trimEnd('/') + "/"
            mirror = saved
            prefs.edit().putString("mirror", saved).apply()
            showMirror = false
            downloadRuntime(saved + FrpRuntime.source)
        }) { Text("下载") }
    }, dismissButton = { GlassTextButton(onClick = { showMirror = false }) { Text("取消") } })
    GlassDialog(visible = confirmRemove, onDismissRequest = { confirmRemove = false },
        title = { Text("删除 FRP 运行库？") },
        text = { Text("仅删除已下载的运行库，不删除应用已保存的隧道配置。下次使用需重新下载。") },
        confirmButton = {
            GlassTextButton(enabled = !runtime.active && !downloading, onClick = {
                confirmRemove = false
                val removed = runCatching { FrpRuntime.removeDownloadedLibrary(context) }.getOrDefault(false)
                runtimeReady = FrpRuntime.present(context)
                transfer = if (removed) "运行库已删除。" else "无法删除运行库，请先停止 FRP 后重试。"
            }) { Text("删除") }
        }, dismissButton = { GlassTextButton(onClick = { confirmRemove = false }) { Text("取消") } })
    if (runtimeReady) FrpConfiguration()
    RelayKeepAliveGuide()
}

private data class FrpDraft(
    val name: String = "",
    val local: String = "",
    val remote: String = "",
    val udp: Boolean = false,
    val id: String = java.util.UUID.randomUUID().toString(),
)

@Composable
private fun FrpConfiguration() {
    val context = LocalContext.current
    val runtime by FrpRuntimeService.state.collectAsState()
    val service = android.content.Intent(context, FrpRuntimeService::class.java)
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("frp_tool", android.content.Context.MODE_PRIVATE) }
    var host by remember { mutableStateOf(prefs.getString("host", "").orEmpty()) }
    var server by remember { mutableStateOf(prefs.getString("server", "7000").orEmpty()) }
    fun loadTunnels(): List<FrpDraft> = runCatching {
        val array = org.json.JSONArray(prefs.getString("tunnels", "[]"))
        (0 until minOf(array.length(), 16)).map { i ->
            val row = array.getJSONObject(i)
            FrpDraft(row.getString("name"), row.getString("local"), row.getString("remote"), row.getBoolean("udp"))
        }
    }.getOrDefault(emptyList())
    var tunnels by remember { mutableStateOf(loadTunnels().ifEmpty {
        listOf(FrpDraft(prefs.getString("tunnel_name", "").orEmpty(), prefs.getString("local", "").orEmpty(),
            prefs.getString("remote", "").orEmpty(), prefs.getBoolean("udp", false)))
    }) }
    val secrets = remember { FrpSecrets(context) }
    var token by remember { mutableStateOf(runCatching { secrets.read("token") }.getOrNull().orEmpty()) }
    var rememberToken by remember { mutableStateOf(secrets.remembersToken()) }
    val saveError by FrpSecrets.saveError.collectAsState()
    var advanced by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    val initial = remember {
        val saved = runCatching { secrets.read("raw_toml") }.getOrNull()
        if (saved != null) runCatching { FrpToml.restoreToken(saved, token) }.getOrDefault(saved) else buildString {
            appendLine("serverAddr = ${FrpToml.literal(host)}")
            appendLine("serverPort = ${server.toIntOrNull() ?: 7000}")
            if (token.isNotEmpty()) appendLine("auth.token = ${FrpToml.literal(token)}")
            tunnels.forEach { row ->
                appendLine("\n[[proxies]]")
                appendLine("name = ${FrpToml.literal(row.name)}")
                appendLine("type = \"${if (row.udp) "udp" else "tcp"}\"")
                appendLine("localIP = \"127.0.0.1\"")
                row.local.toIntOrNull()?.let { appendLine("localPort = $it") }
                row.remote.toIntOrNull()?.let { appendLine("remotePort = $it") }
            }
        }
    }
    var rawConfig by remember { mutableStateOf(initial) }
    fun updateConfig(text: String) {
        rawConfig = text
        secrets.queueConfig(text, rememberToken)
    }
    val fields = remember(rawConfig, custom) { if (custom) null else runCatching { FrpToml.parse(rawConfig) } }
    fun config(): String = rawConfig.also {
        require(it.isNotBlank()) { "请输入 TOML 配置。" }
        FrpToml.requireNamedProxies(FrpToml.parse(it))
    }
    fun activeToken(): String = runCatching {
        ((FrpToml.parse(rawConfig)["auth"] as? Map<*, *>)?.get("token") as? String).orEmpty()
    }.getOrDefault("")
    val tokenOption: @Composable () -> Unit = {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ui.feice.mochi.basic.MochiCheckbox(checked = rememberToken, enabled = !runtime.active, onCheckedChange = { checked ->
                rememberToken = checked
                secrets.queueConfig(rawConfig, checked, forgetNow = !checked)
            })
            Text("记住令牌")
        }
    }
    var pending by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<String?>(null) }
    RetainedDialog(confirm) { config, visible ->
        GlassDialog(visible = visible, onDismissRequest = { confirm = null }, title = { Text("启动 FRP？") },
            text = { Text("仅将你有权共享的服务转发到可信的 frps。") },
            confirmButton = { GlassButton(onClick = {
                confirm = null
                try { androidx.core.content.ContextCompat.startForegroundService(context, service.setAction("start").putExtra("config", config).putExtra("redact", activeToken()).putExtra("custom", true)) }
                catch (_: RuntimeException) { status = "无法启动 FRP 前台服务。" }
            }) { Text("启动") } },
            dismissButton = { GlassTextButton(onClick = { confirm = null }) { Text("取消") } })
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !runtime.active) scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val buffer = ByteArray(128 * 1024 + 1)
                        var length = 0
                        while (length < buffer.size) {
                            val n = input.read(buffer, length, buffer.size - length)
                            if (n < 0) break
                            length += n
                        }
                        require(length < buffer.size) { "配置文件超过 128 KiB。" }
                        buffer.decodeToString(endIndex = length, throwOnInvalidSequence = true).removePrefix("\uFEFF")
                            .also { require(it.isNotBlank() && '\u0000' !in it) { "配置文件为空或不是文本。" } }
                    }
                }
                FrpToml.parse(text)
                updateConfig(text)
                custom = true
                status = "已导入配置，检查后可启动。"
            } catch (e: CancellationException) { throw e }
            catch (e: IllegalArgumentException) { status = e.message ?: "无法导入配置。" }
            catch (_: Exception) { status = "无法导入配置，请选择 UTF-8 文本文件。" }
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/toml")) { uri ->
        val text = pending
        pending = null
        if (uri != null && text != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
                }
                status = "配置已导出。"
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "无法导出配置。" }
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("frpc 配置", style = GlassTheme.typography.titleMedium)
            ui.feice.mochi.basic.MochiSegmentedControl(selectedIndex = if (custom) 1 else 0,
                onSelect = { if (!runtime.active) custom = it == 1 },
                items = kotlinx.collections.immutable.persistentListOf("表单", "原始 TOML"), modifier = Modifier.fillMaxWidth())
            GlassTextButton(enabled = !runtime.active, onClick = {
                runCatching { importer.launch(arrayOf("*/*")) }.onFailure { status = "无法打开文件选择器。" }
            }) { Text("导入配置文件") }
            if (custom) {
                GlassField(rawConfig, { if (!runtime.active) updateConfig(it.take(FrpToml.LIMIT)) },
                    Modifier.fillMaxWidth().heightIn(max = 360.dp), label = { Text("frpc.toml") }, minLines = 8)
            } else {
                fields?.fold(onSuccess = { parsed ->
                    val editable = !runtime.active
                    fun applyFields(updated: Map<String, Any>) {
                        val serialized = FrpToml.serialize(updated)
                        FrpToml.parse(serialized)
                        updateConfig(serialized)
                        status = ""
                    }
                    FrpBasicFields(parsed, editable, tokenOption) { updated ->
                        runCatching { applyFields(updated) }.onFailure { status = "无法更新该字段，请检查配置。" }
                    }
                }, onFailure = { Text(it.message ?: "请先修正 TOML。", color = GlassTheme.colorScheme.error) })
            }
            saveError?.let { Text(it, color = GlassTheme.colorScheme.error) }
            GlassButton(onClick = {
                val config = runCatching { config() }.getOrElse { status = if (it is NumberFormatException) "请填写有效端口。" else it.message?.takeUnless { m -> m == "Failed requirement." } ?: "请检查主机、端口、隧道名和令牌。"; null }
                if (config != null) {
                    status = ""
                    pending = config
                    try { exporter.launch("frpc.toml") }
                    catch (_: RuntimeException) { pending = null; status = "无法打开保存位置选择器。" }
                }
            }, enabled = pending == null) { Text("导出 frpc.toml") }
            run {
                Text(runtime.message)
                runtime.error?.let { Text(it, color = GlassTheme.colorScheme.error) }
                if (runtime.active) GlassButton(onClick = { context.stopService(service) }) { Text("停止 FRP") }
                else GlassButton(onClick = {
                    val config = runCatching { config() }.getOrElse { status = if (it is NumberFormatException) "请填写有效端口。" else it.message?.takeUnless { m -> m == "Failed requirement." } ?: "请检查主机、端口、隧道名和令牌。"; null }
                    if (config != null) {
                        status = ""
                        confirm = config
                    }
                }) { Text("启动 FRP") }
            }
            if (status.isNotEmpty()) Text(status)
        }
    }
    if (!custom) fields?.getOrNull()?.let { parsed ->
        Spacer(Modifier.height(8.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("高级字段", Modifier.weight(1f), style = GlassTheme.typography.titleMedium)
                    GlassTextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "收起" else "展开") }
                }
                AppContentVisibility(advanced) {
                    FrpStructuredFields(parsed, enabled = !runtime.active && advanced) { path, value ->
                        @Suppress("UNCHECKED_CAST")
                        val updated = FrpToml.update(parsed, path, value) as Map<String, Any>
                        val text = FrpToml.serialize(updated)
                        FrpToml.parse(text)
                        updateConfig(text)
                    }
                }
            }
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("FRP 日志", Modifier.weight(1f), style = GlassTheme.typography.titleMedium)
                GlassTextButton(enabled = runtime.logs.isNotEmpty(), onClick = {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    val clip = android.content.ClipData.newPlainText("FRP 日志", runtime.logs.joinToString("\n"))
                    clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                    clipboard.setPrimaryClip(clip)
                    if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "日志已复制", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("复制日志") }
            }
            val logScroll = androidx.compose.foundation.rememberScrollState()
            LaunchedEffect(runtime.logs) { logScroll.scrollTo(logScroll.maxValue) }
            Text(runtime.logs.joinToString("\n").ifBlank { "暂无日志" },
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(logScroll),
                style = GlassTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
        }
    }
}

@Composable
private fun FrpBasicFields(fields: Map<String, Any>, enabled: Boolean, tokenOption: @Composable () -> Unit, change: (Map<String, Any>) -> Unit) {
    fun common(key: String, value: Any?) = change(FrpToml.patchField(fields, key, value))
    val authValue = fields["auth"]
    val auth = authValue as? Map<*, *>
    val token = auth?.get("token")
    val rows = fields["proxies"] as? List<*>
    val proxies = rows.orEmpty().ifEmpty { listOf(emptyMap<String, Any>()) }
    var expanded by remember { mutableStateOf(emptySet<Int>()) }
    fun updateRow(index: Int, key: String, value: Any?) {
        if (enabled) change(FrpToml.patchProxy(fields, index, key, value))
    }
    GlassField(fields["serverAddr"] as? String ?: "", { if (enabled) common("serverAddr", it.take(253)) },
        Modifier.fillMaxWidth(), label = { Text("frps 主机") }, singleLine = true)
    FrpPort("frps 端口（默认 7000）", (fields["serverPort"] as? Long)?.toString().orEmpty()) {
        if (enabled) common("serverPort", it.toLongOrNull())
    }
    if ((authValue == null || auth != null) && (token == null || token is String)) {
        Text("令牌（可选）")
        BasicTextField(token as? String ?: "", { value ->
            if (enabled) {
                val updated = auth.orEmpty().entries.associate { it.key.toString() to checkNotNull(it.value) }
                common("auth", FrpToml.patchField(updated, "token", value.take(256).takeIf { it.isNotEmpty() }).takeIf { it.isNotEmpty() })
            }
        }, Modifier.fillMaxWidth().glassPane().padding(12.dp), enabled = enabled, singleLine = true,
            textStyle = GlassTheme.typography.bodySmall.copy(color = GlassTheme.colorScheme.onSurface),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = PasswordVisualTransformation())
        tokenOption()
    }
    Text("隧道（${rows.orEmpty().size}/16）", style = GlassTheme.typography.titleMedium)
    if (fields["proxies"] == null || rows != null) {
        proxies.forEachIndexed { index, entry ->
            val row = entry as? Map<*, *> ?: return@forEachIndexed
            val isOpen = index in expanded
            val name = (row["name"] as? String).orEmpty()
            val type = row["type"] as? String ?: "tcp"
            val local = (row["localPort"] as? Long)?.toString().orEmpty()
            val remote = (row["remotePort"] as? Long)?.toString().orEmpty()
            GlassCard(onClick = { expanded = if (isOpen) expanded - index else expanded + index }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(name.ifBlank { "隧道 ${index + 1}" }, style = GlassTheme.typography.titleMedium)
                        Text("${type.uppercase(java.util.Locale.ROOT)} · ${local.ifBlank { "未填写" }} → ${remote.ifBlank { "未填写" }}",
                            style = GlassTheme.typography.bodySmall, color = GlassTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (isOpen) "收起" else "展开", color = GlassTheme.colorScheme.primary)
                }
            }
            AppContentVisibility(isOpen) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassField(name, { if (isOpen) updateRow(index, "name", it.take(64)) }, Modifier.fillMaxWidth(),
                        label = { Text("隧道名（必填）") }, singleLine = true)
                    FrpPort("本机端口", local) { if (isOpen) updateRow(index, "localPort", it.toLongOrNull()) }
                    FrpPort("远程端口", remote) { if (isOpen) updateRow(index, "remotePort", it.toLongOrNull()) }
                    FrpProxyTypeMenu(type, editable = enabled && isOpen) { updateRow(index, "type", it) }
                    if (rows.orEmpty().isNotEmpty()) GlassTextButton(enabled = enabled && isOpen, onClick = {
                        common("proxies", rows.orEmpty().filterIndexed { i, _ -> i != index })
                        expanded = expanded.filter { it != index }.map { if (it > index) it - 1 else it }.toSet()
                    }) { Text("移除隧道 ${index + 1}") }
                }
            }
        }
        GlassTextButton(enabled = enabled && rows.orEmpty().size < 16, onClick = {
            common("proxies", rows.orEmpty() + mapOf("type" to "tcp", "localIP" to "127.0.0.1"))
        }) { Text("新增隧道") }
    }
}

internal val frpProxyTypes = listOf("tcp", "udp", "http", "https", "tcpmux", "stcp", "sudp", "xtcp")

@Composable
private fun FrpProxyTypeMenu(type: String, editable: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val items = remember {
        kotlinx.collections.immutable.persistentListOf(*frpProxyTypes.map {
            ui.feice.mochi.basic.MochiItem(it.uppercase(java.util.Locale.ROOT))
        }.toTypedArray())
    }
    LaunchedEffect(editable) { if (!editable) expanded = false }
    ui.feice.mochi.basic.MochiDropdown(
        expanded = expanded && editable,
        onExpandedChange = { expanded = editable && it },
        items = items,
        onItemClick = { index ->
            expanded = false
            if (editable) frpProxyTypes.getOrNull(index)?.let(onSelect)
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = editable,
        selectedIndex = frpProxyTypes.indexOf(type),
    ) {
        Text("代理协议：${type.uppercase(java.util.Locale.ROOT)}", Modifier.weight(1f))
        Text(if (expanded && editable) "收起" else "展开")
    }
}

private fun frpSize(bytes: Long): String = when {
    bytes >= 1048576 -> String.format(java.util.Locale.ROOT, "%.2f MiB", bytes / 1048576.0)
    bytes >= 1024 -> "${bytes / 1024} KiB"
    else -> "$bytes B"
}

@Composable
private fun FrpPort(label: String, value: String, onChange: (String) -> Unit) {
    GlassField(value, { onChange(it.filter { c -> c in '0'..'9' }.take(5)) }, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
