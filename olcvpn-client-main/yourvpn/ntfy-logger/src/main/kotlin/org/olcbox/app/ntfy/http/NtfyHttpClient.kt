package org.olcbox.app.ntfy.http

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.olcbox.app.ntfy.config.NtfyConfig
import java.util.concurrent.TimeUnit

/** Итог отправки одного дайджест-сообщения. */
internal enum class DigestResult { SUCCESS, RETRY, FAIL }

/**
 * HTTP клиент для отправки логов в ntfy.
 *
 * Публикуем JSON-телом в корень сервера (ntfy JSON-publish), а НЕ заголовками: заголовки HTTP
 * допускают только ASCII, и не-ASCII Title валил запрос с IllegalArgumentException.
 *
 * Логи объединяются в дайджест-сообщения (несколько строк на один POST) — ntfy режет частоту.
 */
class NtfyHttpClient(
    private val config: NtfyConfig,
    private val dispatcher: CoroutineDispatcher
) {
    private val mediaType: MediaType = "application/json; charset=utf-8".toMediaType()

    /** Отправляет готовый (уже собранный) текст одним сообщением. */
    internal suspend fun sendDigest(
        message: String,
        title: String,
        priority: Int,
        tags: List<String> = emptyList()
    ): DigestResult =
        withContext(dispatcher) {
            // Нет адреса/топика — отправлять некуда и бессмысленно повторять.
            if (config.baseUrl.isBlank() || config.topic.isBlank()) return@withContext DigestResult.FAIL

            val json = org.json.JSONObject().apply {
                put("topic", config.topic)
                put("message", message)
                put("title", title)
                put("priority", priority.coerceIn(1, 5))
                put("markdown", true)
                if (tags.isNotEmpty()) put("tags", org.json.JSONArray(tags))
            }
            val requestBody = json.toString().toRequestBody(mediaType)

            val requestBuilder = Request.Builder()
                .url(config.baseUrl.trimEnd('/'))
                .post(requestBody)
                .header("Content-Type", "application/json; charset=utf-8")
            if (config.bearerToken.isNotBlank()) {
                requestBuilder.header("Authorization", config.authHeader)
            }

            try {
                clientForTimeout(config.httpTimeoutSeconds).newCall(requestBuilder.build()).execute().use { resp ->
                    // Всё, кроме 2xx, считаем ПОВТОРЯЕМЫМ: не удаляем очередь из-за 401/400/413 и т.п.
                    if (resp.isSuccessful) DigestResult.SUCCESS else DigestResult.RETRY
                }
            } catch (e: Exception) {
                // Сеть/таймаут/иная ошибка — повторяем позже, данные не теряем.
                DigestResult.RETRY
            }
        }

    companion object {
        // Кэш клиентов по значению таймаута: один OkHttpClient (со своим Dispatcher/ConnectionPool)
        // на каждое значение, а не новый на каждый flush. Таймаут берётся из конфига
        // (config.httpTimeoutSeconds), а не зашит в код.
        private val clients = java.util.concurrent.ConcurrentHashMap<Int, OkHttpClient>()

        private fun clientForTimeout(timeoutSeconds: Int): OkHttpClient {
            val seconds = timeoutSeconds.coerceAtLeast(1)
            return clients.getOrPut(seconds) {
                OkHttpClient.Builder()
                    .connectTimeout(seconds.toLong(), TimeUnit.SECONDS)
                    .readTimeout(seconds.toLong(), TimeUnit.SECONDS)
                    .writeTimeout(seconds.toLong(), TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build()
            }
        }
    }
}
