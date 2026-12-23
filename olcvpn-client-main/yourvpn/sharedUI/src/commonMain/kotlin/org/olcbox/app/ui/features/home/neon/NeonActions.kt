package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Две одинаковые по размеру кнопки дополнительных действий: «Обновить серверы» и «Автовыбор».
 * Обе используют существующие колбэки приложения; во время выполнения показывают индикатор и
 * игнорируют повторные нажатия.
 */
@Composable
internal fun NeonActions(
    refreshLabel: String,
    autoLabel: String,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onAuto: () -> Unit,
    autoRunning: Boolean,
    modifier: Modifier = Modifier,
    autoEnabled: Boolean = true
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        NeonActionCard(
            label = refreshLabel,
            icon = Icons.Outlined.Sync,
            iconTint = NeonPalette.AccentLight,
            running = refreshing,
            enabled = !refreshing && !autoRunning,
            onClick = onRefresh,
            modifier = Modifier.weight(1f)
        )
        NeonActionCard(
            label = autoLabel,
            icon = Icons.Rounded.Bolt,
            iconTint = NeonPalette.AccentBright,
            running = autoRunning,
            enabled = autoEnabled && !refreshing && !autoRunning,
            onClick = onAuto,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun NeonActionCard(
    label: String,
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    running: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .height(78.dp)
            .background(NeonPalette.Surface, shape)
            .border(1.dp, NeonPalette.Outline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = iconTint,
                    strokeWidth = 2.5.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint.copy(alpha = if (enabled) 1f else 0.45f),
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                color = NeonPalette.TextMuted,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}
