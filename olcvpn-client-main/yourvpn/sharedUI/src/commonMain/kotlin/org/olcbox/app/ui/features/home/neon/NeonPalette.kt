package org.olcbox.app.ui.features.home.neon

import androidx.compose.ui.graphics.Color

/**
 * Токены «тёмного неонового» главного экрана (техническое задание).
 *
 * Палитра из ТЗ: фон #02060D/#050B15, поверхности #0D1623, границы #1B2B40,
 * акценты #168BFF/#20A5FF/#8BC5FF, текст #F5F8FF/#9BAAC0/#A8B9D1.
 */
internal object NeonPalette {
    val Background = Color(0xFF02060D)
    val BackgroundAlt = Color(0xFF050B15)
    val Surface = Color(0xFF0D1623)
    val SurfaceDeep = Color(0xFF0A1120)
    val Outline = Color(0xFF1B2B40)

    val Accent = Color(0xFF168BFF)
    val AccentBright = Color(0xFF20A5FF)
    val AccentLight = Color(0xFF8BC5FF)

    /** «Успех/активно»: цвет подключённого VPN (кольцо, свечение, щит/замок, галочка в списке). */
    val AccentSuccess = Color(0xFF39E0A0)

    val TextPrimary = Color(0xFFF5F8FF)
    val TextSecondary = Color(0xFF9BAAC0)
    val TextMuted = Color(0xFFA8B9D1)
    val Danger = Color(0xFFFF6B6B)

    /** Цвета пинга по значению: быстро/средне/медленно. */
    val PingFast = AccentSuccess
    val PingMedium = Color(0xFFF5C451)
    val PingSlow = Color(0xFFFF6B6B)

    /** Градиент неонового кольца центральной кнопки (по ТЗ: #087BFF → #18A5FF → #52C2FF). */
    val RingColors = listOf(Color(0xFF087BFF), Color(0xFF18A5FF), Color(0xFF52C2FF))

    /** Градиент кольца в состоянии «подключено» — зелёный, чтобы активный туннель читался сразу. */
    val RingColorsActive = listOf(Color(0xFF12B981), Color(0xFF39E0A0), Color(0xFF7DF3C9))

    /** Градиент внутренней поверхности кнопки: верх светлее низа. */
    val ButtonInnerTop = Color(0xFF0C1C30)
    val ButtonInnerBottom = Color(0xFF050D18)
}
