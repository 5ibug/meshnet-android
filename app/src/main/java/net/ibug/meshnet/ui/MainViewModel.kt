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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.ibug.meshnet.core.AuthPrompt
import net.ibug.meshnet.core.MeshCore
import net.ibug.meshnet.core.MeshStatus

/**
 * 界面状态和操作。界面只通过它访问核心：
 * - [status]：每秒刷新的核心状态（state、设备列表等，见 [MeshStatus]）；
 * - [busy]：正在执行的操作（登录 / 连接 / 断开 / 注销），用于禁用按钮、显示进度；
 * - [events]：一次性事件（打开授权网页、请求 VPN 授权、提示错误），由 MainActivity 处理。
 */
class MainViewModel : ViewModel() {

    val status: StateFlow<MeshStatus> = MeshCore.statusUpdates()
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
        _busy.value = Busy.CONNECT
        _events.tryEmit(UiEvent.RequestVpnPermission)
        clearBusyWhen { it.state == "running" || it.state == "starting" }
    }

    fun disconnect() {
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
