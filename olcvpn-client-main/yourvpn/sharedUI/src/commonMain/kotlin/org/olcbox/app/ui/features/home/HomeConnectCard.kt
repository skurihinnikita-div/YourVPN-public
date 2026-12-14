package org.olcbox.app.ui.features.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.olcbox.app.ui.i18n.LocalStrings

/**
 * Главная карточка экрана Home: тариф подписки (VPN PRO / VPN STANDART), трафик и срок, а внизу —
 * одна широкая кнопка подключения («Подключиться»/«Отключить»), внутри которой справа выводятся
 * таймер соединения и пинг выбранного сервера.
 *
 * Слева — вертикальная колонка из трёх квадратных кнопок быстрых действий (только иконки):
 * 1. Обновить подписку (Sync, зелёный)
 * 2. Проверить пинг (Speed, синий)
 * 3. Автовыбор сервера (Bolt, жёлтый)
 */
@Composable
fun HomeConnectCard(
    modifier: Modifier = Modifier,
    isPro: Boolean,
    used: String?,
    expiry: String?,
    expired: Boolean,
    pingMs: Int?,
    isVpnConnected: Boolean,
    isVpnLoading: Boolean,
    connectedSinceEpochMs: Long,
    connectLabel: String,
    onConnectClick: () -> Unit,
    // Action button params
    hasSubscriptions: Boolean = false,
    onRefreshSubscriptions: () -> Unit = {},
    pingRunning: Boolean = false,
    canPing: Boolean = true,
    onPingClick: () -> Unit = {},
    canAutoConnect: Boolean = false,
    autoRunning: Boolean = false,
    onAutoClick: () -> Unit = {},
    showAutoButton: Boolean = true,
) {
    val s = LocalStrings.current
    val title = if (isPro) "VPN PRO" else "VPN STANDART"
    val statusText = if (expired) s.subscriptionStatusExpired else s.subscriptionStatusActive
    val statusColor = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
    val icon = if (isPro) Icons.Filled.WorkspacePremium else Icons.Outlined.Shield
    val iconTint = if (isPro) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val elapsedText = rememberElapsedText(isVpnConnected, connectedSinceEpochMs)

    // Лёгкая «дышащая» пульсация кнопки подключения, когда соединение активно.
    val pulseTransition = rememberInfiniteTransition(label = "connectPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "connectPulseAlpha"
    )
    val connectActive = isVpnConnected && !isVpnLoading
    val connectAlpha = if (connectActive) pulseAlpha else 1f
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .drawBehind {
                    // Вертикальный разделитель: высота по содержимому карточки.
                    val x = 64.dp.toPx() + 12.dp.toPx() / 2
                    drawLine(
                        color = dividerColor,
                        start = Offset(x, 6.dp.toPx()),
                        end = Offset(x, size.height - 6.dp.toPx()),
                        strokeWidth = 1.dp.toPx()
                    )
                },
            content = {
            // ── Левая колонка: три квадратные кнопки быстрых действий ──
            Column(
                modifier = Modifier.width(64.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ActionIconButtonSlot(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    icon = Icons.Outlined.Sync,
                    iconColor = Color(0xFF27E69B),
                    backgroundColor = Color(0xFF1A3A2A),
                    onClick = onRefreshSubscriptions,
                    enabled = hasSubscriptions,
                    tooltip = s.subscriptionRefreshButton,
                    isRunning = false
                )
                ActionIconButtonSlot(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    icon = Icons.Outlined.Speed,
                    iconColor = Color(0xFF38A9FF),
                    backgroundColor = Color(0xFF1A2A3A),
                    onClick = onPingClick,
                    enabled = canPing && !pingRunning,
                    tooltip = s.pingCheck,
                    isRunning = pingRunning
                )
                if (showAutoButton) {
                    ActionIconButtonSlot(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        icon = Icons.Rounded.Bolt,
                        iconColor = Color(0xFFFFC52F),
                        backgroundColor = Color(0xFF3A3A1A),
                        onClick = onAutoClick,
                        enabled = canAutoConnect && !autoRunning,
                        tooltip = s.autoSelectServerButton,
                        isRunning = autoRunning
                    )
                }
            }

            // ── Правая область: информация о подписке ──
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Название тарифа + плашка статуса подписки.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusColor.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = statusText,
                            color = statusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                // Трафик и срок действия.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InfoLine(label = s.trafficLabel, value = used ?: "—")
                    InfoLine(label = s.subscriptionExpiryLabel, value = expiry ?: "—")
                }

                // Единственный контрол подключения: широкая кнопка, внутри — надпись и информация (таймер, пинг).
                Button(
                    onClick = onConnectClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (connectActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (connectActive) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.primary
                    ),
                    border = if (connectActive) null
                    else BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .alpha(connectAlpha)
                ) {
                    if (isVpnLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = if (connectActive) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = connectLabel,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 18.sp,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = elapsedText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                maxLines = 1
                            )
                            if (pingMs != null) {
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "$pingMs ms",
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            }
        ) { measurables, constraints ->
            val actionColumnWidth = 64.dp.roundToPx()
            val columnSpacing = 12.dp.roundToPx()
            val rightColumnWidth =
                (constraints.maxWidth - actionColumnWidth - columnSpacing).coerceAtLeast(0)
            val rightColumn = measurables[1].measure(
                constraints.copy(
                    minWidth = 0,
                    maxWidth = rightColumnWidth
                )
            )
            val actionColumn = measurables[0].measure(
                Constraints.fixed(
                    width = actionColumnWidth,
                    height = rightColumn.height
                )
            )
            layout(constraints.maxWidth, rightColumn.height) {
                actionColumn.placeRelative(0, 0)
                rightColumn.placeRelative(actionColumn.width + columnSpacing, 0)
            }
        }
    }
}

