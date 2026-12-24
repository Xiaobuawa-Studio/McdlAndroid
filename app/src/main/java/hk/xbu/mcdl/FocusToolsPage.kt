package hk.xbu.mcdl

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

internal fun averageReaction(times: List<Long>): Long? = times.takeIf { it.isNotEmpty() }?.average()?.toLong()

internal fun numberStormNext(expected: Int, tapped: Int): Int =
    if (expected in 1..25 && tapped == expected) expected + 1 else expected

@Composable
private fun NumberStormTool() {
    var grid by remember { mutableStateOf(emptyList<Int>()) }
    var expected by remember { mutableIntStateOf(1) }
    var wrong by remember { mutableIntStateOf(0) }
    var mistakes by remember { mutableIntStateOf(0) }
    var start by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var countdown by remember { mutableIntStateOf(0) }
    var round by remember { mutableIntStateOf(0) }
    val running = start != 0L && expected <= 25
    val shape = RoundedCornerShape(10.dp)
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        for (n in 3 downTo 1) { countdown = n; delay(1000) }
        grid = (1..25).shuffled()
        start = SystemClock.elapsedRealtime()
        countdown = 0
        while (expected <= 25) {
            elapsed = SystemClock.elapsedRealtime() - start
            delay(100)
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val colors = GlassTheme.colorScheme
            Text("数字风暴", style = GlassTheme.typography.titleLarge)
            Text("在 5×5 方格里按 1–25 顺序点击。点错仅提示，不额外罚时。")
            if (countdown > 0) Text("$countdown 秒后开始", style = GlassTheme.typography.titleMedium)
            if (grid.isNotEmpty()) {
                Text(if (running) "下一个：$expected" else "完成 · ${elapsed / 1000}.${(elapsed % 1000) / 100} 秒 · 点错 $mistakes 次")
                repeat(5) { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(5) { col ->
                            val n = grid[row * 5 + col]
                            val enabled = running && n >= expected
                            Box(Modifier.weight(1f).aspectRatio(1f).clip(shape)
                                .background(if (enabled) colors.surfaceContainerHigh else colors.surfaceContainer)
                                .then(if (wrong == n) Modifier.border(2.dp, colors.error, shape) else Modifier)
                                .clickable(enabled = enabled, role = Role.Button) {
                                    val next = numberStormNext(expected, n)
                                    if (next == expected) { wrong = n; mistakes++ }
                                    else {
                                        wrong = 0
                                        if (next == 26) elapsed = SystemClock.elapsedRealtime() - start
                                        expected = next
                                    }
                                }, contentAlignment = Alignment.Center) {
                                Text(n.toString(), color = if (wrong == n) colors.error else if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = .45f))
                            }
                        }
                    }
                }
            }
            GlassButton(enabled = countdown == 0, onClick = {
                grid = emptyList(); start = 0L; expected = 1; wrong = 0; mistakes = 0; elapsed = 0L
                countdown = 3; round++
            }) { Text(if (round == 0) "开始测试" else "重新测试") }
        }
    }
}

private enum class FocusTool(val title: String, val summary: String, val webUrl: String? = null) {
    ClientTools("客户端实用工具", "打开 Minecraft 客户端工具", toolPageUrl(false)),
    ServerTools("服务端实用工具", "打开 BDS 服务端工具", toolPageUrl(true)),
    McNav("MCNav · Minecraft 网址导航", "查找《我的世界》的资源、工具、文档和社区网站", "https://www.mcnav.net/"),
    PortRelay("端口转发", "同机或局域网 TCP + UDP 转发"),
    Frp("FRP 客户端", "按需下载运行库，在应用内配置与启停"),
    OneSecond("一秒心算", "凭感觉估计一秒，共 3 轮"),
    Reaction("闪灯反应", "尽快点中亮起的方格，共 15 次"),
    NumberStorm("数字风暴", "在 5×5 方格里按顺序点完 1–25");

