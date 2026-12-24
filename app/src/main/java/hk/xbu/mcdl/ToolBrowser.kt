package hk.xbu.mcdl

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.*
import android.net.Uri
import android.app.Activity
import android.content.Intent
import java.util.Locale
import android.webkit.URLUtil
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import hk.xbu.mcdl.GlassProgress as LinearProgressIndicator
import hk.xbu.mcdl.GlassTextButton as TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal fun toolPageUrl(server: Boolean) = "https://mctool.xbu.hk/" + if (server) "server" else "client"

internal fun isMcNavHost(host: String?): Boolean {
    val name = host?.trimEnd('.')?.lowercase(Locale.ROOT) ?: return false
    return name == "mcnav.net" || name.endsWith(".mcnav.net")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ToolBrowser(startUrl: String, title: String, active: Boolean, onClose: () -> Unit) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val children = remember { mutableListOf<WebView>() }
    val context = LocalContext.current
    val limitToMcNav = isMcNavHost(Uri.parse(startUrl).host)
    fun interceptNavigation(url: Uri, mainFrame: Boolean): Boolean {
        if (limitToMcNav && mainFrame && !isMcNavHost(url.host) && (url.scheme == "https" || url.scheme == "http")) {
            val verified = safePublicUrl(url.toString()) ?: return true
            try {
                val browserSelector = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verified)).apply { selector = browserSelector })
            } catch (_: RuntimeException) { error = "没有可打开此链接的浏览器。" }
            return true
        }
        if (url.scheme == "https") return false
        if (mainFrame) error = "此链接不支持在应用内打开，已阻止外部应用跳转。"
        return true
    }
    val scope = rememberCoroutineScope()
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = pendingBytes; pendingBytes = null
        if (uri != null && bytes != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("保存失败") }
            } catch (_: Exception) { error = "文件保存失败，请重试。" }
        }
    }
    fun exportData(value: String, filename: String) {
        try {
            if (value.length > 24 * 1024 * 1024 || pendingBytes != null) { error = "文件过大或已有待保存文件。"; return }
            pendingBytes = Base64.decode(value.substringAfter("base64,"), Base64.DEFAULT)
            saver.launch(filename.substringAfterLast('/').substringAfterLast('\\').take(120).ifBlank { "export.bin" })
        } catch (_: Exception) { pendingBytes = null; error = "无法导出此文件。" }
    }
    fun back() { if (browser?.canGoBack() == true) browser?.goBack() else onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false, dismissOnBackPress = false)) {
    BackHandler(enabled = active) { back() }
        GlassBackdrop {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(horizontal = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).glassPane().padding(horizontal = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { back() }) { Text("返回") }
                    Text(title, modifier = Modifier.weight(1f).padding(top = 12.dp))
                    TextButton(onClick = { error = ""; browser?.reload() }) { Text("刷新") }
                    TextButton(onClick = onClose) { Text("关闭") }
                }
                Box(Modifier.fillMaxWidth().height(5.dp)) {
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (error.isNotEmpty()) Text(error, Modifier.padding(12.dp), color = GlassTheme.colorScheme.error)
                AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
                    WebView(context).apply {
                        browser = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.setSupportMultipleWindows(true)
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                return interceptNavigation(request.url, request.isForMainFrame)
                            }
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { loading = true; error = "" }
                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                if (Uri.parse(url.orEmpty()).host == "mctool.xbu.hk") view.evaluateJavascript("""
                                    (function(){if(window.__mcdlExportInstalled)return;window.__mcdlExportInstalled=true;
                                    function save(a){
                                    fetch(a.href).then(function(r){return r.blob()}).then(function(b){
                                    if(b.size>16*1024*1024)throw Error('too large');var reader=new FileReader();
                                    reader.onload=function(){console.log('MCDL_EXPORT:'+JSON.stringify({name:a.download||'export.bin',data:reader.result}))};reader.readAsDataURL(b)
                                    }).catch(function(){console.log('MCDL_EXPORT_ERROR')})}
                                    var click=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){
                                    if(this.href.startsWith('blob:')){save(this);return}return click.apply(this,arguments)};
                                    document.addEventListener('click',function(e){var a=e.target.closest('a[download]');
                                    if(!a||!a.href.startsWith('blob:'))return;e.preventDefault();e.stopImmediatePropagation();save(a)},true)})();
                                    //# sourceURL=https://mctool.xbu.hk/__app_export_bridge.js
                                """.trimIndent(), null)
                            }
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                                if (request.isForMainFrame) { loading = false; error = "网页加载失败，请检查网络后刷新。" }
                            }
                            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, failure: android.net.http.SslError) {
                                handler.cancel()
                                if (failure.url == view.url || failure.url == startUrl) {
                                    loading = false; error = "网页证书异常，已停止加载。"
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                                fileCallback?.onReceiveValue(null); fileCallback = callback
                                return try { picker.launch(params.createIntent()); true } catch (_: Exception) {
                                    fileCallback?.onReceiveValue(null); fileCallback = null; error = "无法打开文件选择器。"; true
                                }
                            }
                            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                                if (Uri.parse(viewUrl()).host != "mctool.xbu.hk" || Uri.parse(message.sourceId()).host != "mctool.xbu.hk") return false
                                val value = message.message()
                                if (value.startsWith("MCDL_EXPORT:")) {
                                    try { val obj = JSONObject(value.removePrefix("MCDL_EXPORT:")); exportData(obj.getString("data"), obj.optString("name", "export.bin")) }
                                    catch (_: Exception) { error = "文件导出失败。" }
                                    return true
                                }
                                if (value == "MCDL_EXPORT_ERROR") { error = "文件导出失败或超过16MB。"; return true }
                                return false
                            }
                            private fun viewUrl() = browser?.url.orEmpty()
                            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                                if (!isUserGesture) return false
                                val child = WebView(context)
                                children.add(child)
                                child.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                                        if (!interceptNavigation(request.url, true)) view.loadUrl(request.url.toString())
                                        children.remove(child); child.destroy()
                                        return true
                                    }
                                }
                                (resultMsg.obj as WebView.WebViewTransport).webView = child
                                resultMsg.sendToTarget()
                                return true
                            }
                        }
                        setDownloadListener { url, _, disposition, mime, _ ->
                            if (Uri.parse(this.url.orEmpty()).host != "mctool.xbu.hk") {
                                error = "此页面的下载暂不支持，请返回工具站导出文件。"
                            } else if (url.startsWith("data:") && url.substringBefore(',').contains(";base64")) {
                                exportData(url, URLUtil.guessFileName(null, disposition, mime))
                            } else if (url.startsWith("https://")) {
                                scope.launch {
                                    try {
                                        val bytes = withContext(Dispatchers.IO) {
                                            val request = okhttp3.Request.Builder().url(url).header("Referer", this@apply.url.orEmpty()).build()
                                            okhttp3.OkHttpClient.Builder().followSslRedirects(false).build().newCall(request).execute().use { response ->
                                                check(response.isSuccessful)
                                                response.body!!.byteStream().use { stream ->
                                                    val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
                                                    while (true) { val count = stream.read(buffer); if (count < 0) break; check(out.size() + count <= 16 * 1024 * 1024); out.write(buffer, 0, count) }
                                                    out.toByteArray()
                                                }
                                            }
                                        }
                                        if (pendingBytes == null) { pendingBytes = bytes; saver.launch(URLUtil.guessFileName(url, disposition, mime)) }
                                    } catch (_: Exception) { error = "文件下载失败或超过16MB，请重试。" }
                                }
                            } else error = "该文件类型暂不支持导出。"
                        }
                        loadUrl(startUrl)
                    }
                })
            }
        }
    }
    DisposableEffect(Unit) { onDispose {
        children.forEach { it.destroy() }; children.clear()
        browser?.apply { stopLoading(); removeAllViews(); destroy() }; browser = null
    } }
}
