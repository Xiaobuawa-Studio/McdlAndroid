package hk.xbu.mcdl

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.Closeable
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Locale

internal class PortRelayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var relay: Closeable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != "start") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (state.value.starting || state.value.running) return START_NOT_STICKY
        val protocol = RelayProtocol.entries.firstOrNull { it.name == intent.getStringExtra("protocol") }
        val port = intent.getIntExtra("port", 0)
        val remotePort = intent.getIntExtra("remotePort", 0)
        val host = intent.getStringExtra("host").orEmpty()
        val lan = intent.getBooleanExtra("lan", false)
        if (protocol == null || port !in 1024..65535 || remotePort !in 1..65535 || host.isBlank()) {
            state.value = PortRelayState(message = "转发配置不完整。")
            stopSelf(); return START_NOT_STICKY
        }
        try {
            val mgr = getSystemService(NotificationManager::class.java)
            mgr.createNotificationChannel(NotificationChannel("port-relay", "端口转发", NotificationManager.IMPORTANCE_LOW))
            val halt = PendingIntent.getService(this, 0, Intent(this, PortRelayService::class.java).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = Notification.Builder(this, "port-relay").setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle("端口转发").setContentText("${protocol.label} · $port").setOngoing(true)
                .addAction(Notification.Action.Builder(null, "停止", halt).build()).build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(2801, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(2801, notice)
        } catch (_: Exception) {
            state.value = PortRelayState(message = "无法启动前台服务，请检查系统限制。")
            stopSelf(); return START_NOT_STICKY
        }
        state.value = PortRelayState(starting = true, message = "正在解析目标并绑定端口…")
        scope.launch {
            try {
                val address = withContext(Dispatchers.IO) { InetAddress.getByName(host) }
                val localSelf = address.isLoopbackAddress || java.net.NetworkInterface.getByInetAddress(address) != null
                require(!(port == remotePort && (address.isLoopbackAddress || (lan && localSelf))))
                val bind = if (lan) "0.0.0.0" else "127.0.0.1"
                // Bind on the owner thread so a cancelled start cannot leak a listener.
                relay = startPortRelay(protocol, InetAddress.getByName(bind), port, InetSocketAddress(address, remotePort))
                state.value = PortRelayState(running = true, message = "${protocol.label} · $bind:$port → $host:$remotePort")
            } catch (e: CancellationException) { throw e }
            catch (_: IllegalArgumentException) { fail("目标不能指向本条转发的监听端口。") }
            catch (_: java.net.UnknownHostException) { fail("找不到目标主机。") }
            catch (_: java.net.BindException) { fail("端口已被占用或无法监听。") }
            catch (_: Exception) { fail("转发无法启动，请检查配置。") }
        }
        return START_NOT_STICKY
    }

    private fun fail(message: String) { state.value = PortRelayState(message = message); stopSelf() }

    override fun onDestroy() {
        scope.cancel()
        relay?.close(); relay = null
        if (state.value.running || state.value.starting) state.value = PortRelayState()
        super.onDestroy()
    }

    companion object { val state = MutableStateFlow(PortRelayState()) }
}

internal data class PortRelayState(val running: Boolean = false, val starting: Boolean = false, val message: String = "未运行")

internal fun keepAliveGuide(brand: String): String = when (brand.trim().lowercase(Locale.ROOT)) {
    "huawei", "honor" -> "在系统电池设置中检查「应用启动管理」，如需后台转发，允许本应用后台活动。"
    "xiaomi", "redmi", "poco" -> "在应用电池管理中检查后台电量限制，必要时允许本应用后台运行。"
    "oppo", "oneplus", "realme", "vivo", "iqoo", "samsung" -> "在应用信息的电池或后台管理中，检查本应用是否被限制后台运行。"
    else -> "在系统设置 → 应用 → 本应用 → 电池中，检查后台运行限制。"
}