    @Composable fun Play() = when (this) {
        ClientTools, ServerTools, McNav -> Unit
        PortRelay -> RelayTool()
        Frp -> FrpTool()
        OneSecond -> OneSecondTool()
        Reaction -> ReactionTool()
        NumberStorm -> NumberStormTool()
    }
}

@Composable
internal fun FocusToolsPage(active: Boolean = true) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val opened = FocusTool.entries.firstOrNull { it.name == selected }
    val webTool = opened?.takeIf { it.webUrl != null }
    BackHandler(enabled = active && opened != null && webTool == null) { selected = null }
    Box(Modifier.fillMaxSize()) {
    AppPageMotion(opened, Modifier.fillMaxSize()) { toolPage ->
        if (toolPage?.webUrl == null) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(
            start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalDockSpace.current),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (toolPage != null) {
                GlassTextButton(onClick = { selected = null }) { Text("返回工具列表") }
                toolPage.Play()
            } else {
                Text("工具", style = GlassTheme.typography.headlineSmall)
                FocusTool.entries.forEach { tool ->
                    GlassCard(onClick = { selected = tool.name }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(tool.title, style = GlassTheme.typography.titleMedium)
                                Text(tool.summary, color = GlassTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("›", color = GlassTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    // Keep AndroidView outside Mochi's animated/captured content layer.
    if (active && webTool != null) key(webTool) {
        ToolBrowser(checkNotNull(webTool.webUrl), webTool.title, active = true, onClose = { selected = null })
    }
    }
}

@Composable
private fun OneSecondTool() {
    var begin by remember { mutableLongStateOf(-1L) }
    var results by remember { mutableStateOf(emptyList<Long>()) }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("一秒心算", style = GlassTheme.typography.titleLarge)
            Text("不看计时，凭感觉在一整秒后再按一次。共 3 轮。")
            Text(if (results.size < 3) "第 ${results.size + 1}/3 轮" else "平均误差 ${results.map { abs(it - 1000) }.average().toLong()} 毫秒")
            if (results.isNotEmpty()) Text("上轮 ${results.last()} 毫秒", color = GlassTheme.colorScheme.onSurfaceVariant)
            GlassButton(onClick = {
                val now = SystemClock.elapsedRealtime()
                if (begin >= 0) { results = results + (now - begin); begin = -1 }
                else { if (results.size == 3) results = emptyList(); begin = now }
            }) { Text(if (begin >= 0) "现在停止" else if (results.size == 3) "重新测试" else "开始本轮") }
        }
    }
}

@Composable
private fun ReactionTool() {
    var running by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    var target by remember { mutableIntStateOf(-1) }
    var shownAt by remember { mutableLongStateOf(0L) }
    var times by remember { mutableStateOf(emptyList<Long>()) }
    var missed by remember { mutableIntStateOf(0) }
    fun next(result: Long?) {
        if (target < 0) return
        target = -1
        if (result == null || result >= 1800) missed++ else times = times + result
        round++
        if (round == 15) running = false
    }
    LaunchedEffect(running, round) {
        if (!running) return@LaunchedEffect
        delay(Random.nextLong(550, 1450))
        shownAt = SystemClock.elapsedRealtime()
        target = Random.nextInt(9)
        delay(1800)
        next(null)
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("闪灯反应", style = GlassTheme.typography.titleLarge)
            Text("尽快点中亮起的方格，1.8 秒未点中计一次漏点。共 15 次。")
            Text("$round/15 次 · 平均 ${averageReaction(times)?.let { "$it 毫秒" } ?: "—"} · 漏点 $missed 次")
            repeat(3) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { col ->
                        val index = row * 3 + col
                        val lit = index == target
                        if (lit) GlassButton(onClick = { next(SystemClock.elapsedRealtime() - shownAt) }, modifier = Modifier.weight(1f)) { Text("亮") }
                        else GlassSecondaryButton(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text("·") }
                    }
                }
            }
            GlassButton(onClick = {
                if (running) { running = false; target = -1 }
                else { round = 0; times = emptyList(); missed = 0; running = true }
            }) { Text(if (running) "停止测试" else if (round == 0) "开始测试" else "重新测试") }
        }
    }
}