@Composable
private fun ActionIconButtonSlot(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    backgroundColor: Color,
    onClick: () -> Unit,
    enabled: Boolean,
    tooltip: String,
    isRunning: Boolean,
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val buttonSize = minOf(maxWidth, maxHeight, 64.dp)
        ActionIconButton(
            modifier = Modifier.size(buttonSize),
            icon = icon,
            iconColor = iconColor,
            backgroundColor = backgroundColor,
            onClick = onClick,
            enabled = enabled,
            tooltip = tooltip,
            isRunning = isRunning
        )
    }
}

/** Квадратная кнопка быстрого действия: иконка и подпись для accessibility. */
@Composable
private fun ActionIconButton(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    backgroundColor: Color,
    onClick: () -> Unit,
    enabled: Boolean,
    tooltip: String,
    isRunning: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = tween(100),
        label = "actionScale"
    )

    val bgAlpha by animateFloatAsState(
        targetValue = if (isHovered) 1f else 0.9f,
        animationSpec = tween(150),
        label = "actionBgAlpha"
    )

    // Вращение иконки во время выполнения операции.
    val infiniteTransition = rememberInfiniteTransition(label = "actionRotation")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "actionRotationAngle"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(10.dp))
            .background(
                backgroundColor.copy(
                    alpha = if (enabled) bgAlpha else 0.4f
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tooltip,
            tint = iconColor.copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier
                .size(28.dp)
                .then(if (isRunning) Modifier.rotate(rotation) else Modifier)
        )
    }
}

/** Одна строка «метка … значение» (Трафик / Срок действия). */
@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

/** Живой таймер соединения в формате 00:00:00. */
@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
private fun rememberElapsedText(isConnected: Boolean, connectedSinceEpochMs: Long): String {
    var elapsed by remember { mutableStateOf(0L) }
    LaunchedEffect(isConnected, connectedSinceEpochMs) {
        if (isConnected && connectedSinceEpochMs > 0L) {
            while (true) {
                val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                elapsed = ((now - connectedSinceEpochMs) / 1000L).coerceAtLeast(0L)
                delay(1000)
            }
        } else {
            elapsed = 0L
        }
    }
    val hours = (elapsed / 3600).toString().padStart(2, '0')
    val minutes = ((elapsed % 3600) / 60).toString().padStart(2, '0')
    val seconds = (elapsed % 60).toString().padStart(2, '0')
    return "$hours:$minutes:$seconds"
}
