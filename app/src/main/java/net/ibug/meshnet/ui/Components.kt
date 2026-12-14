package net.ibug.meshnet.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.ibug.meshnet.R

internal fun Context.copyText(label: String, text: String) {
    if (text.isBlank()) return
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13 起系统自带剪贴板浮层。
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "已复制$label", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun PageBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 6.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack == null) {
            Image(
                painterResource(R.drawable.ic_notification), null,
                Modifier.padding(start = 12.dp, end = 10.dp).size(32.dp)
                    .background(colorResource(R.color.mesh_blue), RoundedCornerShape(9.dp)).padding(3.dp),
            )
        } else {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
        }
        Text(
            title, Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            letterSpacing = if (onBack == null) (-0.6).sp else 0.sp,
        )
        actions()
    }
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(content = content)
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
    )
}

@Composable
internal fun InfoRow(label: String, value: String?, copyable: Boolean = false, divider: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val canCopy = copyable && !value.isNullOrBlank()
    if (divider) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    Row(
        Modifier.fillMaxWidth()
            .then(if (canCopy) Modifier.clickable(onClickLabel = "复制$label") {
                context.copyText(label, value.orEmpty())
            } else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(
            value?.takeIf { it.isNotBlank() } ?: "暂无",
            Modifier.weight(1f), textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (canCopy) FontFamily.Monospace else FontFamily.Default,
            color = if (value.isNullOrBlank()) colors.onSurfaceVariant else colors.onSurface,
        )
        if (canCopy) Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp), tint = colors.primary)
    }
}

@Composable
internal fun EmptyState(icon: ImageVector, title: String, description: String? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        SectionTitle(title)
        if (description != null) {
            Text(
                description, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    loading: Boolean = false,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        } else {
            Icon(icon, null, Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
