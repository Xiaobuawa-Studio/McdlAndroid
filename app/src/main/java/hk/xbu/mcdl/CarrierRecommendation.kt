package hk.xbu.mcdl

import hk.xbu.mcdl.GlassDialog as AlertDialog
import hk.xbu.mcdl.GlassTextButton as TextButton
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object CarrierRecommendation {
    private var checked = false
    private val client = OkHttpClient.Builder().callTimeout(4, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
    @Synchronized private fun claim(): Boolean { if (checked) return false; checked = true; return true }
    suspend fun target(): String? {
        if (!claim()) return null
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url("https://ipwho.is/?fields=success,connection,country_code,security").build()).execute().use { r ->
                    if (!r.isSuccessful) return@withContext null
                    val data = JSONObject(r.body?.string().orEmpty())
                    if (!data.optBoolean("success")) return@withContext null
                    val security = data.optJSONObject("security") ?: return@withContext null
                    if (data.optString("country_code") != "CN" || listOf("hosting", "proxy", "vpn", "tor").any { security.opt(it) != false }) return@withContext null
                    val c = data.optJSONObject("connection") ?: return@withContext null
                    val text = listOf("isp", "org", "domain").joinToString(" ") { c.optString(it) }
                    val telecom = Regex("china\\s*telecom|chinanet|中国电信", RegexOption.IGNORE_CASE).containsMatchIn(text)
                    val mobile = Regex("china\\s*mobile|cmnet|chinamobile|中国移动", RegexOption.IGNORE_CASE).containsMatchIn(text)
                    when { telecom && !mobile -> MAIN_ORIGIN; mobile && !telecom -> "https://mcdl.xbwf.top/"; else -> null }
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
    }
}
@Composable
internal fun CarrierPrompt(active: Boolean, onSwitch: () -> Unit) {
    var target by remember { mutableStateOf<SiteNode?>(null) }
    LaunchedEffect(Unit) {
        val allowed = try { Api.json("api/carrier-config").opt("enabled") == true }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!allowed) return@LaunchedEffect
        val candidate = CarrierRecommendation.target()
        if (candidate != SiteNodes.origin) target = SiteNodes.nodes.find { it.origin == candidate }
    }
    RetainedDialog(target.takeIf { active }) { node, visible ->
        AlertDialog(visible = visible, onDismissRequest = { target = null }, title = { Text("下载节点推荐") },
            text = { Text("根据公网出口运营商，推荐 ${node.name}。识别由 ipwho.is 提供，可能不准确。仅查询运营商，该第三方可见公网IP，不上传下载链接。切换后请重新选择版本。") },
            confirmButton = { TextButton(onClick = { SiteNodes.selectValidated(node.origin); target = null; onSwitch() }) { Text("切换节点") } },
            dismissButton = { TextButton(onClick = { target = null }) { Text("保持当前节点") } })
    }
}
