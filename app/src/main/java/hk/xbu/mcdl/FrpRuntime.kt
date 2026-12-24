package hk.xbu.mcdl

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import frpclib.Frpclib
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.zip.ZipFile

internal object FrpRuntime {
    const val source = "https://raw.githubusercontent.com/pppscn/SmsForwarder/a142f9270624e96b15ecfae53035581354fb6434/app/libs/frpclib.aar"
    const val size = 21968804L
    const val digest = "de3a6d8f53046d78ffe25d3d39cf47089fc13e3321ae0ec97003c57336b71d00"
    private val hashes = mapOf(
        "arm64-v8a" to "0f1272a8e83340a4ece8f63a4964d937d3b1fa6da54c0d0eece0d92b1da228e3",
        "armeabi-v7a" to "09a2e48dbffe09fe9f97189f25385e15a1d0fcaca4c0abea82acceaa4ad2fbec",
        "x86" to "3ee3025c94ca5acd63dff2c3f7c7ccc9364b9b903cb7f025e71addb51836ea3e",
        "x86_64" to "6d5f4e57ccff26698f357bea64fced71c3ed85f92a4a064c59950f2bc3bb1a73",
    )
    val abi: String? get() = Build.SUPPORTED_ABIS.firstOrNull {
        (it in Build.SUPPORTED_64_BIT_ABIS) == android.os.Process.is64Bit() && it in hashes
    }
    private fun path(context: Context) = File(context.filesDir, "frp-runtime/$digest/$abi/libgojni.so")
    fun present(context: Context) = abi != null && path(context).isFile
    @Synchronized fun removeDownloadedLibrary(context: Context): Boolean {
        if (abi == null || FrpRuntimeService.state.value.active) return false
        val file = path(context)
        return !file.exists() || (file.isFile && file.delete())
    }
    private fun verified(file: File, expected: String): Boolean {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32768)
            while (true) { val n = input.read(buffer); if (n < 0) break; hash.update(buffer, 0, n) }
        }
        return MessageDigest.isEqual(hash.digest(), expected.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    }
    @Synchronized fun install(context: Context, aar: File) {
        val arch = checkNotNull(abi)
        check(aar.length() == size && verified(aar, digest))
        if (present(context) && verified(path(context), hashes.getValue(arch))) return
        val dest = path(context)
        val dir = checkNotNull(dest.parentFile)
        check(dir.isDirectory || dir.mkdirs())
        val tmp = File.createTempFile("runtime-", ".tmp", dir)
        try {
            ZipFile(aar).use { zip ->
                val entry = checkNotNull(zip.getEntry("jni/$arch/libgojni.so"))
                check(entry.size in 1..20_000_000)
                zip.getInputStream(entry).use { input -> tmp.outputStream().use { input.copyTo(it) } }
            }
            check(verified(tmp, hashes.getValue(arch)) && tmp.setReadOnly())
            android.system.Os.rename(tmp.absolutePath, dest.absolutePath)
        } finally { tmp.delete() }
    }
    @Synchronized fun load(context: Context): String {
        val file = path(context)
        check(verified(file, hashes.getValue(checkNotNull(abi))))
        System.load(file.absolutePath)
        go.Seq.setContext(context.applicationContext)
        return Frpclib.getVersion()
    }
}

internal data class FrpLive(
    val active: Boolean = false,
    val message: String = "未运行",
    val error: String? = null,
    val logs: List<String> = emptyList(),
)

internal fun FrpLive.withLog(raw: String): FrpLive {
    val line = raw.trim().take(1500)
    if (line.isEmpty()) return this
    val lower = line.lowercase(java.util.Locale.ROOT)
    val failed = "[e]" in lower || "[error]" in lower || "start error" in lower ||
        "failed" in lower || "address already in use" in lower || "port already used" in lower ||
        "port unavailable" in lower || "proxy name already exists" in lower
    val reason = when {
        !failed -> null
        listOf("port already used", "port already in use", "address already in use", "port unavailable", "port is unavailable", "port is already used", "port already exists", "listen port error", "bind: ").any { it in lower } ->
            "服务端转发端口被占用或不可用，请更换远程端口。"
        "already exists" in lower || "already registered" in lower -> "隧道名可能已被使用，请更换隧道名。"
        "token" in lower || "authentication" in lower || "unauthorized" in lower -> "FRP 认证失败，请检查服务端令牌。"
        "connection refused" in lower || "timeout" in lower || "no such host" in lower || "deadline exceeded" in lower -> "FRP 连接失败，请检查地址、端口和网络。"
        else -> "FRP 报错，请查看下方日志。"
    }
    val next = when {
        "start proxy success" in lower || "proxy start success" in lower -> copy(message = "至少一条隧道已建立")
        reason != null -> copy(error = reason)
        "login to server success" in lower && error == null -> copy(message = "已连接服务端，等待隧道建立…")
        else -> this
    }
    return next.copy(logs = (logs + line).takeLast(100))
}

