package net.ibug.meshnet.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import net.ibug.meshnet.MainActivity
import net.ibug.meshnet.R
import net.ibug.meshnet.core.MeshCore
import net.ibug.meshnet.core.TunConfig
import kotlin.concurrent.thread

/**
 * 系统 VPN：前台服务，运行 Go 连接循环，按 Go 的要求建立虚拟网卡。
 *
 * 启动前界面要先用 [VpnService.prepare] 取得用户授权；"始终开启的 VPN"由系统直接启动。
 */
class MeshVpnService : VpnService(), MeshCore.TunProvider {

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var stopping = false

    override fun onCreate() {
        super.onCreate()
        MeshCore.init(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn("用户断开")
            return START_NOT_STICKY
        }
        // ACTION_START，或系统因"始终开启的 VPN"启动（action 为 android.net.VpnService / null）
        startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        stopping = false
        goForeground()
        MeshCore.tunProvider = this
        try {
            MeshCore.start()
        } catch (e: Exception) {
            MeshCore.log("连接失败: ${e.message}")
            stopVpn("无法启动")
            return
        }
        registerNetworkCallback()
    }

    private fun stopVpn(reason: String) {
        if (stopping) return
        stopping = true
        MeshCore.log("断开连接：$reason")
        unregisterNetworkCallback()
        // stop 会阻塞（最多 10 秒），不能在主线程
        thread(name = "mesh-stop") {
            try {
                MeshCore.stop()
            } catch (e: Exception) {
                MeshCore.log("断开时出错: ${e.message}")
            }
            if (MeshCore.tunProvider === this) MeshCore.tunProvider = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** 被其他 VPN 应用取代，或用户在系统设置里断开 */
    override fun onRevoke() {
        stopVpn("系统撤销了 VPN 授权")
    }

    override fun onDestroy() {
        unregisterNetworkCallback()
        if (MeshCore.running) {
            thread(name = "mesh-stop") { MeshCore.stop() }
        }
        if (MeshCore.tunProvider === this) MeshCore.tunProvider = null
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MeshCore.trimMemory()
    }

    // ---------- MeshCore.TunProvider（在 Go 的线程上调用） ----------

    override fun openTun(cfg: TunConfig): Int {
        val b = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(cfg.mtu)
            .addAddress(cfg.ip, 32)
        addRoute(b, cfg.prefix)
        cfg.routes.forEach { addRoute(b, it) }
        // 第一版不设 DNS：Android 不能按域名分流，设了 MagicDNS 当 DNS 就上不了网（HANDOFF 4.2）
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) b.setMetered(false)
        b.setConfigureIntent(mainActivityIntent())
        val pfd = b.establish() ?: throw IllegalStateException("没有 VPN 授权")
        MeshCore.log("虚拟网卡已建立：${cfg.ip}，路由 ${(listOf(cfg.prefix) + cfg.routes).joinToString()}")
        return pfd.detachFd() // 所有权交给 Go
    }

    override fun protect(fd: Int): Boolean = super.protect(fd)

    private fun addRoute(b: Builder, cidr: String) {
        try {
            val (addr, bits) = cidr.split('/', limit = 2)
            b.addRoute(addr, bits.toInt())
        } catch (e: Exception) {
            MeshCore.log("忽略无效路由 $cidr: ${e.message}")
        }
    }

    // ---------- 网络切换 ----------

    /**
     * 监听底层物理网络（Wi-Fi / 移动网络）的切换。
     *
     * VPN 打开后本应用的"默认网络"就是 VPN 自己，切换 Wi-Fi 时它不变，所以不能用 registerDefaultNetworkCallback，
     * 要监听排除 VPN 的网络（NET_CAPABILITY_NOT_VPN）。Android 12 起用 registerBestMatchingNetworkCallback
     * 只跟踪系统当前选用的那个网络；更早的版本收到的是所有可用网络，用"当前网络断开 / 出现新网络"近似判断。
     */
    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val cm = getSystemService(ConnectivityManager::class.java)
        val registeredAt = SystemClock.elapsedRealtime()
        val cb = object : ConnectivityManager.NetworkCallback() {
            // 注册后系统会先回调一次当前网络，作为基准，不算切换
            private var last: Network? = null
            private var lastAddrs: Set<String>? = null

            override fun onAvailable(network: Network) {
                val switched = last != null && last != network
                if (last != network) lastAddrs = null
                last = network
                // 旧版本系统注册时会依次回调每个可用网络，开始几秒内的不算切换
                if (switched && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ||
                        SystemClock.elapsedRealtime() - registeredAt > 5_000)
                ) {
                    MeshCore.log("底层网络已切换")
                    MeshCore.networkChanged()
                }
            }

            // 同一网络的地址变化（如 Wi-Fi 重新获取 IP）也要重建；DNS、路由等其他变化忽略
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
                if (network != last) return
                val addrs = lp.linkAddresses.map { it.toString() }.toSet()
                val prev = lastAddrs
                lastAddrs = addrs
                if (prev != null && prev != addrs) {
                    MeshCore.log("本机网络地址变化：${addrs.joinToString()}")
                    MeshCore.networkChanged()
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                cm.registerBestMatchingNetworkCallback(request, cb, Handler(Looper.getMainLooper()))
            } else {
                cm.registerNetworkCallback(request, cb)
            }
            networkCallback = cb
        } catch (e: Exception) {
            MeshCore.log("监听网络变化失败: ${e.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
    }

    // ---------- 前台通知 ----------

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_vpn), NotificationManager.IMPORTANCE_LOW)
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MeshVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_connected))
            .setContentIntent(mainActivityIntent())
            .addAction(0, getString(R.string.action_disconnect), stop)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, n)
            }
        } catch (e: Exception) {
            // VPN 建立后系统本身会保活 VpnService，前台通知失败不影响连接
            MeshCore.log("前台通知启动失败: ${e.message}")
        }
    }

    private fun mainActivityIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val ACTION_START = "net.ibug.meshnet.START"
        private const val ACTION_STOP = "net.ibug.meshnet.STOP"
        private const val CHANNEL_ID = "vpn"
        private const val NOTIFICATION_ID = 1

        /** 连接（调用前必须已通过 VpnService.prepare 取得授权） */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, MeshVpnService::class.java).setAction(ACTION_START)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeshVpnService::class.java).setAction(ACTION_STOP))
        }
    }
}
