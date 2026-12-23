package org.olcbox.app.vpn

/*
 * Единая политика переподключения (Фаза 1 плана `network-recovery-policy`).
 *
 * Задача — собрать все «правила восстановления» в одну чистую, покрытую тестами сущность, чтобы
 * правила не разрастались по сервису и не спорили друг с другом. `OlcboxVpnService` только
 * вызывает политику и логирует её решения.
 *
 * ВАЖНО: здесь НЕТ типов `android.net.*` и системного времени — политика обязана собираться под
 * `commonMain` (`:sharedUI:jvmTest` — единственный тестовый прогон в CI, Robolectric/инструментальных
 * тестов нет). Время передаётся аргументом `nowMs`, поэтому тесты детерминированы.
 */

/** Нейтральный отпечаток аплинк-сети. Сервис строит его из `NetworkCapabilities`; политика сравнивает. */
internal data class NetworkFingerprint(
    val name: String,
    /** Устойчивый маркер сети в пределах одного транспорта (0 для Wi-Fi — см. примечание в сервисе). */
    val index: Int = 0
)

/** Что произошло с аплинком между двумя наблюдениями. */
internal enum class NetworkChangeKind {
    /** Аплинк не изменился (в т.ч. смена handle Wi-Fi→Wi-Fi — считается «той же» сетью). */
    Same,

    /** Аплинк появился (был пустым). */
    Returned,

    /** Аплинк пропал (стал пустым). */
    Lost,

    /** Аплинк сменился на другую сеть по отпечатку. */
    Changed
}

/** Событие смены сети + решение, которое политика рекомендует сервису. */
internal data class NetworkTransition(
    val kind: NetworkChangeKind,
    val previous: NetworkFingerprint?,
    val current: NetworkFingerprint?,
    /** Новая сеть: сервис обязан сбросить бэкофф и счётчики неудач. */
    val resetFailures: Boolean,
    /** Готовый токен журнала (`wd net …`) для единообразной диагностики. */
    val token: String
)

/** Решение по полному рестарту туннеля (анти-шторм по [RecoveryPolicyConfig.fullRestartCooldownMs]). */
internal data class FullRestartPlan(
    val fullRestart: Boolean,
    /** Полный рестарт запрошен, но отложен кулдауном → понижаем до переподключения транспорта. */
    val deferred: Boolean
)

/**
 * Настраиваемые пороги политики. Значения сведены с прежними константами сервиса
 * (`RECONNECT_RETRY_*`, `FULL_RESTART_COOLDOWN_MS`, `WATCHDOG_INTERVAL_MS`), чтобы поведение не менялось
 * незаметно: тюнинг живёт здесь, а не в 5752-строчном сервисе.
 */
internal data class RecoveryPolicyConfig(
    val baseDelayMs: Long = 4_000L,
    val maxDelayMs: Long = 30_000L,
    val maxBackoffPower: Int = 3,
    /**
     * Минимум между ПОВТОРНЫМИ неудачными попытками транспорта. Первый реконнект по реальной смене
     * сети лимитом НЕ блокируется (он идёт через grace-задержку колбэка, а не через бэкофф) — иначе
     * требование «Wi-Fi↔LTE ≤ 2 с» ломается.
     */
    val minRepeatIntervalMs: Long = 10_000L,
    /** Полный рестарт туннеля — не чаще, чем раз в этот интервал (анти-шторм). */
    val fullRestartCooldownMs: Long = 120_000L,
    /** Интервал watchdog при выключенном энергосбережении (Фаза 2: 15 с → 5 с). */
    val watchdogIntervalMs: Long = 5_000L,
    /** Интервал watchdog при включённом энергосбережении (прежний 60 с). */
    val energySaverWatchdogIntervalMs: Long = 60_000L,
    /** Сколько подряд auth-таймаутов считать критической ошибкой вместо бесконечных рестартов. */
    val authTimeoutLimit: Int = 3
)

/**
 * Чистая (без Android/времени) политика переподключения. Все методы с `nowMs` детерминированы.
 *
 * Экземпляр живёт ровно столько, сколько живёт сессия сервиса; счётчики сбрасываются на новой сети
 * ([observeNetwork]) и при явном [resetFailures] (успешный коннект).
 */
