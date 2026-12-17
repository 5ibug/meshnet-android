package net.ibug.meshnet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.ibug.meshnet.core.MeshStatus.Connection
import net.ibug.meshnet.core.MeshStatus.Peer
import net.ibug.meshnet.core.PingResult
import net.ibug.meshnet.ui.MainViewModel.PingUi
import java.util.Locale
import kotlin.math.roundToInt

private val Peer.latency: String?
    get() = latencyMs?.takeIf { it.isFinite() && it >= 0 }?.let {
        if (it < 1) "< 1 ms" else "${it.roundToInt()} ms"
    }

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var value = bytes.toDouble()
    for (unit in listOf("KB", "MB", "GB", "TB", "PB", "EB")) {
        value /= 1024
        if (value < 1024) return String.format(Locale.ROOT, "%.1f %s", value, unit)
    }
    return "$bytes B"
}

@Composable
private fun DeviceIcon(peer: Peer) {
    val colors = MaterialTheme.colorScheme
    val icon = when (peer.os) {
        "ios" -> Icons.Outlined.PhoneIphone
        "android" -> Icons.Outlined.PhoneAndroid
        "linux" -> Icons.Outlined.Storage
        "fnos" -> Icons.Outlined.Dns // NAS
        "darwin" -> Icons.Outlined.LaptopMac
        "windows" -> Icons.Outlined.DesktopWindows
        else -> Icons.Outlined.Devices
    }
    Icon(
        icon, null, tint = if (peer.online) colors.primary else colors.onSurfaceVariant,
        modifier = Modifier.size(40.dp)
            .background(if (peer.online) colors.primaryContainer else colors.background, RoundedCornerShape(12.dp))
            .padding(9.dp),
    )
}

@Composable
private fun PathBadge(peer: Peer, connected: Boolean) {
    val colors = MaterialTheme.colorScheme
    // VPN 断开后网络地图可能仍保留上次路径，不把它当作当前的连接方式。
    val path = if (!connected && peer.online) null else peer.connection
    val (ink, background) = when (path) {
        Connection.LAN_DIRECT, Connection.DIRECT -> colors.secondary to colors.secondaryContainer
        Connection.RELAY -> colors.tertiary to colors.tertiaryContainer
        else -> colors.onSurfaceVariant to colors.background
    }
    Row(
        Modifier.background(background, CircleShape).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).background(ink, CircleShape))
        Text(path?.label ?: "在线", color = ink, style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun PeerRow(peer: Peer, connected: Boolean, ping: PingUi?) {
    val colors = MaterialTheme.colorScheme
    val note = when {
        !connected || peer.connection == Connection.OFFLINE -> null
        peer.connection == Connection.IDLE -> peer.idleSubtitle
        else -> peer.latency
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp)) {
        val narrow = maxWidth < 60.dp + with(LocalDensity.current) { 224.sp.toDp() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceIcon(peer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    peer.name.ifBlank { "未命名设备" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (peer.online) colors.onSurface else colors.onSurfaceVariant,
                )
                Text(
                    "${peer.osName.ifBlank { "未知系统" }}  ·  ${peer.ip.ifBlank { "暂无 IP" }}",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
                if (narrow) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        PathBadge(peer, connected)
                        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (peer.online && ping != null) PingSummary(ping)
            }
            if (!narrow) {
                Spacer(Modifier.width(6.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PathBadge(peer, connected)
                    if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PeerScreen(
    peer: Peer?, connected: Boolean, ping: PingUi?, onPing: (String) -> Unit, onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column {
        PageBar("设备详情", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            if (peer == null) {
                Panel { EmptyState(Icons.Outlined.Devices, "设备已不在列表中") }
                return@Column
            }
            Panel {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DeviceIcon(peer)
                    Column(Modifier.weight(1f)) {
                        Text(peer.name.ifBlank { "未命名设备" }, style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold)
                        Text(peer.osName.ifBlank { "未知系统" }, color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                InfoRow("虚拟 IP", peer.ip, copyable = true)
                InfoRow("域名", peer.dnsName, copyable = true)
            }
            SectionTitle("连接信息", Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp))
            Panel {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("连接方式", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Column(horizontalAlignment = Alignment.End) {
                        PathBadge(peer, connected)
                        val idleNote = peer.idleSubtitle.takeIf { connected && peer.connection == Connection.IDLE }
                        if (idleNote != null) {
                            Text(idleNote, Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
                val active = connected && peer.connection != Connection.OFFLINE
                InfoRow("直连地址", peer.addr.takeIf { active })
                // 没直连过的空闲没有延迟可言
                InfoRow("延迟", peer.latency.takeIf { active && !(peer.connection == Connection.IDLE && peer.path != "direct") })
                InfoRow("丢包率", peer.lossPct?.takeIf { active && it.isFinite() && it >= 0 }?.let {
                    String.format(Locale.ROOT, "%.1f%%", it)
                })
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                PingDetails(ping, enabled = connected && peer.online && peer.ip.isNotBlank()) { onPing(peer.ip) }
            }
            SectionTitle("传输流量", Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp))
            Panel {
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp)) {
                    Traffic("接收", peer.rxBytes, Modifier.weight(1f))
                    VerticalDivider(Modifier.height(46.dp))
                    Traffic("发送", peer.txBytes, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PingDetails(ping: PingUi?, enabled: Boolean, onPing: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val running = ping?.running == true
    val failure = ping?.failure
    val result = ping?.result
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (result == null) "延迟检测" else "上次检测",
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            )
            FilledTonalButton(onClick = onPing, enabled = enabled && !running) {
                if (running) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = colors.tertiary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (running) "检测中" else "测延迟")
            }
        }
        if (failure != null && !running) {
            Text(failure, Modifier.padding(vertical = 8.dp), color = colors.error, style = MaterialTheme.typography.bodyMedium)
        } else if (result != null && result.error.isBlank()) {
            FlowRow(
                Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    result.avgMs?.let { "平均 ${it.msText()}" } ?: "未收到响应",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                ConnectionLabel(result.connection, result.relay)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                result.minMs?.let { Text("最小 ${it.msText()}", style = MaterialTheme.typography.bodySmall) }
                result.maxMs?.let { Text("最大 ${it.msText()}", style = MaterialTheme.typography.bodySmall) }
                Text("丢包率 ${result.lossPct.lossText()}", style = MaterialTheme.typography.bodySmall)
            }
            if (result.rtts.isNotEmpty()) PacketTimes(result)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PacketTimes(result: PingResult) {
    val colors = MaterialTheme.colorScheme
    Text(
        "逐包延迟（ms） · 收到 ${result.recv}/${result.sent} 个包",
        Modifier.padding(top = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        result.rtts.forEach { rtt ->
            val timeout = rtt < 0
            Column(
                Modifier.widthIn(min = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(10.dp).background(if (timeout) colors.error else colors.primary, RoundedCornerShape(3.dp)))
                Text(
                    if (timeout) "超时" else String.format(Locale.ROOT, "%.1f", rtt),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (timeout) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Traffic(label: String, bytes: Long, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatBytes(bytes), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
    }
}
