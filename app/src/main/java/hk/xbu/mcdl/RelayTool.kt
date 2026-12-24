package hk.xbu.mcdl

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiSegmentedControl

@Composable
internal fun RelayTool() {
    val context = LocalContext.current
    val state by PortRelayService.state.collectAsState()
    var protocolIndex by rememberSaveable { mutableIntStateOf(RelayProtocol.BOTH.ordinal) }
    var port by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("127.0.0.1") }
    var destinationPort by rememberSaveable { mutableStateOf("") }
    var lan by rememberSaveable { mutableStateOf(false) }
    var confirmLan by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val service = Intent(context, PortRelayService::class.java)
    val busy = state.running || state.starting
    fun start() {
        val p = port.toIntOrNull()
        val q = destinationPort.toIntOrNull()
        val host = destination.trim().replace('。', '.').replace('．', '.')
        if (p == null || p !in 1024..65535 || q == null || q !in 1..65535 || host.isEmpty()) {
            error = "请输入目标主机与有效端口（监听端口 1024–65535，目标端口 1–65535）。"; return
        }
        error = ""
        try {
            ContextCompat.startForegroundService(context, service.setAction("start").putExtra("port", p)
                .putExtra("remotePort", q).putExtra("host", host).putExtra("lan", lan)
                .putExtra("protocol", RelayProtocol.entries[protocolIndex].name))
        } catch (_: Exception) { error = "系统拒绝启动前台转发，请在应用可见时重试。" }
    }
    GlassDialog(visible = confirmLan, onDismissRequest = { confirmLan = false },
        title = { Text("允许其他设备连接？") },
        text = { Text("开启后，能访问此设备的局域网设备可通过该端口连接目标。仅在可信网络和明确授权的目标上使用。") },
        confirmButton = { GlassButton(onClick = { confirmLan = false; start() }) { Text("启动转发") } },
        dismissButton = { GlassTextButton(onClick = { confirmLan = false }) { Text("取消") } })
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("端口转发", style = GlassTheme.typography.titleLarge)
            Text("支持单协议或同端口双协议。")
            MochiSegmentedControl(selectedIndex = protocolIndex, onSelect = { if (!busy) protocolIndex = it },
                items = persistentListOf("TCP", "UDP", "TCP + UDP"), modifier = Modifier.fillMaxWidth())
            GlassField(port, { if (!busy) port = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
                label = { Text("监听端口") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            GlassField(destination, { if (!busy) destination = it.take(253) }, Modifier.fillMaxWidth(),
                label = { Text("目标主机") }, singleLine = true)
            GlassField(destinationPort, { if (!busy) destinationPort = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(),
                label = { Text("目标端口") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row {
                Text("允许局域网访问", Modifier.weight(1f))
                ui.feice.mochi.basic.MochiSwitch(checked = lan, enabled = !busy, onCheckedChange = { lan = it })
            }
            Text(if (lan) "允许局域网设备连接。" else "仅本机可访问（127.0.0.1）。")
            Text(state.message)
            if (error.isNotBlank()) Text(error, color = GlassTheme.colorScheme.error)
            if (busy) GlassButton(onClick = { context.stopService(service) }) { Text("停止转发") }
            else GlassButton(onClick = { if (lan) confirmLan = true else start() }) { Text("启动转发") }
        }
    }
    RelayKeepAliveGuide()
}

@Composable
internal fun RelayKeepAliveGuide(externalClient: Boolean = false) {
    val context = LocalContext.current
    val brand = Build.BRAND.orEmpty()
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("后台运行引导", style = GlassTheme.typography.titleMedium)
            Text(if (externalClient) keepAliveGuide(brand).replace("本应用", "运行 frpc 的应用") else keepAliveGuide(brand))
            GlassTextButton(onClick = {
                val settings = if (externalClient) Intent(Settings.ACTION_SETTINGS) else Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                runCatching { context.startActivity(settings) }
            }) { Text(if (externalClient) "打开系统设置" else "打开本应用的系统设置") }
        }
    }
}