internal class NetworkRecoveryPolicy(
    val config: RecoveryPolicyConfig = RecoveryPolicyConfig()
) {
    private var current: NetworkFingerprint? = null
    private var failures = 0
    private var lastFullRestartAtMs = 0L
    private var authTimeouts = 0

    /** Интервал watchdog с учётом режима энергосбережения. */
    fun watchdogIntervalMs(energySaver: Boolean): Long =
        if (energySaver) config.energySaverWatchdogIntervalMs else config.watchdogIntervalMs

    /**
     * Классифицирует смену аплинка и — на новой сети — сбрасывает накопленные неудачи, чтобы после
     * переключения Wi-Fi ↔ LTE не ждать 30 с бэкоффа.
     */
    fun observeNetwork(next: NetworkFingerprint?): NetworkTransition {
        val previous = current
        val kind = when {
            previous == null && next == null -> NetworkChangeKind.Same
            previous == null -> NetworkChangeKind.Returned
            next == null -> NetworkChangeKind.Lost
            previous == next -> NetworkChangeKind.Same
            else -> NetworkChangeKind.Changed
        }
        current = next
        val reset = kind == NetworkChangeKind.Returned || kind == NetworkChangeKind.Changed
        if (reset) resetFailures()
        val token = when (kind) {
            NetworkChangeKind.Same -> "wd net same ${next?.name ?: "none"}"
            NetworkChangeKind.Returned -> "wd net up ${next?.name ?: "none"}"
            NetworkChangeKind.Lost -> "wd net down"
            NetworkChangeKind.Changed ->
                "wd net changed ${previous?.name ?: "none"}->${next?.name ?: "none"}"
        }
        return NetworkTransition(kind, previous, next, reset, token)
    }

    /**
     * Задержка перед ПОВТОРНОЙ неудачной попыткой транспорта: 4 с × 2^attempt, кап 30 с, но не меньше
     * [RecoveryPolicyConfig.minRepeatIntervalMs]. Инкрементирует счётчик неудач.
     */
    fun nextRetryDelay(baseDelayMs: Long = config.baseDelayMs): Long {
        val power = failures.coerceAtMost(config.maxBackoffPower)
        val backoff = (baseDelayMs shl power).coerceAtMost(config.maxDelayMs)
        failures++
        return backoff.coerceAtLeast(config.minRepeatIntervalMs).coerceAtMost(config.maxDelayMs)
    }

    /** Сбрасывает накопленный бэкофф (успешный коннект / новая сеть). */
    fun resetFailures() {
        failures = 0
    }

    /**
     * Забывает текущий аплинк при teardown: следующее наблюдение снова считается «новой сетью».
     * Иначе закэшированный отпечаток прошлой сессии мог бы совпасть и ошибочно классифицировать
     * реальную смену сети как benign.
     */
    fun forgetNetwork() {
        current = null
    }

    /**
     * Решает, можно ли выполнить полный рестарт туннеля сейчас. Внутри кулдауна запрос понижается до
     * переподключения транспорта ([FullRestartPlan.deferred] = true), чтобы нестабильная сеть не
     * вызывала лавину пересозданий TUN/ядра.
     *
     * [bypassCooldown] = true для причин, которым пересборка TUN ОБЯЗАТЕЛЬНА (столл TUN, tun2socks,
     * раздельное туннелирование на смене сети): transport-only реконнект сохраняет прежний (сломанный)
     * TUN и лишь зацикливает обнаружение. Такой рестарт всё равно учитывается в кулдауне для
     * последующих обычных запросов.
     */
    fun planFullRestart(
        requested: Boolean,
        nowMs: Long,
        bypassCooldown: Boolean = false
    ): FullRestartPlan {
        if (!requested) return FullRestartPlan(fullRestart = false, deferred = false)
        if (!bypassCooldown &&
            lastFullRestartAtMs != 0L &&
            nowMs - lastFullRestartAtMs < config.fullRestartCooldownMs
        ) {
            return FullRestartPlan(fullRestart = false, deferred = true)
        }
        lastFullRestartAtMs = nowMs
        return FullRestartPlan(fullRestart = true, deferred = false)
    }

    /** Отмечает отказ авторизации. Возвращает true при достижении [RecoveryPolicyConfig.authTimeoutLimit]. */
    fun noteAuthTimeout(): Boolean {
        authTimeouts++
        return authTimeouts >= config.authTimeoutLimit
    }

    /** Успешная авторизация/релей — сбрасывает счётчик auth-таймаутов. */
    fun noteAuthSuccess() {
        authTimeouts = 0
    }

    val authTimeoutCount: Int get() = authTimeouts
    val failureCount: Int get() = failures
}
