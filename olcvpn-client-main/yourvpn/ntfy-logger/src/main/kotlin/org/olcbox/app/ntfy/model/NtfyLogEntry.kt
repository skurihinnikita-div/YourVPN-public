package org.olcbox.app.ntfy.model

import kotlin.math.pow

/**
 * Уровни логирования, соответствующие приоритетам ntfy (1-5)
 */
enum class LogLevel(val ntfyPriority: Int) {
    DEBUG(2),
    INFO(3),
    WARN(4),
    ERROR(5)
}

/**
 * Запись лога в очереди на отправку.
 * Персистится в файловом журнале (см. [org.olcbox.app.ntfy.db.NtfyQueue]).
 */
data class NtfyLogEntry(
    val id: Long = 0,

    /** Уровень лога */
    val level: LogLevel,

    /** Текст сообщения (уже санитизированный) */
    val message: String,

    /** Заголовок для ntfy (Title header) */
    val title: String,

    /** Теги для ntfy (Tags header) */
    val tags: String = "",

    /** Временная метка создания (ms since epoch) */
    val timestamp: Long = System.currentTimeMillis(),

    /** Количество попыток отправки */
    val retryCount: Int = 0,

    /** Время следующей попытки (ms since epoch), 0 = сейчас */
    val nextRetryAt: Long = 0,

    /** Последняя ошибка отправки (для диагностики) */
    val lastError: String? = null,

    /** Дополнительные метаданные (JSON) */
    val metadata: String? = null
) {
    /** Приоритет ntfy (1-5) */
    val priority: Int
        get() = level.ntfyPriority

    /** Готов ли к отправке (время пришло) */
    fun isReady(): Boolean = nextRetryAt <= System.currentTimeMillis()

    /** Увеличить счётчик ретраев и вычислить следующую задержку */
    fun withIncrementedRetry(baseDelayMs: Long, maxDelayMs: Long): NtfyLogEntry {
        val newRetryCount = retryCount + 1
        // Экспоненциальный backoff: base * 2^retryCount + jitter
        val delay = (baseDelayMs * (2.0.pow(retryCount))).toLong()
        val cappedDelay = delay.coerceAtMost(maxDelayMs)
        // Добавляем небольшой джиттер (±10%) чтобы не было thundering herd
        val jitter = (cappedDelay * 0.1 * (Math.random() * 2 - 1)).toLong()
        val nextRetry = System.currentTimeMillis() + cappedDelay + jitter

        return copy(
            retryCount = newRetryCount,
            nextRetryAt = nextRetry.coerceAtMost(System.currentTimeMillis() + maxDelayMs),
            lastError = null
        )
    }

    /** Записать ошибку */
    fun withError(error: String): NtfyLogEntry = copy(lastError = error)
}

/**
 * Результат попытки отправки
 */
sealed interface SendResult {
    data class Success(val entryId: Long) : SendResult
    data class Retry(val entry: NtfyLogEntry) : SendResult
    data class Failed(val entry: NtfyLogEntry, val error: String) : SendResult
    data class Dropped(val entryId: Long, val reason: String) : SendResult
}
