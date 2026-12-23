package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Неоновый главный экран (техническое задание): фон с дугами, верхняя панель, карточка сервера,
 * центральная кнопка подключения, статус, два дополнительных действия и карточка подписки.
 *
 * Компоновка адаптивная: на высоких экранах средний блок растягивается (кнопка — визуальный центр),
 * на низких — уменьшаются диаметр кнопки и отступы, а при совсем малой высоте включается прокрутка,
 * чтобы карточка подписки оставалась доступной.
 */
@Composable
internal fun NeonHomeContent(
    topBar: @Composable () -> Unit,
    flagEmoji: String,
    serverName: String,
    protocolAndPing: String,
    serverCardContentDescription: String,
    onPickServer: () -> Unit,
    connectState: NeonConnectState,
    connectEnabled: Boolean,
    connectContentDescription: String,
    onToggle: () -> Unit,
    statusTitle: String,
    statusSubtitle: String?,
    connectedSinceEpochMs: Long,
    refreshLabel: String,
    autoLabel: String,
    onRefresh: () -> Unit,
    refreshing: Boolean,
    onAuto: () -> Unit,
    autoRunning: Boolean,
    autoEnabled: Boolean,
    subscriptionState: NeonSubscriptionUiState,
    subscriptionTitle: String,
    subscriptionSubtitle: String,
    onSubscriptionClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Дополнительное описание выбранной локации (показывается в карточке сервера). */
    serverDescription: String? = null,
    /** Идёт проверка пинга — карточка сервера показывает спиннер на иконке измерения. */
    serverPinging: Boolean = false,
    /** Быстрый перепинг текущего сервера (иконка на карточке); null — без иконки. */
    onMeasurePing: (() -> Unit)? = null,
    /** Анимированный фон приложения (в упрощённом виде раньше использовался tech-фон). */
    background: (@Composable () -> Unit)? = null
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Сначала неоновая подложка (тёмный градиент + дуги), затем анимированный tech-фон ПОВЕРХ неё:
        // иначе непрозрачный градиент закрывал анимацию и её не было видно.
        NeonBackground()
        background?.invoke()

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val compact = maxHeight < 720.dp
            val veryCompact = maxHeight < 600.dp

            val buttonDiameter = when {
                veryCompact -> 150.dp
                compact -> 170.dp
                else -> 188.dp
            }
            val glowDiameter = buttonDiameter + 96.dp
            val horizontal = 22.dp
            val gapTop = if (veryCompact) 4.dp else if (compact) 10.dp else 18.dp
            val gapBeforeActions = if (veryCompact) 16.dp else 28.dp
            val gapActionsToSubscription = if (veryCompact) 12.dp else 18.dp

            if (veryCompact) {
                // Малая высота: без веса (иначе конфликт со scroll), прокрутка гарантирует
                // доступность карточки подписки.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    Column(modifier = Modifier.statusBarsPadding()) { topBar() }
                    Spacer(modifier = Modifier.height(gapTop))
                    NeonServerCard(
                        flagEmoji = flagEmoji,
                        serverName = serverName,
                        protocolAndPing = protocolAndPing,
                        contentDescription = serverCardContentDescription,
                        description = serverDescription,
                        pinging = serverPinging,
                        onMeasurePing = onMeasurePing,
                        onClick = onPickServer,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    Spacer(modifier = Modifier.height(gapBeforeActions))
                    NeonConnectButton(
                        state = connectState,
                        enabled = connectEnabled,
                        contentDescription = connectContentDescription,
                        onClick = onToggle,
                        diameter = buttonDiameter,
                        glowDiameter = glowDiameter,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    NeonStatusText(
                        title = statusTitle,
                        subtitle = statusSubtitle,
                        connectedSinceEpochMs = connectedSinceEpochMs
                    )
                    Spacer(modifier = Modifier.height(gapBeforeActions))
                    NeonActions(
                        refreshLabel = refreshLabel,
                        autoLabel = autoLabel,
                        onRefresh = onRefresh,
                        refreshing = refreshing,
                        onAuto = onAuto,
                        autoRunning = autoRunning,
                        autoEnabled = autoEnabled,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    Spacer(modifier = Modifier.height(gapActionsToSubscription))
                    NeonSubscriptionCard(
                        state = subscriptionState,
                        title = subscriptionTitle,
                        subtitle = subscriptionSubtitle,
                        contentDescription = subscriptionTitle,
                        onClick = onSubscriptionClick,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    Spacer(modifier = Modifier.navigationBarsPadding().height(14.dp))
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.statusBarsPadding()) { topBar() }
                    Spacer(modifier = Modifier.height(gapTop))
                    NeonServerCard(
                        flagEmoji = flagEmoji,
                        serverName = serverName,
                        protocolAndPing = protocolAndPing,
                        contentDescription = serverCardContentDescription,
                        description = serverDescription,
                        pinging = serverPinging,
                        onMeasurePing = onMeasurePing,
                        onClick = onPickServer,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    // Средний блок занимает свободное место и центрирует кнопку со статусом.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        NeonConnectButton(
                            state = connectState,
                            enabled = connectEnabled,
                            contentDescription = connectContentDescription,
                            onClick = onToggle,
                            diameter = buttonDiameter,
                            glowDiameter = glowDiameter
                        )
                        Spacer(modifier = Modifier.height(if (compact) 24.dp else 36.dp))
                        NeonStatusText(
                            title = statusTitle,
                            subtitle = statusSubtitle,
                            connectedSinceEpochMs = connectedSinceEpochMs
                        )
                    }
                    NeonActions(
                        refreshLabel = refreshLabel,
                        autoLabel = autoLabel,
                        onRefresh = onRefresh,
                        refreshing = refreshing,
                        onAuto = onAuto,
                        autoRunning = autoRunning,
                        autoEnabled = autoEnabled,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    Spacer(modifier = Modifier.height(gapActionsToSubscription))
                    NeonSubscriptionCard(
                        state = subscriptionState,
                        title = subscriptionTitle,
                        subtitle = subscriptionSubtitle,
                        contentDescription = subscriptionTitle,
                        onClick = onSubscriptionClick,
                        modifier = Modifier.padding(horizontal = horizontal)
                    )
                    Spacer(modifier = Modifier.navigationBarsPadding().height(if (veryCompact) 8.dp else 14.dp))
                }
            }
        }
    }
}
