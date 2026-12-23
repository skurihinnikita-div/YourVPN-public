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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.olcbox.app.ui.theme.emojiFontFamily

/**
 * Карточка выбранного VPN-сервера: флаг, название, протокол · пинг, стрелка вниз.
 * Тап открывает существующий выбор сервера (передаётся снаружи).
 */
@Composable
internal fun NeonServerCard(
    flagEmoji: String,
    serverName: String,
    protocolAndPing: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    /** Дополнительное описание выбранной локации (из подписки/панели), если есть. */
    description: String? = null,
    /** Идёт проверка пинга — вместо иконки измерения показываем спиннер. */
    pinging: Boolean = false,
    /** Быстрый перепинг текущего сервера (иконка рядом с «· N ms»); null — иконки нет. */
    onMeasurePing: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .background(NeonPalette.Surface, shape)
            .border(1.dp, NeonPalette.Outline, shape)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (flagEmoji.isNotBlank()) {
            Text(
                text = flagEmoji,
                fontSize = 30.sp,
                fontFamily = emojiFontFamily()
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = serverName,
                color = NeonPalette.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = protocolAndPing,
                color = NeonPalette.TextMuted,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    color = NeonPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        onMeasurePing?.let { measure ->
            // Быстрый перепинг текущего сервера: составная кликабельная зона внутри карточки
            // (перехватывает тап, чтобы он не открывал список).
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(enabled = !pinging, onClick = measure),
                contentAlignment = Alignment.Center
            ) {
                if (pinging) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = NeonPalette.AccentLight,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = NeonPalette.AccentLight,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = NeonPalette.AccentLight,
                modifier = Modifier.size(28.dp)
            )
        }    }
}
