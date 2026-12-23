package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Фиксированная высота блока статуса. Раньше высота менялась (подзаголовок то появлялся, то исчезал,
 * плюс таймер), из-за чего центрированная по вертикали кнопка «дёргалась» при подключении. Теперь
 * блок занимает постоянную высоту, поэтому кнопка стоит на месте при любой смене состояния.
 */
private val STATUS_BLOCK_HEIGHT = 112.dp

/**
 * Текстовый блок под центральной кнопкой: крупный статус и подзаголовок/таймер подключения.
 */
@Composable
internal fun NeonStatusText(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    connectedSinceEpochMs: Long = 0L
) {
    var elapsed by remember(connectedSinceEpochMs) { mutableStateOf("") }
    LaunchedEffect(connectedSinceEpochMs, subtitle) {
        if (subtitle != null || connectedSinceEpochMs <= 0L) {
            elapsed = ""
            return@LaunchedEffect
        }
        while (true) {
            val ms = kotlin.time.Clock.System.now().toEpochMilliseconds() - connectedSinceEpochMs
            elapsed = formatElapsed(ms.coerceAtLeast(0L))
            delay(1_000L)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth().height(STATUS_BLOCK_HEIGHT).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            text = title,
            color = NeonPalette.TextPrimary,
            fontSize = 25.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
        val secondary = subtitle ?: elapsed.takeIf { it.isNotBlank() }
        if (secondary != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = secondary,
                color = NeonPalette.TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    fun pad(v: Long) = v.toString().padStart(2, '0')
    return "${pad(hours)}:${pad(minutes)}:${pad(seconds)}"
}