internal class FrpRuntimeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    @Volatile private var cancelled = false
    @Volatile private var ready = false
    @Volatile private var finishing = false
    private var offset = 0L
    private var secret = ""
    private var customConfig = false
    private lateinit var logFile: File
    private var watch: java.util.concurrent.ScheduledFuture<*>? = null

    private fun redact(value: String): String {
        if (customConfig && Regex("(?i)\\b(?:token|password|clientSecret|secretKey|secret|authorization)\\s*[:=]").containsMatchIn(value)) {
            return "[FRP] 已隐藏可能含凭据的日志行"
        }
        if (secret.isBlank()) return value
        val escaped = secret.replace("\\", "\\\\").replace("\"", "\\\"")
        return value.replace(escaped, "[已隐藏]").replace(secret, "[已隐藏]")
    }

    private fun drain(final: Boolean = false) {
        if (!logFile.isFile) return
        java.io.RandomAccessFile(logFile, "r").use { file ->
            if (file.length() < offset) offset = 0
            val size = minOf(file.length() - offset, 32768).toInt()
            if (size <= 0) return
            file.seek(offset)
            val bytes = ByteArray(size)
            file.readFully(bytes)
            val last = bytes.indexOfLast { it == 10.toByte() }
            val consumed = if (final || size == 32768 && last == -1) size else last + 1
            if (consumed == 0) return
            offset += consumed
            val lines = String(bytes, 0, consumed, Charsets.UTF_8).lineSequence().map(::redact).toList()
            state.update { current -> lines.fold(current) { acc, line -> acc.withLog(line) } }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") { stopSelf(); return START_NOT_STICKY }
        if (state.value.active) return START_NOT_STICKY
        val config = intent?.getStringExtra("config")
        if (config.isNullOrBlank()) { stopSelf(); return START_NOT_STICKY }
        secret = intent.getStringExtra("redact").orEmpty()
        customConfig = intent.getBooleanExtra("custom", false)
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("frp", "FRP 客户端", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 0, Intent(this, FrpRuntimeService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
            val notice = Notification.Builder(this, "frp").setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle("FRP 客户端").setOngoing(true).addAction(Notification.Action.Builder(null, "停止", stop).build()).build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(2802, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(2802, notice)
            state.value = FrpLive(true, "正在启动…", logs = listOf("正在加载 FRP 运行库…"))
            logFile = File.createTempFile("frp-session-", ".log", cacheDir)
            val path = logFile.absolutePath.replace("\\", "\\\\").replace("\"", "\\\"")
            val loggedConfig = if (customConfig && Regex("(?m)^\\s*(?:\\[+\\s*[\"']?log(?:[.\\]\\s\"']|$)|[\"']?log[\"']?\\s*[.=])").containsMatchIn(config)) {
                state.update { it.withLog("原始配置已指定日志输出，应用内仅显示启停状态及返回错误。") }
                config
            } else "log.to = \"$path\"\nlog.level = \"info\"\nlog.disablePrintColor = true\n$config"
            watch = logsWorker.scheduleWithFixedDelay({ runCatching { drain() } }, 0, 300, java.util.concurrent.TimeUnit.MILLISECONDS)
            worker.execute {
                try {
                    if (cancelled) return@execute
                    val version = FrpRuntime.load(this)
                    ready = true
                    if (cancelled) return@execute
                    state.update { it.withLog("运行库版本：$version") }
                    val error = Frpclib.runContent(ID, loggedConfig)
                    if (!cancelled) {
                        if (!error.isNullOrBlank()) fail(error)
                        else stopSelf()
                    }
                } catch (e: Exception) { fail(e.message ?: "运行库初始化失败") }
                catch (e: LinkageError) { fail(e.message ?: "原生运行库加载失败") }
            }
        } catch (e: Exception) { fail(e.message ?: "无法启动前台服务") }
        return START_NOT_STICKY
    }

    private fun fail(detail: String) {
        if (cancelled) return
        finishing = true
        state.update { it.withLog("[E] ${redact(detail)}").copy(message = "FRP 启动失败") }
        stopSelf()
    }

    override fun onDestroy() {
        cancelled = true
        watch?.cancel(false)
        stopper.execute {
            if (ready) runCatching { Frpclib.close(ID) }
            logsWorker.execute {
                if (::logFile.isInitialized) { runCatching { drain(final = true) }; logFile.delete() }
                state.update { it.copy(active = false, message = if (finishing) "FRP 启动失败" else "未运行", logs = (it.logs + "FRP 已停止").takeLast(100)) }
            }
        }
        super.onDestroy()
    }
    companion object {
        private const val ID = "mcdl-frp"
        private val worker = Executors.newSingleThreadExecutor()
        private val stopper = Executors.newSingleThreadExecutor()
        private val logsWorker = Executors.newSingleThreadScheduledExecutor()
        val state = MutableStateFlow(FrpLive())
    }
}
