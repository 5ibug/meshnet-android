package net.ibug.meshnet.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.ibug.meshnet.core.Links
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.core.MeshStatus.Connection
import net.ibug.meshnet.core.PingResult
import net.ibug.meshnet.ui.MainViewModel.LinksUi
import net.ibug.meshnet.ui.MainViewModel.PingUi
import java.util.Locale

internal fun Double.msText(): String = String.format(Locale.ROOT, "%.1f ms", this)

internal fun Double.lossText(): String =
    String.format(Locale.ROOT, "%.1f", this).removeSuffix(".0") + "%"

internal val PingUi.failure: String?
    get() = error ?: result?.error?.takeIf { it.isNotBlank() }

internal val PingResult.connection: Connection
    get() = when (path) {
        "direct" -> if (lan) Connection.LAN_DIRECT else Connection.DIRECT
        "relay" -> Connection.RELAY
        else -> Connection.OFFLINE
    }

@Composable
internal fun ConnectionLabel(connection: Connection, relay: String) {
    val colors = MaterialTheme.colorScheme
    val color = when (connection) {
        Connection.LAN_DIRECT, Connection.DIRECT -> colors.secondary
        Connection.RELAY -> colors.tertiary
        Connection.IDLE, Connection.OFFLINE -> colors.onSurfaceVariant
    }
    val name = if (connection == Connection.RELAY && relay.isNotBlank()) "中继 · $relay" else connection.label
    Text(name, style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun PingSummary(ping: PingUi) {
    val colors = MaterialTheme.colorScheme
    val result = ping.result
    val failure = ping.failure
    val style = MaterialTheme.typography.bodySmall
    when {
        ping.running -> Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CircularProgressIndicator(Modifier.size(14.dp), color = colors.tertiary, strokeWidth = 2.dp)
            Text("检测中", style = style, color = colors.tertiary)
        }
        failure != null -> Text(failure, style = style, color = colors.error)
        result != null -> {
            val latency = result.avgMs?.let { "测得 ${it.msText()}" } ?: "未收到响应"
            Text("$latency · 丢包 ${result.lossPct.lossText()}", style = style, color = colors.onSurfaceVariant)
        }
        else -> Text("尚未检测", style = style, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun LatencyScreen(
    status: MeshStatus,
    pings: Map<String, PingUi>,
    pingAllRunning: Boolean,
    linksUi: LinksUi,
    onBack: () -> Unit,
    onPing: (String) -> Unit,
    onPingAll: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val connected = status.state == "running"
    val online = remember(status.peers) { status.peers.filter { it.online } }
    val links = linksUi.links
    val selfIp = status.self?.ip.orEmpty()
    val between = remember(links, selfIp) { links?.between(selfIp).orEmpty() }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    Column {
        PageBar("延迟检测", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionTitle("本机到其他设备", Modifier.weight(1f))
                    FilledTonalButton(
                        onClick = onPingAll,
                        enabled = connected && online.any { it.ip.isNotBlank() } &&
                            !pingAllRunning && pings.values.none { it.running },
                    ) {
                        if (pingAllRunning) {
                            CircularProgressIndicator(Modifier.size(16.dp), color = colors.tertiary, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (pingAllRunning) "检测中" else "全部检测")
                    }
                }
            }
            if (!connected || online.isEmpty()) {
                item {
                    Panel {
                        EmptyState(Icons.Outlined.Devices, if (!connected) "连接后才能检测" else "暂无在线设备")
                    }
                }
            }
            items(online, key = { it.displayId }) { peer ->
                val ping = pings[peer.ip] ?: PingUi()
                Panel {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SectionTitle(peer.name.ifBlank { "未命名设备" })
                            Text(
                                peer.ip.ifBlank { "暂无 IP" }, style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace, color = colors.onSurfaceVariant,
                            )
                            PingSummary(ping)
                        }
                        TextButton(
                            onClick = { onPing(peer.ip) },
                            enabled = connected && peer.ip.isNotBlank() && !ping.running && !pingAllRunning,
                        ) { Text("检测") }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle("其他设备之间", Modifier.weight(1f))
                    IconButton(onClick = onRefresh, enabled = !linksUi.loading) {
                        if (linksUi.loading) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, "刷新", tint = colors.primary)
                        }
                    }
                }
            }
            if (linksUi.error != null) {
                item {
                    Panel {
                        Text(linksUi.error, Modifier.padding(16.dp), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (links != null && between.isEmpty() && !linksUi.loading && linksUi.error == null) {
                item { Panel { EmptyState(Icons.Outlined.Devices, "暂无其他设备上报的连接") } }
            }
            if (links != null) {
                items(between) { link -> LinkCard(links, link, now) }
            }
        }
    }
}

@Composable
private fun LinkCard(links: Links, link: Links.Link, now: Long) {
    fun name(id: String) = links.device(id)?.name.orEmpty().ifBlank { id.take(8) }
    val connection = when {
        link.idle -> Connection.IDLE
        !link.direct -> Connection.RELAY
        link.lan -> Connection.LAN_DIRECT
        else -> Connection.DIRECT
    }
    val metrics = listOfNotNull(
        link.latencyMs?.takeIf { it.isFinite() && it >= 0 }?.let {
            if (link.idle) "上次延迟 ${it.msText()}" else "延迟 ${it.msText()}"
        },
        link.lossPct?.takeIf { it.isFinite() && it >= 0 }?.let { "丢包 ${it.lossText()}" },
    )
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("${name(link.from)} → ${name(link.to)}")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ConnectionLabel(connection, link.relay)
                if (metrics.isNotEmpty()) Text(metrics.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            }
            link.updated?.let {
                Text(
                    "${relativeTime(now - it)}上报", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun relativeTime(elapsed: Long): String {
    val minutes = elapsed / 60_000
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        minutes < 1440 -> "${minutes / 60} 小时前"
        else -> "${minutes / 1440} 天前"
    }
}
