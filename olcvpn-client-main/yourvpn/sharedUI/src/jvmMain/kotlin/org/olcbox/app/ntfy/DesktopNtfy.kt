package org.olcbox.app.ntfy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.olcbox.app.CurrentAppInfo
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Отправка логов desktop-приложения (Windows/Linux/macOS) на self-hosted ntfy — тот же топик, что и
 * Android, чтобы логи обеих платформ собирались в одном месте.
 *
 * Ведение:
 *  - Управляется тумблером в настройках (см. [configure]/[setEnabled]); по умолчанию ВЫКЛЮЧЕНО.
 *  - [log] дёргается на КАЖДУЮ строку журнала, поэтому там только дешёвая постановка в очередь
 *    (кап [MAX_QUEUE]); классификация уровня и санитизация считаются лениво на этапе [flush].
 *  - Очередь уходит дайджест-сообщениями не чаще [MIN_SEND_INTERVAL_MS], чтобы не упереться в
 *    лимит частоты ntfy (HTTP 429).
 *  - Уровень строки (INFO/WARN/ERROR) определяется по содержимому: у desktop-журнала нет уровней.
 *    Матчим маркеры по НАЧАЛУ слова, чтобы служебные поля вида `probeMiss=0` не давали ложный WARN.
 *  - Device ID хэшируется (SHA-256 → 16 hex), в открытом виде не отправляется.
 *  - Секреты/PII вырезаются. ВАЖНО: шаблоны санитайзера/классификатора и `hashId` — порт Android-модуля
 *    ntfy-logger (LogSanitizer.kt, NtfyLogger.kt, NtfyUploader.hashId). Правя один — синхронизируй второй.
 *
 * Конфиг (URL/топик/токен) приходит из сгенерированного [GeneratedNtfyConfig] (local.properties /
 * -P при сборке). Если URL или топик пусты — отправка молча выключена.
 */
object DesktopNtfy {

    private const val MAX_QUEUE = 500
    private const val MAX_MESSAGE_BYTES = 4000
    private const val FLUSH_TICK_MS = 60_000L
    private const val MIN_SEND_INTERVAL_MS = 10 * 60_000L
    private const val HTTP_TIMEOUT_MS = 15_000

