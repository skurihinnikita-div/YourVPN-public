package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.olcbox.app.ui.theme.emojiFontFamily

/**
 * Строка компактного выбора сервера для простого режима: флаг, название, протокол, пинг и признак
 * «текущий». Намеренно лёгкая и без управления (папки/удаление/мультивыбор) — быстрая смена сервера.
 */
internal data class NeonServerRow(
    val id: String,
    val flag: String,
    val name: String,
    val protocol: String,
    val pingMs: Int?,
    val isCurrent: Boolean
)

/**
 * Компактный пикер серверов (в шторке простого режима). Тап по строке — выбор сервера (снаружи это
 * приводит к переподключению, если туннель активен). Сверху — «Проверить пинг» и закрытие, снизу —
 * «Добавить подписку». Это заменяет прежний тяжёлый список, который путал быструю смену сервера.
 */
@Composable
internal fun NeonServerPicker(
    rows: List<NeonServerRow>,
    pingRunning: Boolean,
    pingLabel: String,
    pingingLabel: String,
    addSubscriptionLabel: String,
    onSelect: (String) -> Unit,
    onPingAll: () -> Unit,
    onAddSubscription: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "picker-header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clickable(enabled = !pingRunning, onClick = onPingAll)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pingRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = NeonPalette.AccentLight,
                            strokeWidth = 2.dp
                        )
                        Text(pingingLabel, color = NeonPalette.TextMuted, fontSize = 14.sp)
                    } else {
                        Text(
                            text = pingLabel,
                            color = NeonPalette.AccentLight,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier.size(40.dp).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = NeonPalette.TextMuted,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        items(rows, key = { it.id }) { row ->
            NeonServerPickerRow(row = row, onClick = { onSelect(row.id) })
        }

        item(key = "picker-add") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(onClick = onAddSubscription)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = "＋", color = NeonPalette.AccentLight, fontSize = 22.sp)
                Text(
                    text = addSubscriptionLabel,
                    color = NeonPalette.AccentLight,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun NeonServerPickerRow(row: NeonServerRow, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (row.isCurrent) NeonPalette.SurfaceDeep else NeonPalette.Surface, shape)
            .border(
                width = 1.dp,
                color = if (row.isCurrent) NeonPalette.Accent.copy(alpha = 0.6f) else NeonPalette.Outline,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (row.flag.isNotBlank()) {
            Text(text = row.flag, fontSize = 24.sp, fontFamily = emojiFontFamily())
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                color = NeonPalette.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (row.protocol.isNotBlank()) {
                Text(
                    text = row.protocol,
                    color = NeonPalette.TextMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = row.pingMs?.let { "$it ms" } ?: "— ms",
            color = pingColor(row.pingMs),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        if (row.isCurrent) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = NeonPalette.AccentSuccess,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun pingColor(ms: Int?): Color = when {
    ms == null -> NeonPalette.TextMuted
    ms < 80 -> NeonPalette.PingFast
    ms < 150 -> NeonPalette.PingMedium
    else -> NeonPalette.PingSlow
}
