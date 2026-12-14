package net.ibug.meshnet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.ibug.meshnet.R
import net.ibug.meshnet.core.MeshStatus
import net.ibug.meshnet.ui.MainViewModel.Busy

@Composable
internal fun LoginFlow(status: MeshStatus, busy: Busy?, onLogin: (String) -> Unit, onReopen: () -> Unit) {
    var server by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 取消只收起当前授权页。核心仍在轮询，重新进入时复用这个授权码。
    var dismissed by rememberSaveable(status.state, status.authCode) { mutableStateOf(false) }
    val pending = status.state == "logging_in"
    val waiting = pending && !dismissed
    BackHandler(enabled = waiting) { dismissed = true }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (waiting) {
            Authorization(status, busy == null, onReopen, onCancel = { dismissed = true })
        } else {
            Image(
                painterResource(R.drawable.mesh_network), contentDescription = null,
                Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(720f / 552f),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "MeshNet", Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                fontSize = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp,
            )
            Spacer(Modifier.height(8.dp))
            Text("把你的设备连成一个私有网络", color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(36.dp))
            if (pending) {
                Text(
                    "授权仍在等待批准，点“登录”继续。", color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
            } else {
                Panel {
                    Row(
                        Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "已展开" else "已收起" }
                            .clickable(enabled = busy == null) {
                                focus.clearFocus()
                                expanded = !expanded
                            }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.Storage, null, tint = colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text("自定义服务器", style = MaterialTheme.typography.titleMedium)
                            if (!expanded && server.isNotBlank()) {
                                Text(
                                    server, style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null, tint = colors.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = expanded) {
                        OutlinedTextField(
                            value = server, onValueChange = { server = it },
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth(),
                            enabled = busy == null, singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            label = { Text("服务器地址") },
                            placeholder = { Text("https://mesh.5ibug.net") },
                            supportingText = { Text("留空使用已保存的地址或默认服务器") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        )
                    }
                }
            }
            if (status.error.isNotBlank()) {
                if (status.state == "needs_login") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp)
                            .background(colors.tertiaryContainer, RoundedCornerShape(20.dp)).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(20.dp), tint = colors.onTertiaryContainer)
                        Text(status.error, style = MaterialTheme.typography.bodyMedium, color = colors.onTertiaryContainer)
                    }
                } else {
                    Text(status.error, Modifier.padding(top = 12.dp), color = colors.error)
                }
            }
            Spacer(Modifier.height(16.dp))
            ActionButton(
                if (busy == Busy.LOGIN) "正在请求授权…" else "登录",
                Icons.Rounded.Language, enabled = busy == null, loading = busy == Busy.LOGIN,
            ) {
                focus.clearFocus()
                if (pending) {
                    dismissed = false
                    onReopen()
                } else {
                    onLogin(server.trim())
                }
            }
        }
    }
}

@Composable
private fun Authorization(status: MeshStatus, enabled: Boolean, onReopen: () -> Unit, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Icon(
        Icons.Rounded.PhonelinkLock, null,
        Modifier.size(72.dp).background(colors.primaryContainer, RoundedCornerShape(22.dp)).padding(16.dp),
        tint = colors.primary,
    )
    Spacer(Modifier.height(20.dp))
    Text("等待授权", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    Text("请在打开的网页上登录账号并批准这台设备。", color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    Spacer(Modifier.height(28.dp))
    Panel {
        Column(
            Modifier.fillMaxWidth().clickable(enabled = status.authCode.isNotBlank(), onClickLabel = "复制授权码") {
                context.copyText("授权码", status.authCode)
            }.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("授权码", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Row(
                Modifier.padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    status.authCode.ifBlank { "—" }, Modifier.weight(1f, fill = false),
                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                    color = colors.primary, maxLines = 1, letterSpacing = 1.sp,
                    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 36.sp),
                )
                Icon(Icons.Rounded.ContentCopy, null, Modifier.size(20.dp), tint = colors.primary)
            }
            HorizontalDivider()
            Row(
                Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("等待网页批准", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    ActionButton("重新打开授权页", Icons.AutoMirrored.Rounded.OpenInNew, enabled && status.authUrl.isNotBlank(),
        onClick = onReopen)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("取消") }
}
