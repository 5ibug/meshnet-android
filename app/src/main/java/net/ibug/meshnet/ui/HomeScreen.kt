package net.ibug.meshnet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.core.MeshStatus.Peer
import net.ibug.meshnet.ui.MainViewModel.Busy
import net.ibug.meshnet.ui.MainViewModel.PingUi

@Composable
internal fun HomeScreen(
    status: MeshStatus,
    busy: Busy?,
    batteryUnrestricted: Boolean,
    listState: LazyListState,
    pings: Map<String, PingUi>,
    onMessages: () -> Unit,
    onLatency: () -> Unit,
    onAccount: () -> Unit,
    onToggle: () -> Unit,
    onRequestBattery: () -> Unit,
    onPeer: (Peer) -> Unit,
) {
    val peers = remember(status.peers) { status.peers.sortedByDescending { it.online } }
    val connected = status.state == "running"
    val colors = MaterialTheme.colorScheme
    Column {
        PageBar("MeshNet") {
            IconButton(onClick = onLatency) {
                Icon(Icons.Outlined.Speed, "延迟检测", tint = colors.primary)
            }
            Box(contentAlignment = Alignment.TopEnd) {
                IconButton(onClick = onMessages) {
                    val label = if (status.unread > 0) "消息，${status.unread} 条未读" else "消息"
                    Icon(Icons.Outlined.Notifications, label, tint = colors.primary)
                }
                if (status.unread > 0) {
                    Badge(Modifier.padding(top = 3.dp).clearAndSetSemantics {}) {
                        Text(if (status.unread > 99) "99+" else status.unread.toString())
                    }
                }
            }
            IconButton(onClick = onAccount) {
                Icon(Icons.Outlined.AccountCircle, "账号与设置", Modifier.size(30.dp), tint = colors.primary)
            }
        }
        LazyColumn(
            state = listState, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        ) {
            item {
                Panel {
                    ConnectionSwitch(status, busy, onToggle)
                    if (status.error.isNotBlank()) {
                        Row(
                            Modifier.fillMaxWidth().background(colors.errorContainer).padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = colors.error)
                            Text(status.error, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                        }
                    }
                    HorizontalDivider()
                    LocalDevice(status)
                }
            }
            if (!batteryUnrestricted) {
                item { BackgroundRunPrompt(onRequestBattery) }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 24.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SectionTitle("其他设备")
                    if (peers.isNotEmpty()) {
                        Text(
                            "${peers.count { it.online }} 台在线 · 共 ${peers.size} 台",
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (peers.isEmpty()) {
                item {
                    Panel {
                        if (connected) {
                            EmptyState(Icons.Outlined.Devices, "还没有其他设备", "在其他设备上登录同一账号，即可互相访问。")
                        } else if (status.state == "starting" || busy == Busy.CONNECT) {
                            EmptyState(Icons.Outlined.Devices, "正在获取设备列表")
                        } else {
                            EmptyState(Icons.Outlined.Devices, "连接后显示设备", "连接后，你可以在这里看到同一账号下的其他设备。")
                        }
                    }
                }
            }
            itemsIndexed(peers, key = { _, peer -> peer.displayId }) { index, peer ->
                val top = if (index == 0) 20.dp else 0.dp
                val bottom = if (index == peers.lastIndex) 20.dp else 0.dp
                Surface(
                    onClick = { onPeer(peer) },
                    shape = RoundedCornerShape(top, top, bottom, bottom), color = colors.surface,
                ) {
                    Column {
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp))
                        PeerRow(peer, connected, pings[peer.ip])
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundRunPrompt(onRequestBattery: () -> Unit) {
    Panel(Modifier.padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("允许后台运行", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "否则锁屏后连接可能被系统中断", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRequestBattery) { Text("去设置") }
        }
    }
}

@Composable
private fun ConnectionSwitch(status: MeshStatus, busy: Busy?, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val running = status.state == "running"
    val starting = status.state == "starting" || busy == Busy.CONNECT
    val label = when {
        busy == Busy.DISCONNECT -> "正在断开"
        busy == Busy.LOGOUT -> "正在注销"
        starting -> "连接中"
        running -> "已连接"
        else -> "未连接"
    }
    val subtitle = when {
        busy == Busy.DISCONNECT || busy == Busy.LOGOUT -> "正在退出网络"
        starting -> "正在加入网络"
        !running -> "连接私有网络"
        status.relayConnected -> "中继已连接"
        else -> "中继未连接"
    }
    // 核心重试时仍可关闭开关，避免持续连接失败时无法断开。
    val enabled = busy == null && (running || starting || status.state == "stopped")
    val checked = (running || starting) && busy != Busy.DISCONNECT && busy != Busy.LOGOUT
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(colors.surface, colors.primaryContainer)))
            .semantics { stateDescription = label }
            .toggleable(checked, enabled = enabled, role = Role.Switch) { onToggle() }
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(46.dp).background(
                if (running) colors.secondaryContainer else colors.primaryContainer, CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (starting || busy != null) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            } else {
                Icon(
                    if (running) Icons.Rounded.VerifiedUser else Icons.Outlined.Shield,
                    null, Modifier.size(26.dp), tint = if (running) colors.secondary else colors.primary,
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = if (running && !status.relayConnected && busy == null) colors.tertiary else colors.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked, onCheckedChange = null, enabled = enabled,
            modifier = Modifier.padding(horizontal = 4.dp).scale(1.12f),
            colors = SwitchDefaults.colors(
                checkedTrackColor = colors.primary, checkedThumbColor = colors.onPrimary,
                uncheckedBorderColor = colors.outline, uncheckedThumbColor = colors.outline,
            ),
        )
    }
}

@Composable
private fun LocalDevice(status: MeshStatus) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val ip = status.self?.ip.orEmpty()
    val dns = status.self?.dnsName.orEmpty().ifBlank { status.dnsName }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val name = status.self?.name.orEmpty()
            Text(
                name.ifBlank { "本机" }, Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (name.isNotBlank()) Text(
                "本机", Modifier.background(colors.primaryContainer, RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                color = colors.primary, style = MaterialTheme.typography.labelSmall,
            )
        }
        Text(
            "账号  ${status.user.ifBlank { "暂无" }}", Modifier.padding(top = 4.dp),
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = ip.isNotBlank(), onClickLabel = "复制本机虚拟 IP") {
                    context.copyText("本机虚拟 IP", ip)
                }.heightIn(min = 50.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (ip.isBlank()) {
                Text(
                    if (status.state == "stopped") "连接后显示虚拟 IP 和域名" else "等待获取虚拟 IP",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                )
            } else {
                Text(
                    ip, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 27.sp),
                )
                Icon(Icons.Rounded.ContentCopy, null, Modifier.size(20.dp), tint = colors.primary)
            }
        }
        if (dns.isNotBlank()) {
            Text(dns, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
