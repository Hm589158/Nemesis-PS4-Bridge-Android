package com.nemesisbridge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.nemesisbridge.common.CheckResult
import com.nemesisbridge.common.CheckStatus

/** Scrollable screen body, centered and width-limited on tablets. */
@Composable
fun ScreenColumn(padding: PaddingValues, content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().padding(padding), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun SectionCard(title: String?, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = container),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
fun statusColor(status: CheckStatus): Color {
    val c = LocalStatusColors.current
    return when (status) {
        CheckStatus.PASS -> c.pass
        CheckStatus.WARN -> c.warn
        CheckStatus.FAIL -> c.fail
        CheckStatus.INFO -> c.info
    }
}

fun statusIcon(status: CheckStatus): ImageVector = when (status) {
    CheckStatus.PASS -> Icons.Filled.CheckCircle
    CheckStatus.WARN -> Icons.Filled.Warning
    CheckStatus.FAIL -> Icons.Outlined.Clear
    CheckStatus.INFO -> Icons.Filled.Info
}

@Composable
fun CheckRow(check: CheckResult) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(statusIcon(check.status), contentDescription = check.status.name, tint = statusColor(check.status), modifier = Modifier.padding(top = 2.dp).size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(checkTitle(check), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            // Engine details are technical English: let the paragraph take its direction from its content.
            Text(check.detail, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CheckList(checks: List<CheckResult>) {
    checks.forEachIndexed { i, c ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        CheckRow(c)
    }
}

@Composable
fun KeyValue(key: String, value: String, mono: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.4f))
        Text(
            value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f),
            fontFamily = if (mono) FontFamily.Monospace else null,
        )
    }
}

@Composable
fun StatusPill(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.16f), contentColor = color, shape = RoundedCornerShape(50)) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
fun Notice(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, icon: ImageVector = Icons.Filled.Info) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
    }
}

@Composable
fun EmptyState(text: String) {
    SectionCard(null) {
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(8.dp))
    }
}

fun formatBytes(n: Long): String = when {
    n >= 1024 * 1024 -> "%.2f MB".format(n / (1024.0 * 1024.0))
    n >= 1024 -> "%.1f KB".format(n / 1024.0)
    else -> "$n B"
}

fun List<CheckResult>.counts(): Triple<Int, Int, Int> =
    Triple(count { it.status == CheckStatus.PASS }, count { it.status == CheckStatus.WARN }, count { it.status == CheckStatus.FAIL })
