package net.ibug.meshnet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.ui.MainViewModel.Busy

@Composable
fun MeshNetApp(vm: MainViewModel) {
    val status by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    MeshTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                Box(Modifier.widthIn(max = 760.dp).fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        status.state.isEmpty() -> CircularProgressIndicator()
                        status.loggedIn -> NetworkScreens(vm, status, busy)
                        else -> LoginFlow(status, busy, vm::login, vm::reopenAuth)
                    }
                }
            }
        }
    }
}

private enum class Page { Home, Peer, Account, Logs, Messages, Latency }

@Composable
private fun NetworkScreens(vm: MainViewModel, status: MeshStatus, busy: Busy?) {
    val batteryUnrestricted by vm.batteryUnrestricted.collectAsStateWithLifecycle()
    val popup by vm.popup.collectAsStateWithLifecycle()
    val pings by vm.pings.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    var returnTo by rememberSaveable { mutableStateOf(Page.Home) }
    var peerId by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    fun open(target: Page) {
        returnTo = page
        page = target
    }
    val back = {
        page = when (page) {
            Page.Logs -> Page.Account
            Page.Messages, Page.Latency -> returnTo
            else -> Page.Home
        }
    }
    BackHandler(enabled = page != Page.Home, onBack = back)

    // 核心停机后可能只返回空节点。只在当前账号的会话内保留已分配的本机信息。
    var lastNode by remember(status.server, status.user) { mutableStateOf<MeshStatus.Node?>(null) }
    val node = status.self
    if (node != null && node.ip.isNotBlank() && node != lastNode) {
        SideEffect { lastNode = node }
    }
    val displayStatus = if (node?.ip.isNullOrBlank() && lastNode != null && status.state != "running") {
        status.copy(self = lastNode)
    } else status

    when (page) {
        Page.Home -> HomeScreen(
            status = displayStatus,
            busy = busy,
            batteryUnrestricted = batteryUnrestricted,
            listState = listState,
            pings = pings,
            onMessages = { open(Page.Messages) },
            onLatency = { open(Page.Latency) },
            onAccount = { page = Page.Account },
            onToggle = if (status.state == "stopped") vm::connect else vm::disconnect,
            onRequestBattery = vm::requestBatteryUnrestricted,
            onPeer = {
                peerId = it.displayId
                page = Page.Peer
            },
        )
        // 只保存标识，详情页始终使用当前网络地图中的设备数据。
        Page.Peer -> {
            val peer = status.peers.firstOrNull { it.displayId == peerId }
            PeerScreen(
                peer = peer,
                connected = status.state == "running",
                ping = peer?.let { pings[it.ip] },
                onPing = vm::ping,
                onBack = back,
            )
        }
        Page.Account -> AccountScreen(
            status = displayStatus,
            busy = busy,
            batteryUnrestricted = batteryUnrestricted,
            onBack = back,
            onRequestBattery = vm::requestBatteryUnrestricted,
            onVpnSettings = vm::openVpnSettings,
            onMessages = { open(Page.Messages) },
            onLatency = { open(Page.Latency) },
            onFeedback = vm::openFeedback,
            onLogs = { page = Page.Logs },
            onLogout = vm::logout,
        )
        Page.Logs -> {
            val lines by vm.logs.collectAsStateWithLifecycle()
            LogScreen(lines, back, vm::clearLogs)
        }
        Page.Messages -> {
            val messages by vm.messages.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { vm.openMessages() }
            MessagesScreen(messages, back, vm::openMessages)
        }
        Page.Latency -> {
            val links by vm.links.collectAsStateWithLifecycle()
            val pingAllRunning by vm.pingAllRunning.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { vm.loadLinks() }
            LatencyScreen(
                status = displayStatus, pings = pings, pingAllRunning = pingAllRunning, linksUi = links,
                onBack = back, onPing = vm::ping, onPingAll = vm::pingAll, onRefresh = vm::loadLinks,
            )
        }
    }
    popup?.let { message ->
        key(message.id) { AnnouncementDialog(message) { vm.confirmPopup(message.id) } }
    }
}

internal val MeshStatus.Peer.displayId: String
    get() = ip.ifBlank { dnsName.ifBlank { name } }
