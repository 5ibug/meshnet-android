package net.ibug.meshnet.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.ibug.meshnet.core.AuthPrompt
import net.ibug.meshnet.core.DemoMode
import net.ibug.meshnet.core.MeshCore
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.core.Links
import net.ibug.meshnet.core.Message
import net.ibug.meshnet.core.PingResult

/**
 * 界面状态和操作。界面只通过它访问核心：
 * - [status]：每秒刷新的核心状态（state、设备列表等，见 [MeshStatus]）；
 * - [busy]：正在执行的操作（登录 / 连接 / 断开 / 注销），用于禁用按钮、显示进度；
 * - [events]：一次性事件（打开授权网页、请求 VPN 授权、提示错误），由 MainActivity 处理。
 */
class MainViewModel : ViewModel() {

    /** 演示模式（README 截图，只有 debug 包）：界面显示固定数据，不调用核心 */
    private val demo = DemoMode.data

    val status: StateFlow<MeshStatus> = (demo?.let { d -> flowOf(d.status()) } ?: MeshCore.statusUpdates())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MeshStatus())

    val logs: StateFlow<List<String>> = MeshCore.logs

    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    enum class Busy { LOGIN, CONNECT, DISCONNECT, LOGOUT }

    sealed interface UiEvent {
        /** 打开授权网页（Custom Tabs） */
        data class OpenAuth(val prompt: AuthPrompt) : UiEvent
        /** 需要先取得 VPN 授权再连接 */
        data object RequestVpnPermission : UiEvent
        data object StartVpn : UiEvent
        data object StopVpn : UiEvent
        data class Message(val text: String) : UiEvent
        /** 请求不受电池优化限制（系统对话框） */
        data object RequestBatteryUnrestricted : UiEvent
        /** 打开系统 VPN 设置（在那里开启"始终开启的 VPN"） */
        data object OpenVpnSettings : UiEvent
        /** 用浏览器打开网址（问题反馈等） */
        data class OpenUrl(val url: String) : UiEvent
    }

    private val _batteryUnrestricted = MutableStateFlow(true)

    /**
     * 应用是否已不受电池优化限制。为 false 时界面应提示用户允许后台运行，
     * 否则锁屏后系统可能限制网络，连接容易断。MainActivity 每次回到前台时刷新。
     */
    val batteryUnrestricted: StateFlow<Boolean> = _batteryUnrestricted.asStateFlow()

    fun setBatteryUnrestricted(v: Boolean) {
        _batteryUnrestricted.value = v
    }

    /** 允许后台运行（弹出系统对话框） */
    fun requestBatteryUnrestricted() {
        _events.tryEmit(UiEvent.RequestBatteryUnrestricted)
    }

    /** 打开系统 VPN 设置，用于开启"始终开启的 VPN" */
    fun openVpnSettings() {
        _events.tryEmit(UiEvent.OpenVpnSettings)
    }

    /** 浏览器授权登录。server 为空时用已保存 / 默认服务器（https://mesh.5ibug.net） */
    fun login(server: String = "") = launchBusy(Busy.LOGIN) {
        val prompt = withContext(Dispatchers.IO) { MeshCore.login(server) }
        _events.emit(UiEvent.OpenAuth(prompt))
    }

    /** 重新打开授权网页（状态为 logging_in 时） */
    fun reopenAuth() {
        val s = status.value
        if (s.authUrl.isNotEmpty()) _events.tryEmit(UiEvent.OpenAuth(AuthPrompt(s.authUrl, s.authCode)))
    }

    /** 连接：MainActivity 收到 RequestVpnPermission 后调用 VpnService.prepare，授权后启动服务 */
    fun connect() {
        if (demo != null) return
        _busy.value = Busy.CONNECT
        _events.tryEmit(UiEvent.RequestVpnPermission)
        clearBusyWhen { it.state == "running" || it.state == "starting" }
    }

    fun disconnect() {
        if (demo != null) return
        _busy.value = Busy.DISCONNECT
        _events.tryEmit(UiEvent.StopVpn)
        clearBusyWhen { it.state == "stopped" || it.state == "needs_login" }
    }

    /** VPN 授权被拒绝或启动失败 */
    fun connectFailed(msg: String) {
        _busy.value = null
        _events.tryEmit(UiEvent.Message(msg))
    }

    fun logout() = launchBusy(Busy.LOGOUT) {
        withContext(Dispatchers.IO) { MeshCore.logout() }
        _events.emit(UiEvent.StopVpn)
    }

    fun clearLogs() = MeshCore.clearLogs()

    // ---------- 问题反馈 ----------

    /** 打开问题反馈页（GitHub Issues） */
    fun openFeedback() {
        val url = status.value.feedbackUrl.ifEmpty { MeshCore.feedbackUrl }
        _events.tryEmit(UiEvent.OpenUrl(url))
    }

    // ---------- 消息中心 ----------

    /** 消息中心页面的状态。error 为服务器不支持（较旧）或网络错误时的提示 */
    data class MessagesUi(
        val loading: Boolean = false,
        val messages: List<Message> = emptyList(),
        val unread: Int = 0,
        val error: String? = null,
        /** 至少成功加载过一次 */
        val loaded: Boolean = false,
    )

    private val _messages = MutableStateFlow(MessagesUi())
    val messages: StateFlow<MessagesUi> = _messages.asStateFlow()

    /**
     * 打开消息中心时调用：加载列表，然后把未读的**普通消息**标为已读（强制公告只能在弹窗里确认）。
     * 列表里仍按加载时的已读状态显示（未读的带标记），下次打开才变为已读。
     */
    fun openMessages() {
        if (_messages.value.loading) return
        _messages.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val list = withContext(Dispatchers.IO) { demo?.messages() ?: MeshCore.messages() }
                _messages.value = MessagesUi(messages = list.messages, unread = list.unread, loaded = true)
                val unreadNotices = list.messages.filter { !it.read && !it.isPopup }.map { it.id }
                if (unreadNotices.isNotEmpty()) {
                    val after = withContext(Dispatchers.IO) { demo?.messages() ?: MeshCore.markRead(unreadNotices) }
                    _messages.update { it.copy(unread = after.unread) }
                }
            } catch (e: Exception) {
                MeshCore.log("读取消息失败: ${e.message}")
                _messages.update { it.copy(loading = false, error = e.message ?: "读取消息失败") }
            }
        }
    }

    /** 本次运行里已确认的强制公告：MarkRead 返回前（或状态缓存还没刷新时）不再弹出 */
    private val acknowledged = MutableStateFlow<Set<Long>>(emptySet())

    /**
     * 当前要弹窗显示的强制公告（一次一条），null 表示没有。
     * 弹窗只有"知道了"按钮，不能被返回键 / 点空白处关掉；点了调用 [confirmPopup]。
     */
    val popup: StateFlow<Message?> = combine(status, acknowledged) { s, acked ->
        s.popups.firstOrNull { it.id !in acked }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun confirmPopup(id: Long) {
        acknowledged.update { it + id }
        viewModelScope.launch {
            try {
                val after = withContext(Dispatchers.IO) { demo?.messages() ?: MeshCore.markRead(listOf(id)) }
                _messages.update { ui ->
                    ui.copy(unread = after.unread, messages = if (ui.loaded) after.messages else ui.messages)
                }
            } catch (e: Exception) {
                // 本次运行不再弹出；下次启动时如果服务器仍未记下已读会再弹一次
                MeshCore.log("确认公告失败: ${e.message}")
            }
        }
    }

    // ---------- 延迟检测 ----------

    /** 某台设备的检测状态：running 时 result 是上一次的结果（可能为 null） */
    data class PingUi(val running: Boolean = false, val result: PingResult? = null, val error: String? = null)

    private val _pings = MutableStateFlow<Map<String, PingUi>>(emptyMap())

    /** 按对端虚拟 IP 索引的检测结果（设备行和延迟检测页共用） */
    val pings: StateFlow<Map<String, PingUi>> = _pings.asStateFlow()

    /** 一次只跑一个检测：Ping 会占用几秒，逐台进行，不并发发出 */
    private val pingMutex = Mutex()

    /** 检测一台设备（ip 为虚拟 IP）。需要 VPN 已连接 */
    fun ping(ip: String) {
        if (_pings.value[ip]?.running == true) return
        _pings.update { it + (ip to (it[ip] ?: PingUi()).copy(running = true, error = null)) }
        viewModelScope.launch { pingOne(ip) }
    }

    private val _pingAllRunning = MutableStateFlow(false)
    val pingAllRunning: StateFlow<Boolean> = _pingAllRunning.asStateFlow()

    /** 逐台检测所有在线设备（"本机到其他设备"） */
    fun pingAll() {
        if (_pingAllRunning.value) return
        val ips = status.value.peers.filter { it.online && it.ip.isNotEmpty() }.map { it.ip }
        if (ips.isEmpty()) return
        _pingAllRunning.value = true
        _pings.update { m -> m + ips.associateWith { (m[it] ?: PingUi()).copy(running = true, error = null) } }
        viewModelScope.launch {
            try {
                for (ip in ips) pingOne(ip)
            } finally {
                _pingAllRunning.value = false
            }
        }
    }

    private suspend fun pingOne(ip: String) {
        pingMutex.withLock {
            val ui = try {
                PingUi(result = withContext(Dispatchers.IO) { demo?.ping(ip) ?: MeshCore.ping(ip) })
            } catch (e: Exception) {
                PingUi(result = _pings.value[ip]?.result, error = e.message ?: "检测失败")
            }
            _pings.update { it + (ip to ui) }
        }
    }

    /** "其他设备之间"的连接情况（来自 Links，各设备最近一次上报） */
    data class LinksUi(val loading: Boolean = false, val links: Links? = null, val error: String? = null)

    private val _links = MutableStateFlow(LinksUi())
    val links: StateFlow<LinksUi> = _links.asStateFlow()

    fun loadLinks() {
        if (_links.value.loading) return
        _links.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            _links.value = try {
                LinksUi(links = withContext(Dispatchers.IO) { demo?.links() ?: MeshCore.links() })
            } catch (e: Exception) {
                MeshCore.log("读取设备间连接失败: ${e.message}")
                LinksUi(links = _links.value.links, error = e.message ?: "读取失败")
            }
        }
    }

    private fun launchBusy(b: Busy, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = b
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                MeshCore.log("${b.name} 失败: ${e.message}")
                _events.emit(UiEvent.Message(e.message ?: "操作失败"))
            } finally {
                _busy.value = null
            }
        }
    }

    /** 状态达到条件或超时（15 秒）后清除 busy */
    private fun clearBusyWhen(done: (MeshStatus) -> Boolean) {
        val started = System.currentTimeMillis()
        viewModelScope.launch {
            while (_busy.value != null) {
                if (done(withContext(Dispatchers.IO) { MeshCore.status() }) ||
                    System.currentTimeMillis() - started > 15_000
                ) {
                    _busy.value = null
                }
                kotlinx.coroutines.delay(300)
            }
        }
    }
}
