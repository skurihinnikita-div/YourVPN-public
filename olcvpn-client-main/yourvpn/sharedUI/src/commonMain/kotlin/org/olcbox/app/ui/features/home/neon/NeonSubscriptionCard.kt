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
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.WorkspacePremium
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

/** Состояние карточки подписки (собирается из реальных данных подписки). */
internal sealed interface NeonSubscriptionUiState {
    /** Данные ещё загружаются — показываем аккуратный индикатор, а не «активна». */
    object Loading : NeonSubscriptionUiState
    data class Active(val untilText: String) : NeonSubscriptionUiState
    data class ExpiringSoon(val untilText: String) : NeonSubscriptionUiState
    object Expired : NeonSubscriptionUiState
    object Absent : NeonSubscriptionUiState
}

/**
 * Карточка подписки внизу экрана: иконка короны, заголовок, срок и стрелка вправо.
 * Заголовок подзаголовок формируются снаружи (локализованные строки), состояние влияет только
 * на акцент и индикатор загрузки.
 */
@Composable
internal fun NeonSubscriptionCard(
    state: NeonSubscriptionUiState,
    title: String,
    subtitle: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(28.dp)
    val accent = when (state) {
        is NeonSubscriptionUiState.Active -> NeonPalette.Accent
        is NeonSubscriptionUiState.ExpiringSoon -> NeonPalette.AccentBright
        is NeonSubscriptionUiState.Expired -> NeonPalette.Danger
        NeonSubscriptionUiState.Absent -> NeonPalette.AccentLight
        NeonSubscriptionUiState.Loading -> NeonPalette.AccentLight
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 106.dp)
            .background(NeonPalette.Surface, shape)
            .border(1.dp, NeonPalette.Outline, shape)
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (state is NeonSubscriptionUiState.Loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = accent,
                    strokeWidth = 2.5.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = NeonPalette.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = NeonPalette.TextMuted,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.ArrowForward,
                contentDescription = null,
                tint = NeonPalette.AccentLight,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
