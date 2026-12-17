package net.ibug.meshnet.core

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.net.LinkProperties
import androidx.core.content.edit
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import net.ibug.meshnet.BuildConfig
import net.ibug.meshnet.core.mesh.Config
import net.ibug.meshnet.core.mesh.Engine
import net.ibug.meshnet.core.mesh.Host
import net.ibug.meshnet.core.mesh.Mesh
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 整个应用唯一的 Go 引擎（单进程：界面和 VpnService 共用）。
 *
 * - 登录、注销、读状态：界面直接调用（都会阻塞，必须在后台线程）。
 * - 连接 / 断开：由 [net.ibug.meshnet.vpn.MeshVpnService] 调用 start / stop。
 * - Go 需要建立系统 VPN 时回调 [TunProvider]（由正在运行的 VpnService 提供）。
 */
object MeshCore {
    private const val TAG = "MeshNet"
    private const val MAX_LOG_LINES = 1000
    private const val KEY_SELF_NAME = "self_name"

    /** 正在运行的 VpnService 实现它，供 Go 建立 / 重建系统 VPN */
    interface TunProvider {
        fun openTun(cfg: TunConfig): Int
        fun protect(fd: Int): Boolean
    }

    @Volatile
    var tunProvider: TunProvider? = null

    private lateinit var engine: Engine
    private lateinit var statePath: String
    private lateinit var prefs: SharedPreferences
    private lateinit var hostname: String

    /** 服务器给本机定的名称（最近一次连接时记下，未连接时显示用） */
    @Volatile
    private var savedSelfName: String? = null

    private val _logs = MutableStateFlow<List<String>>(emptyList())

    /** 应用内日志（最近 [MAX_LOG_LINES] 行），日志页显示、可导出 */
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    fun init(context: Context) {
        if (::engine.isInitialized) return
        statePath = File(context.filesDir, "state.json").path
        prefs = context.getSharedPreferences("mesh", Context.MODE_PRIVATE)
        savedSelfName = prefs.getString(KEY_SELF_NAME, null)
        hostname = deviceName(context)
        val cfg = Config().apply {
            statePath = this@MeshCore.statePath
            hostname = this@MeshCore.hostname
            version = BuildConfig.VERSION_NAME
            // 不随重装变化的本机标识（核心加盐哈希后才发给服务器）：公告已读状态、强制公告只弹一次
            machineID = androidId(context)
        }
        engine = Mesh.newEngine(cfg, host)
        log("MeshNet ${BuildConfig.VERSION_NAME}（Go ${Mesh.version()}），设备名 ${cfg.hostname}")
    }

    /**
     * 当前状态（阻塞，读本地文件，很快）。
     *
     * 核心只在连接后才给出本机信息（self）；未连接时用最近一次连接时的名称
     * （服务器可能改过，例如 sdk_gphone64 → sdk-gphone64），没有时用设备名，界面就能一直显示本机名称。
     */
    fun status(): MeshStatus = try {
        val s = MeshStatus.parse(engine.status())
        val name = s.self?.name.orEmpty()
        when {
            name.isNotEmpty() -> {
                if (name != savedSelfName) {
                    savedSelfName = name
                    prefs.edit { putString(KEY_SELF_NAME, name) }
                }
                s
            }
            s.loggedIn -> s.copy(
                self = (s.self ?: MeshStatus.Node(name = "", ip = "", dnsName = "", os = "android"))
                    .copy(name = savedSelfName ?: hostname)
            )
            else -> s
        }
    } catch (e: Exception) {
        log("读取状态失败: ${e.message}")
        MeshStatus()
    }

