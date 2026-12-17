package net.ibug.meshnet.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.ui.MainViewModel.Busy

@Composable
internal fun AccountScreen(
    status: MeshStatus,
    busy: Busy?,
    batteryUnrestricted: Boolean,
    onBack: () -> Unit,
    onRequestBattery: () -> Unit,
    onVpnSettings: () -> Unit,
    onMessages: () -> Unit,
    onLatency: () -> Unit,
    onFeedback: () -> Unit,
    onLogs: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var confirm by rememberSaveable { mutableStateOf(false) }
    Column {
        PageBar("账号与设置", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("登录信息", Modifier.padding(start = 4.dp, top = 4.dp, bottom = 10.dp))
            Panel {
                InfoRow("账号", status.user, divider = false)
                InfoRow("服务器", status.server)
                InfoRow("本机名称", status.self?.name)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    Icons.Outlined.Notifications, "消息中心",
                    value = "${status.unread} 条未读",
                    onClick = onMessages,
                )
            }
            SectionTitle("连接", Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp))
            Panel {
                SettingsRow(Icons.Outlined.Speed, "延迟检测", onClick = onLatency)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    Icons.Outlined.BatteryFull, "后台运行",
                    value = if (batteryUnrestricted) "已允许" else "未允许",
                    enabled = !batteryUnrestricted, onClick = onRequestBattery,
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    Icons.Outlined.VpnLock, "始终开启的 VPN",
                    subtitle = "在系统设置中开启，开机后自动连接", onClick = onVpnSettings,
                )
            }
            SectionTitle("应用", Modifier.padding(start = 4.dp, top = 24.dp, bottom = 10.dp))
            Panel {
                InfoRow("版本", status.version, divider = false)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(Icons.Outlined.Description, "查看日志", onClick = onLogs)
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(Icons.Outlined.Feedback, "问题反馈", onClick = onFeedback)
            }
            Spacer(Modifier.height(28.dp))
            FilledTonalButton(
                onClick = { confirm = true }, enabled = busy == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.errorContainer, contentColor = colors.error,
                ),
            ) {
                if (busy == Busy.LOGOUT) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.error)
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(20.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (busy == Busy.LOGOUT) "正在注销…" else "注销本设备", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (confirm) {
        ConfirmRemoval(
            title = "注销本设备？", message = "注销会断开连接，并将这台设备移出网络。再次使用时需要重新登录。",
            action = "注销本设备", onDismiss = { confirm = false }, onConfirm = onLogout,
        )
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = colors.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
        if (value != null) {
            Text(
                value, style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) colors.primary else colors.onSurfaceVariant,
            )
        } else {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun LogScreen(lines: List<String>, onBack: () -> Unit, onClear: () -> Unit) {
    val context = LocalContext.current
    val enabled = lines.isNotEmpty()
    var confirm by rememberSaveable { mutableStateOf(false) }
    Column {
        PageBar("应用日志", onBack) {
            IconButton(
                enabled = enabled, onClick = { context.copyText("全部日志", lines.joinToString("\n")) },
            ) { Icon(Icons.Rounded.ContentCopy, "复制全部") }
            IconButton(
                enabled = enabled, onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
                    }
                    context.startActivity(Intent.createChooser(share, "分享日志"))
                },
            ) { Icon(Icons.Outlined.Share, "分享日志") }
            IconButton(
                enabled = enabled, onClick = { confirm = true },
                colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Icon(Icons.Outlined.DeleteOutline, "清空日志") }
        }
        Panel(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 16.dp)) {
            if (enabled) {
                SelectionContainer {
                    LazyColumn(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(lines) { line ->
                            Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
                        }
                    }
                }
            } else {
                EmptyState(Icons.Outlined.Description, "暂无日志")
            }
        }
    }
    if (confirm) {
        ConfirmRemoval(
            title = "清空日志？", message = "当前记录的应用日志将被删除。", action = "清空",
            onDismiss = { confirm = false }, onConfirm = onClear,
        )
    }
}

@Composable
private fun ConfirmRemoval(
    title: String, message: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(action, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
