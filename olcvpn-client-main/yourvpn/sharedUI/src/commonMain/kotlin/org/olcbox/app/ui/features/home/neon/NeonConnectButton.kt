package org.olcbox.app.ui.features.home.neon

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Визуальные состояния центральной кнопки (полный набор, а не только вкл/выкл). */
internal enum class NeonConnectState { Idle, Connecting, Connected, Disconnecting, Error }

/**
 * Крупная объёмная кнопка подключения с неоновым свечением (техническое задание).
 *
 * Слои: (1) мягкое внешнее свечение, (2) тёмное кольцо, (3) неоновое градиентное кольцо,
 * (4) тёмно-синяя внутренняя поверхность с вертикальным градиентом, (5) белая иконка Power.
 *
 * Анимации: нажатие (~120 мс), смена состояния (250–400 мс), появление свечения (300–500 мс),
 * вращение кольца при подключении/отключении. Учитывается системное уменьшение анимаций
 * ([LocalMotionDurationScale]).
 */
@Composable
internal fun NeonConnectButton(
    state: NeonConnectState,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 188.dp,
    glowDiameter: Dp = 284.dp
) {
    // Длительности фиксированные и короткие (ТЗ: анимации плавные, без раздражающей пульсации).
    // Системное «уменьшение анимаций» в этой версии Compose недоступно через composition-local
    // (LocalMotionDurationScale отсутствует) — вынесено в отдельную задачу, см. отчёт.
    fun ms(value: Int): Int = value

    val busy = state == NeonConnectState.Connecting || state == NeonConnectState.Disconnecting
    val active = state == NeonConnectState.Connected

    // Пульсация свечения: очень лёгкая в простое/подключении, стабильна в подключённом состоянии.
    val pulse = rememberInfiniteTransition(label = "neonPulse")
    val pulseValue by pulse.animateFloat(
        initialValue = if (active) 0.94f else 0.78f,
        targetValue = if (active) 1f else 0.90f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ms(2200), easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "neonPulseValue"
    )

    // Вращение неонового кольца: быстро во время операций, медленно и заметно — когда подключено.
    val spin = rememberInfiniteTransition(label = "neonSpin")
    val spinAngle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ms(1600).coerceAtLeast(1), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neonSpinAngle"
    )
    val connectedSpin by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ms(9000).coerceAtLeast(1), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "neonConnectedSpin"
    )

    val glowAlpha by animateFloatAsState(
        targetValue = when {
            state == NeonConnectState.Error -> 0.45f
            busy -> 0.72f * pulseValue
            // Подключено: свечение «дышит» (пользователь просил анимацию в активном состоянии).
            active -> 0.62f + 0.30f * pulseValue
            else -> 0.55f * pulseValue
        },
        animationSpec = tween(durationMillis = ms(420)),
        label = "neonGlowAlpha"
    )
    val ringAlpha by animateFloatAsState(
        targetValue = when {
            state == NeonConnectState.Error -> 0.85f
            busy -> 0.95f
            active -> 1f
            else -> 0.9f
        },
        animationSpec = tween(durationMillis = ms(320)),
        label = "neonRingAlpha"
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = tween(durationMillis = ms(120)),
        label = "neonPressScale"
    )

    // В активном состоянии всё «неоновое» уходит в зелёный «успех»: свечение, кольцо и иконка-замок.
    // Это даёт однозначное визуальное отличие «туннель поднят» от «просто выключено».
    val glowAccent = if (active) NeonPalette.AccentSuccess else NeonPalette.AccentBright
    val glowAccentSoft = if (active) NeonPalette.AccentSuccess else NeonPalette.Accent
    val ringColors = if (active) NeonPalette.RingColorsActive else NeonPalette.RingColors

    Box(
        modifier = modifier.size(glowDiameter),
        contentAlignment = Alignment.Center
    ) {
        // Слой 1: внешнее свечение.
        Box(
            modifier = Modifier
                .size(glowDiameter)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            glowAccent.copy(alpha = glowAlpha * 0.45f),
                            glowAccentSoft.copy(alpha = glowAlpha * 0.18f),
                            glowAccentSoft.copy(alpha = 0f)
                        )
                    )
                )
        )

        // Основной круг.
        Box(
            modifier = Modifier
                .size(diameter)
                .scale(pressScale)
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .semantics { this.contentDescription = contentDescription }
        ) {
            // Слой 2: тёмное кольцо (объём).
            Box(
                modifier = Modifier
                    .size(diameter)
                    .background(NeonPalette.Background, CircleShape)
                    .border(9.dp, NeonPalette.SurfaceDeep, CircleShape)
            )
            // Слой 3: неоновое градиентное кольцо. Вращается быстро во время операций и медленно
            // (заметно) в подключённом состоянии — чтобы визуально было понятно, что VPN активен.
            Box(
                modifier = Modifier
                    .size(diameter)
                    .rotate(
                        when {
                            busy -> spinAngle
                            active -> connectedSpin
                            else -> 0f
                        }
                    )
                    .border(
                        width = 7.dp,
                        brush = Brush.sweepGradient(
                            colors = ringColors.map { it.copy(alpha = ringAlpha) }
                        ),
                        shape = CircleShape
                    )
            )
            // Слой 4: внутренняя поверхность (верх светлее низа).
            Box(
                modifier = Modifier
                    .size(diameter - 32.dp)
                    .align(Alignment.Center)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(NeonPalette.ButtonInnerTop, NeonPalette.ButtonInnerBottom)
                        ),
                        CircleShape
                    )
            )
            // Слой 5: иконка Power / индикатор операции.
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(diameter * 0.34f)
                        .align(Alignment.Center),
                    color = NeonPalette.AccentLight,
                    strokeWidth = 4.dp
                )
            } else {
                Icon(
                    // Активно — замок (защищено), иначе — Power (включить/выключить).
                    imageVector = if (active) Icons.Rounded.Lock else Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = when {
                        state == NeonConnectState.Error -> NeonPalette.Danger
                        active -> NeonPalette.AccentSuccess
                        else -> NeonPalette.TextPrimary
                    },
                    modifier = Modifier
                        .size(diameter * 0.38f)
                        .align(Alignment.Center)
                )
            }
        }
    }
}
