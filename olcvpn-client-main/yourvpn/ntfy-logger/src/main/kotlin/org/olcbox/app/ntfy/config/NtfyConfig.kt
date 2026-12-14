package org.olcbox.app.ntfy.config

import android.content.Context
import androidx.annotation.Keep
import org.olcbox.app.ntfy.BuildConfig

/**
 * Конфигурация ntfy логгера.
 * Значения по умолчанию берутся из BuildConfig (заполняется из gradle.properties / local.properties).
 * Можно переопределить при построении NtfyLogger.
 */
@Keep
data class NtfyConfig(
    /** Базовый URL ntfy сервера (например, https://ntfy.example.com) */
    val baseUrl: String = BuildConfig.NTFY_BASE_URL,
    
    /** Топик для отправки логов (часть URL пути) */
    val topic: String = BuildConfig.NTFY_TOPIC,
    
    /** Bearer токен для авторизации */
    val bearerToken: String = BuildConfig.NTFY_BEARER_TOKEN,
    
    /** Минимальный уровень логирования для отправки (2=DEBUG, 3=INFO, 4=WARN, 5=ERROR) */
    val minPriority: Int = BuildConfig.NTFY_MIN_PRIORITY,
    
    /** Разрешить отправку PII (email, телефоны, IP) — по умолчанию false */
    val allowPii: Boolean = BuildConfig.NTFY_ALLOW_PII,
    
    /** Включить санитизацию логов перед отправкой */
    val sanitizeEnabled: Boolean = BuildConfig.NTFY_SANITIZE_ENABLED,
    
    /** Включить автоматическую отправку логов (управляется ползунком в настройках) */
    val autoSendEnabled: Boolean = BuildConfig.NTFY_AUTO_SEND_ENABLED,
    
    /** Максимальный размер батча (количество сообщений в одном POST) */
    val maxBatchSize: Int = 10,
    
    /** Максимальный размер одного сообщения в байтах (ntfy лимит ~4KB) */
    val maxMessageSize: Int = 4000,
    
    /** Таймаут HTTP запроса в секундах */
    val httpTimeoutSeconds: Int = 10,
    
    /** Максимальное количество попыток отправки */
    val maxRetries: Int = 10,
    
    /** Базовая задержка для экспоненциального backoff (мс) */
    val baseRetryDelayMs: Long = 1000,
    
    /** Максимальная задержка между ретраями (мс) */
    val maxRetryDelayMs: Long = 5 * 60 * 1000, // 5 минут

    /** Имя воркера для WorkManager */
    val workerName: String = "NtfyLogWorker",

    /** Минимальный интервал между отправками логов (минуты) — защита от флуда при частых переподключениях */
    val minSendIntervalMinutes: Int = 30
) {
    /**
     * Создаёт конфиг из контекста (читает local.properties через BuildConfig).
     * Можно дополнительно переопределить нужные поля.
     */
    companion object {
        fun fromContext(context: Context): NtfyConfig = NtfyConfig()

        /** Стабильный идентификатор устройства (Android ID) для тела сообщения ntfy. */
        fun deviceId(context: Context): String {
            return try {
                android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                ) ?: "unknown"
            } catch (e: Exception) {
                "unknown"
            }
        }
    }
    
    /** Полный URL эндпоинта для POST */
    val endpointUrl: String
        get() = "$baseUrl/$topic"
    
    /** Заголовок авторизации */
    val authHeader: String
        get() = "Bearer $bearerToken"
}