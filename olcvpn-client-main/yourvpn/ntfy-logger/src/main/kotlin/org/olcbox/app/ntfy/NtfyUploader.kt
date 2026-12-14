package org.olcbox.app.ntfy

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.olcbox.app.ntfy.config.NtfyConfig
import org.olcbox.app.ntfy.db.NtfyQueue
import org.olcbox.app.ntfy.http.DigestResult
import org.olcbox.app.ntfy.http.NtfyHttpClient
import org.olcbox.app.ntfy.model.NtfyLogEntry
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Единая логика выгрузки очереди ntfy. Вызывается и из [NtfyLogWorker], и из [NtfyLogger.flushNow].
 *
 * Записи собираются в дайджест-сообщения (несколько строк на один POST) и отправляются с паузой:
 * ntfy ограничивает частоту (HTTP 429). Мьютекс сериализует выгрузки. Ошибки НЕ удаляют данные:
 * очередь чистится только по успешной отправке (или по явной конфигурационной ошибке).
 */
internal object NtfyUploader {

    private const val MAX_QUEUE_SIZE = 500
    private const val INTER_MESSAGE_DELAY_MS = 600L

    private val mutex = Mutex()

    private val dateFormat = SimpleDateFormat("HH:mm", Locale.US)

    /** Отправляет все готовые записи. Возвращает число успешно отправленных. */
    suspend fun flush(context: Context, config: NtfyConfig): Int = mutex.withLock {
        val queue = NtfyQueue.getInstance(context)
        val httpClient = NtfyHttpClient(config, Dispatchers.IO)
        val deviceId = NtfyConfig.deviceId(context).let { hashId(it) }

        queue.pruneOldEntries(MAX_QUEUE_SIZE)
        // Записи, исчерпавшие лимит попыток (retryCount >= maxRetries), снимаем из очереди: иначе
        // при недоступном сервере они копились бы и «крутились» вечно вместе с живыми.
        queue.deleteFailed(config.maxRetries)

        val entries = queue.getAllReadyEntries(System.currentTimeMillis(), config.maxRetries)
        if (entries.isEmpty()) {
            NtfyDiagnostics.log("uploader: queue empty")
            return@withLock 0
        }

        val chunks = buildChunks(entries, config.maxMessageSize)

        NtfyDiagnostics.log("uploader: ${entries.size} entries -> ${chunks.size} message(s)")
        val appLine = appInfo(context)
        var sent = 0
        for ((index, chunk) in chunks.withIndex()) {
            val (items, text) = chunk
            val body = if (index == 0) "$deviceId $appLine\n$text" else text
            val title = "your_vpn diagnostics" + if (chunks.size > 1) " ${index + 1}/${chunks.size}" else ""
            val priority = items.maxOfOrNull { it.priority } ?: 3
            // Теги чанка: объединение тегов входящих записей (например "android,rotating_light").
            val tags = items
                .flatMap { it.tags.split(',') }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            when (httpClient.sendDigest(body, title, priority, tags)) {
                DigestResult.SUCCESS -> {
                    queue.deleteByIds(items.map { it.id })
                    sent += items.size
                    NtfyDiagnostics.log("sent ${items.size} entries (${index + 1}/${chunks.size})")
                }
                DigestResult.RETRY -> {
                    // Лимит частоты или сеть: помечаем backoff и не долбим дальше — остаток уйдёт позже.
                    items.forEach { entry ->
                        queue.update(entry.withIncrementedRetry(config.baseRetryDelayMs, config.maxRetryDelayMs))
                    }
                    NtfyDiagnostics.log("deferring rest (rate-limited/network) at ${index + 1}/${chunks.size}")
                    return@withLock sent
                }
                DigestResult.FAIL -> {
                    // Только конфигурационная ошибка (нет URL/топика) — повторять бессмысленно.
                    queue.deleteByIds(items.map { it.id })
                    NtfyDiagnostics.log("dropped ${items.size} entries (config error)")
                }
            }
            delay(INTER_MESSAGE_DELAY_MS)
        }

        if (sent > 0) {
            val logger = NtfyLogger.get()
            if (logger != null) logger.onBatchSentSuccessfully()
            else NtfyLogger.updateLastSuccessfulSend(context)
        }
        return@withLock sent
    }

    /** Группирует записи в сообщения, каждое не длиннее [maxMessageSize] БАЙТ UTF-8. */
    private fun buildChunks(
        entries: List<NtfyLogEntry>,
        maxMessageSize: Int
    ): List<Pair<List<NtfyLogEntry>, String>> {
        val chunks = ArrayList<Pair<List<NtfyLogEntry>, String>>()
        val chunkEntries = ArrayList<NtfyLogEntry>()
        val sb = StringBuilder()
        var bytes = 0
        val maxBytes = maxMessageSize.coerceAtLeast(256)

        for (entry in entries) {
            // Убираем дублирующий [title] HH:mm:ss из начала сообщения (он уже в формате строки).
            val stripped = entry.message.replaceFirst(
                Regex("^(\\[[^\\]]+\\]\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s*)+"), ""
            )
            val msg = if (stripped.isBlank()) entry.message else stripped
            val levelLetter = when (entry.level) {
                org.olcbox.app.ntfy.model.LogLevel.DEBUG -> "D"
                org.olcbox.app.ntfy.model.LogLevel.INFO -> "I"
                org.olcbox.app.ntfy.model.LogLevel.WARN -> "W"
                org.olcbox.app.ntfy.model.LogLevel.ERROR -> "E"
            }
            var line = "${dateFormat.format(Date(entry.timestamp))} $levelLetter ${entry.title} $msg"
            // Одиночная строка длиннее лимита — усекаем ПО БАЙТАМ (не по символам): иначе для
            // UTF-8-текста (кириллица, эмодзи) проверка байтового размера остаётся неверной.
            if (line.toByteArray(Charsets.UTF_8).size > maxBytes) {
                val suffix = "…[truncated]"
                val budget = (maxBytes - suffix.toByteArray(Charsets.UTF_8).size).coerceAtLeast(0)
                line = truncateToUtf8(line, budget) + suffix
            }
            val lineBytes = line.toByteArray(Charsets.UTF_8).size + 1
            if (sb.isNotEmpty() && bytes + lineBytes > maxBytes) {
                chunks.add(chunkEntries.toList() to sb.toString())
                sb.setLength(0)
                chunkEntries.clear()
                bytes = 0
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
            chunkEntries.add(entry)
            bytes += lineBytes
        }
        if (sb.isNotEmpty()) chunks.add(chunkEntries.toList() to sb.toString())
        return chunks
    }

    /**
     * Обрезает строку до [maxBytes] байт UTF-8, не разрывая многобайтовый символ: иначе на конце
     * появился бы символ-замена, и итоговый размер в байтах оказался бы больше ожидаемого.
     */
    private fun truncateToUtf8(text: String, maxBytes: Int): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        var end = maxBytes.coerceAtMost(bytes.size)
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        return String(bytes, 0, end, Charsets.UTF_8)
    }

    /** Короткий необратимый идентификатор устройства (не отправляем ANDROID_ID в открытом виде). */
    private fun hashId(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }

    /** Версия приложения и платформа — компактный формат. */
    private fun appInfo(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return "$version/${android.os.Build.VERSION.SDK_INT}"
    }
}