    /** 每秒读一次状态（界面可见时收集） */
    fun statusUpdates(intervalMs: Long = 1000): Flow<MeshStatus> = flow {
        while (true) {
            emit(status())
            delay(intervalMs)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * 发起浏览器授权登录（阻塞，最多约 20 秒）。返回要打开的网址和授权码；
     * 用户在网页上批准后，状态从 logging_in 变为已登录。server 为空时用已保存 / 默认服务器。
     */
    fun login(server: String): AuthPrompt {
        val o = JSONObject(engine.login(server.trim()))
        return AuthPrompt(o.optString("url"), o.optString("code"))
    }

    /** 注销本设备（阻塞，最多约 20 秒），会先断开连接。重新登录后服务器可能给出不同的名称，所以清掉记下的名称 */
    fun logout() {
        engine.logout()
        savedSelfName = null
        prefs.edit { remove(KEY_SELF_NAME) }
    }

    /** VpnService 调用：开始连接循环 */
    fun start() = engine.start()

    /** VpnService 调用：停止连接并关闭虚拟网卡（阻塞，最多 10 秒） */
    fun stop() = engine.stop()

    val running: Boolean get() = ::engine.isInitialized && engine.running()

    fun networkChanged() = engine.networkChanged()

    /**
     * 把底层物理网络的地址和 DNS 交给 Go（缓存起来供核心使用），lp 为 null 表示没有可用网络。
     * 网络出现、切换、地址或 DNS 变化时都要调用；切换时之后再调用 [networkChanged]。
     */
    fun setNetwork(lp: LinkProperties?) {
        val o = JSONObject()
            .put("addrs", JSONArray(lp?.linkAddresses?.map { it.toString() } ?: emptyList<String>()))
            .put("dns", JSONArray(lp?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList<String>()))
        try {
            engine.setNetwork(o.toString())
        } catch (e: Exception) {
            log("更新网络信息失败: ${e.message}")
        }
    }

    fun trimMemory() {
        if (::engine.isInitialized) engine.trimMemory()
    }

    fun log(msg: String) {
        Log.i(TAG, msg)
        val line = "${timeFormat.format(Date())} $msg"
        _logs.update { (it + line).takeLast(MAX_LOG_LINES) }
    }

    fun clearLogs() = _logs.update { emptyList() }

    // ---------- 消息中心、延迟检测（都会阻塞，必须在后台线程） ----------

    /** 消息中心的公告列表（需要已登录，不需要 VPN 打开）。服务器太旧时抛出"服务器版本较旧，不支持消息中心" */
    fun messages(): MessageList = MessageList.parse(engine.messages())

    /**
     * 把公告标为已读并返回最新列表。ids 必须是具体的 ID：
     * 核心把空列表当作"全部已读"（连还没弹出的强制公告也会标掉），这里不提供那种用法。
     */
    fun markRead(ids: Collection<Long>): MessageList {
        require(ids.isNotEmpty()) { "markRead 需要具体的公告 ID" }
        return MessageList.parse(engine.markRead(JSONArray(ids.toList()).toString()))
    }

    /** 实时检测到对端的延迟（建议传虚拟 IP）。count 个探测包，耗时约 count×0.3 秒 + 2 秒；需要 VPN 已连接 */
    fun ping(peer: String, count: Int = 5): PingResult = PingResult.parse(engine.ping(peer, count.toLong()))

    /** 同账号设备之间的连接情况（其他设备上报的），延迟检测页的"其他设备之间" */
    fun links(): Links = Links.parse(engine.links())

    /** 问题反馈地址 */
    val feedbackUrl: String get() = Mesh.feedbackURL()

    private val host = object : Host {
        override fun openTUN(cfgJSON: String): Int {
            val p = tunProvider ?: throw IllegalStateException("VPN 服务没有运行")
            return p.openTun(TunConfig.parse(cfgJSON))
        }

        override fun updateRoutes(cfgJSON: String): Int {
            val p = tunProvider ?: throw IllegalStateException("VPN 服务没有运行")
            return p.openTun(TunConfig.parse(cfgJSON))
        }

        override fun protectFD(fd: Int): Boolean = tunProvider?.protect(fd) ?: false

        override fun onStatus(statusJSON: String) {
            // 界面定时读状态，这里不用处理
        }

        override fun log(msg: String) = this@MeshCore.log(msg)
    }

    @SuppressLint("HardwareIds") // 用途就是识别同一台设备（公告已读），核心只上报加盐哈希
    private fun androidId(context: Context): String = try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
    } catch (_: Exception) {
        "" // 为空时核心生成随机值存在 state.json
    }

    private fun deviceName(context: Context): String {
        val name = try {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        } catch (_: Exception) {
            null
        }
        return name?.takeIf { it.isNotBlank() } ?: Build.MODEL
    }
}

data class AuthPrompt(val url: String, val code: String)

/** Go 交来的系统 VPN 配置（Host.OpenTUN / UpdateRoutes 的 cfgJSON） */
data class TunConfig(
    val ip: String,
    val prefix: String,
    val mtu: Int,
    val dns: String,
    val dnsSuffix: String,
    val routes: List<String>,
) {
    companion object {
        fun parse(json: String): TunConfig {
            val o = JSONObject(json)
            val routes = o.optJSONArray("routes")
            return TunConfig(
                ip = o.getString("ip"),
                prefix = o.getString("prefix"),
                mtu = o.optInt("mtu", 1280),
                dns = o.optString("dns"),
                dnsSuffix = o.optString("dns_suffix"),
                routes = if (routes == null) emptyList() else (0 until routes.length()).map { routes.getString(it) },
            )
        }
    }
}
