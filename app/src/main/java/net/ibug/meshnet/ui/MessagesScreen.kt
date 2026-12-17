package net.ibug.meshnet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import net.ibug.meshnet.core.Message
import net.ibug.meshnet.ui.MainViewModel.MessagesUi
import java.time.Instant
import java.time.ZoneId
import java.time.Year
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortTime = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
private val fullTime = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)

private fun messageTime(millis: Long): String {
    val local = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return local.format(if (local.year == Year.now(local.zone).value) shortTime else fullTime)
}

@Composable
internal fun MessagesScreen(ui: MessagesUi, onBack: () -> Unit, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        PageBar("消息中心", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                ui.error != null -> item {
                    Panel {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(ui.error, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                }
                ui.loading || !ui.loaded -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                ui.messages.isEmpty() -> item {
                    Panel { EmptyState(Icons.Outlined.Notifications, "暂无消息") }
                }
                else -> items(ui.messages, key = { it.id }) { MessageCard(it) }
            }
        }
    }
}

@Composable
private fun MessageCard(message: Message) {
    val colors = MaterialTheme.colorScheme
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    message.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (message.isPopup) {
                    Text(
                        "公告", Modifier.background(colors.primaryContainer, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, color = colors.primary,
                    )
                }
                if (!message.read) {
                    Text("未读", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                }
            }
            MessageBody(message)
        }
    }
}

@Composable
private fun MessageBody(message: Message) {
    message.time?.let {
        Text(messageTime(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SelectionContainer {
        Text(message.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun AnnouncementDialog(message: Message, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    message.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                MessageBody(message)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("知道了") } },
    )
}
