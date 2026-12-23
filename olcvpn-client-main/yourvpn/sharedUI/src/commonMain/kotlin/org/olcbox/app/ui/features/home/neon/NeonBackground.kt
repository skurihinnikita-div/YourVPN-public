package org.olcbox.app.ui.features.home.neon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Абстрактный фон главного экрана: почти чёрная основа с уходом в тёмно-синий, крупные
 * изогнутые дуги (частично за пределами экрана) с тонкими голубыми контурами и мягким свечением.
 *
 * Рисуется на Canvas, поэтому корректно масштабируется под любые разрешения и плотности; тяжёлых
 * полноэкранных анимаций нет — только статичная отрисовка (стоимость одного draw-прохода).
 */
@Composable
internal fun NeonBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize().background(NeonPalette.Background)) {
        val w = size.width
        val h = size.height
        val unit = w.coerceAtMost(h)

        // 1. Базовый вертикальный градиент: чуть светлее сверху, глубже снизу.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(NeonPalette.BackgroundAlt, NeonPalette.Background),
                startY = 0f,
                endY = h
            )
        )

        // 2. Две мягкие радиальные подсветки: верх-слева и низ-справа (объём, без «пятен»).
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(NeonPalette.Accent.copy(alpha = 0.10f), NeonPalette.Accent.copy(alpha = 0f)),
                center = Offset(w * 0.12f, h * 0.06f),
                radius = unit * 1.05f
            ),
            radius = unit * 1.05f,
            center = Offset(w * 0.12f, h * 0.06f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(NeonPalette.AccentBright.copy(alpha = 0.08f), NeonPalette.AccentBright.copy(alpha = 0f)),
                center = Offset(w * 0.95f, h * 0.92f),
                radius = unit * 0.95f
            ),
            radius = unit * 0.95f,
            center = Offset(w * 0.95f, h * 0.92f)
        )

        // 3. Крупные дуги: контур + «свечение» более широким полупрозрачным штрихом.
        fun arc(
            left: Float,
            top: Float,
            diameter: Float,
            start: Float,
            sweep: Float,
            glowAlpha: Float,
            strokePx: Float
        ) {
            val arcSize = Size(diameter, diameter)
            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            // Мягкое свечение вдоль контура.
            drawArc(
                brush = Brush.linearGradient(
                    colors = listOf(
                        NeonPalette.AccentLight.copy(alpha = 0f),
                        NeonPalette.Accent.copy(alpha = glowAlpha),
                        NeonPalette.AccentLight.copy(alpha = 0f)
                    )
                ),
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(left, top),
                size = arcSize,
                style = Stroke(width = strokePx * 4.5f, cap = StrokeCap.Round)
            )
            // Тонкий голубой контур.
            drawArc(
                brush = Brush.linearGradient(
                    colors = listOf(
                        NeonPalette.AccentLight.copy(alpha = 0.30f),
                        NeonPalette.Accent.copy(alpha = 0.55f),
                        NeonPalette.AccentLight.copy(alpha = 0.18f)
                    )
                ),
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(left, top),
                size = arcSize,
                style = stroke
            )
        }

        val thin = 1.6f * density
        // Большая дуга сверху: частично уходит за верхний край.
        arc(left = -w * 0.55f, top = -h * 0.16f, diameter = unit * 1.55f, start = 20f, sweep = 135f, glowAlpha = 0.10f, strokePx = thin)
        // Дуга справа: заходит за правый край.
        arc(left = w * 0.35f, top = h * 0.18f, diameter = unit * 1.30f, start = 190f, sweep = 120f, glowAlpha = 0.08f, strokePx = thin)
        // Дуга снизу слева: заходит за нижний край.
        arc(left = -w * 0.70f, top = h * 0.62f, diameter = unit * 1.70f, start = 300f, sweep = 110f, glowAlpha = 0.09f, strokePx = thin)
        // Маленькая дуга-акцент возле центральной кнопки (без деталей, только намёк на объём).
        arc(left = w * 0.55f, top = h * 0.42f, diameter = unit * 0.80f, start = 250f, sweep = 70f, glowAlpha = 0.06f, strokePx = thin * 0.9f)
    }
}