    private val timestamp: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val platform: String = run {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.contains("win") -> "windows"
            os.contains("mac") || os.contains("darwin") -> "macos"
            os.contains("linux") -> "linux"
            os.isEmpty() -> "desktop"
            else -> os
        }
    }

    private enum class Level(val priority: Int) { INFO(3), WARN(4), ERROR(5) }

    /** Сырая строка + время постановки. Уровень и очистка считаются лениво при отправке. */
    private data class Entry(val timestampMs: Long, val raw: String)

    /** Готовый к отправке дайджест: строки-источники, текст и максимальный приоритет. */
    private data class Chunk(val entries: List<Entry>, val text: String, val priority: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val queue = ArrayDeque<Entry>()

    @Volatile private var enabled = false
    @Volatile private var started = false
    @Volatile private var lastSendAtMs = 0L
    private var hashedDeviceId: String = ""

    /** Маркеры уровня. Матч по началу слова, а не по подстроке (см. [matchesWordPrefix]). */
    private val errorMarkers = listOf("error", "exception", "crash", "fatal", "uncaught", "not responding")
    private val warnMarkers = listOf(
        "warn", "fail", "timeout", "timed out", "unreachable", "refused", "abort", "stalled", "denied"
    )

    val isConfigured: Boolean
        get() = GeneratedNtfyConfig.BASE_URL.isNotBlank() && GeneratedNtfyConfig.TOPIC.isNotBlank()

    /** Настраивает устройство и включает/выключает отправку. Идемпотентно. */
    fun configure(enabled: Boolean, rawDeviceId: String) {
        if (rawDeviceId.isNotBlank()) hashedDeviceId = hashId(rawDeviceId)
        this.enabled = enabled && isConfigured
        startIfNeeded()
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled && isConfigured
        startIfNeeded()
        if (this.enabled) requestFlush()
    }

    /** Кладёт строку журнала в очередь. Вызывается на КАЖДУЮ строку — работа здесь минимальна. */
    fun log(line: String) {
        if (!enabled || line.isBlank()) return
        synchronized(queue) {
            if (queue.size >= MAX_QUEUE) queue.removeFirst()
            queue.addLast(Entry(System.currentTimeMillis(), line))
        }
    }

    fun requestFlush() {
        if (!enabled) return
        scope.launch { flush() }
    }

    private fun startIfNeeded() {
        if (started) return
        started = true
        scope.launch {
            while (isActive) {
                delay(FLUSH_TICK_MS)
                flush()
            }
        }
    }

    private suspend fun flush() = mutex.withLock {
        if (!enabled) return@withLock
        val entries: List<Entry> = synchronized(queue) {
            if (queue.isEmpty()) return@withLock
            queue.toList()
        }
        val now = System.currentTimeMillis()
        if (now - lastSendAtMs < MIN_SEND_INTERVAL_MS) return@withLock

        val chunks = buildChunks(entries)
        if (chunks.isEmpty()) {
            // Всё ниже порога — снимаем с очереди, иначе она залипнет навсегда.
            synchronized(queue) { entries.forEach { queue.remove(it) } }
            return@withLock
        }
        val appLine = "app ${CurrentAppInfo.value.version} / $platform"
        for ((index, chunk) in chunks.withIndex()) {
            val body = if (index == 0 && hashedDeviceId.isNotBlank()) {
                "Device ID: $hashedDeviceId\n$appLine\n${chunk.text}"
            } else {
                chunk.text
            }
            val title = "your_vpn diagnostics" + if (chunks.size > 1) " ${index + 1}/${chunks.size}" else ""
            when (post(body, title, chunk.priority)) {
                PostResult.SUCCESS -> {
                    synchronized(queue) { chunk.entries.forEach { queue.remove(it) } }
                    // Первый же успех открывает окно троттлинга (в т.ч. для остатка при частичной отправке).
                    lastSendAtMs = now
                }
                PostResult.RETRY -> {
                    // Сеть/лимит: помечаем время, чтобы не долбить ntfy каждую минуту — остаток уйдёт позже.
                    lastSendAtMs = now
                    return@withLock
                }
                PostResult.FAIL -> synchronized(queue) { chunk.entries.forEach { queue.remove(it) } } // конфиг: не повторяем
            }
            delay(600)
        }
    }

    private fun classify(line: String): Level = when {
        errorMarkers.any { line.matchesWordPrefix(it) } -> Level.ERROR
        warnMarkers.any { line.matchesWordPrefix(it) } -> Level.WARN
        else -> Level.INFO
    }

    /** true, если [marker] входит как НАЧАЛО слова (не внутри другого слова); регистр не важен. */
    private fun String.matchesWordPrefix(marker: String): Boolean {
        var from = 0
        while (true) {
            val i = indexOf(marker, from, ignoreCase = true)
            if (i < 0) return false
            val c = if (i == 0) null else this[i - 1]
            if (c == null || (!c.isLetterOrDigit() && c != '_')) return true
            from = i + 1
        }
    }

    private fun buildChunks(entries: List<Entry>): List<Chunk> {
        val chunks = ArrayList<Chunk>()
        val chunkEntries = ArrayList<Entry>()
        val sb = StringBuilder()
        var bytes = 0
        var chunkPriority = 0

        fun flushChunk() {
            if (sb.isEmpty()) return
            chunks.add(Chunk(chunkEntries.toList(), sb.toString(), chunkPriority.coerceAtLeast(3)))
            sb.setLength(0); chunkEntries.clear(); bytes = 0; chunkPriority = 0
        }

        for (entry in entries) {
            val level = classify(entry.raw)
            if (level.priority < GeneratedNtfyConfig.MIN_PRIORITY) continue
            val time = Instant.ofEpochMilli(entry.timestampMs)
                .atZone(ZoneId.systemDefault()).toLocalTime().format(timestamp)
            var textLine = "$time ${level.name} ${sanitize(entry.raw)}"
            var byteLen = textLine.toByteArray(Charsets.UTF_8).size
            if (byteLen + 1 > MAX_MESSAGE_BYTES) {
                textLine = textLine.take(MAX_MESSAGE_BYTES / 2) + "…[truncated]"
                byteLen = textLine.toByteArray(Charsets.UTF_8).size
            }
            val lineBytes = byteLen + 1
            if (sb.isNotEmpty() && bytes + lineBytes > MAX_MESSAGE_BYTES) flushChunk()
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(textLine)
            chunkEntries.add(entry)
            bytes += lineBytes
            if (level.priority > chunkPriority) chunkPriority = level.priority
        }
        flushChunk()
        return chunks
    }

    private enum class PostResult { SUCCESS, RETRY, FAIL }

    /** JSON-publish в ntfy: POST на корень baseUrl с телом {topic,message,title,priority}. */
    private suspend fun post(body: String, title: String, priority: Int): PostResult =
        withContext(Dispatchers.IO) {
            val uri = runCatching { URI(GeneratedNtfyConfig.BASE_URL) }.getOrNull()
                ?: return@withContext PostResult.FAIL
            // Fail-closed: self-hosted ntfy на HTTP не получает даже обезличенные диагностические
            // дайджесты. Содержимое журнала может включать потенциально чувствительные данные.
            if (uri.scheme?.equals("https", ignoreCase = true) != true) {
                return@withContext PostResult.FAIL
            }
            val conn = runCatching {
                uri.toURL().openConnection() as HttpURLConnection
            }.getOrNull() ?: return@withContext PostResult.FAIL
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = HTTP_TIMEOUT_MS
                conn.readTimeout = HTTP_TIMEOUT_MS
                conn.setRequestProperty("Content-Type", "application/json")
                if (GeneratedNtfyConfig.BEARER_TOKEN.isNotBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer ${GeneratedNtfyConfig.BEARER_TOKEN}")
                }
                val payload = buildString {
                    append('{')
                    append("\"topic\":\"").append(jsonEscape(GeneratedNtfyConfig.TOPIC)).append("\",")
                    append("\"title\":\"").append(jsonEscape(title)).append("\",")
                    append("\"message\":\"").append(jsonEscape(body)).append("\",")
                    append("\"priority\":").append(priority)
                    append('}')
                }
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                when (val code = conn.responseCode) {
                    in 200..299 -> PostResult.SUCCESS
                    429 -> PostResult.RETRY
                    in 500..599 -> PostResult.RETRY
                    else -> PostResult.FAIL
                }.also { runCatching { conn.errorStream?.close() } }
            } catch (e: Exception) {
                PostResult.RETRY
            } finally {
                runCatching { conn.disconnect() }
            }
        }

    /** Короткий необратимый идентификатор устройства. KEEP IN SYNC: ntfy-logger NtfyUploader.hashId. */
    private fun hashId(raw: String): String =
        MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)

    private fun jsonEscape(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.toString()
    }

    // --- Санитизация: KEEP IN SYNC с ntfy-logger sanitizer/LogSanitizer.kt ---
    private val secretPatterns = listOf(
        "(?i)(token|password|secret|api[_-]?key|apikey|auth[_-]?token|access[_-]?token|refresh[_-]?token)\\s*[:=]\\s*\\S+",
        "(?i)bearer\\s+[A-Za-z0-9._~+/=-]+",
        "(?i)authorization\\s*:\\s*basic\\s+[A-Za-z0-9+/=]+",
        "(?i)https?://[^\\s:]+:[^\\s@]+@[^\\s]+",
        "(?i)(aws_access_key_id|aws_secret_access_key)\\s*[:=]\\s*\\S+",
        "-----BEGIN (RSA |EC |DSA )?PRIVATE KEY-----",
        "(?i)(private[_-]?key|preshared[_-]?key|presharedkey|psk|public[_-]?key)\\s*[:=]\\s*\\S+",
        "\\b[A-Za-z0-9+/]{43}=\\b",
        "eyJ[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]*",
    ).map { it.toRegex() }

    private val piiPatterns = listOf(
        "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b",
        "\\b(\\+?\\d{1,3}[-.\\s]?)?\\(?\\d{3}\\)?[-.\\s]?\\d{3}[-.\\s]?\\d{4}\\b",
        "\\b(?:[0-9A-Fa-f]{2}[:-]){5}(?:[0-9A-Fa-f]{2})\\b",
        "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b",
        "(?i)\\b(vless|vmess|trojan|ss|ssr|hysteria2?|awg)://[^\\s]+",
    ).map { it.toRegex() }

    private val pemBlockPattern = Regex("-----BEGIN [^\\r\\n]*-----[\\s\\S]*?-----END [^\\r\\n]*-----")
    private val base64Pattern = Regex("([A-Za-z0-9+/]{100,}={0,2})")

    private fun sanitize(text: String): String {
        var result = text
        result = pemBlockPattern.replace(result) { "[REDACTED_PEM]" }
        for (p in secretPatterns) result = p.replace(result) { "[REDACTED]" }
        for (p in piiPatterns) result = p.replace(result) { "[PII]" }
        result = base64Pattern.replace(result) { m ->
            val v = m.value
            "${v.take(100)}...[TRUNCATED ${v.length - 100} chars]"
        }
        return result
    }
}
