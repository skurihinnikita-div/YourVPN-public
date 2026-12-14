package org.olcbox.app.ntfy.sanitizer

/**
 * Результат санитизации: очищенный текст + флаг был ли изменён
 */
data class SanitizedResult(
    val text: String,
    val wasModified: Boolean
)

/**
 * Санитайзер логов для безопасной отправки в ntfy.
 * Вырезает токены, пароли, API-ключи, PII, длинные base64 строки.
 */
class LogSanitizer(
    private val allowPii: Boolean = false,
    private val maxBase64Length: Int = 100
) {
    // Регулярки для поиска секретов
    private val secretPatterns = listOf(
        // token=xxx, password=xxx, secret=xxx, api_key=xxx, apikey=xxx
        "(?i)(token|password|secret|api[_-]?key|apikey|auth[_-]?token|access[_-]?token|refresh[_-]?token)\\s*[:=]\\s*\\S+",
        // Bearer xxx (JWT и непрозрачные токены, в т.ч. ntfy-токены)
        "(?i)bearer\\s+[A-Za-z0-9._~+/=-]+",
        // Authorization: Basic xxx
        "(?i)authorization\\s*:\\s*basic\\s+[A-Za-z0-9+/=]+",
        // URL с паролем: https://user:pass@host
        "(?i)https?://[^\\s:]+:[^\\s@]+@[^\\s]+",
        // AWS keys
        "(?i)(aws_access_key_id|aws_secret_access_key)\\s*[:=]\\s*\\S+",
        // Private keys
        "-----BEGIN (RSA |EC |DSA )?PRIVATE KEY-----",
        // WireGuard / AmneziaWG / WDTT ключи (private/preshared/public/psk)
        "(?i)(private[_-]?key|preshared[_-]?key|presharedkey|psk|public[_-]?key)\\s*[:=]\\s*\\S+",
        // WireGuard/AWG 32-байтовый ключ в base64 (ровно 44 символа, оканчивается на '=')
        "\\b[A-Za-z0-9+/]{43}=\\b",
        // JWT tokens
        "eyJ[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]*\\.[A-Za-z0-9_-]*",
    ).map { it.toRegex() }

    // PII patterns (email, phone)
    private val piiPatterns = listOf(
        // Email
        "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b",
        // Phone (various formats)
        "\\b(\\+?\\d{1,3}[-.\\s]?)?\\(?\\d{3}\\)?[-.\\s]?\\d{3}[-.\\s]?\\d{4}\\b",
        // MAC addresses
        "\\b(?:[0-9A-Fa-f]{2}[:-]){5}(?:[0-9A-Fa-f]{2})\\b",
        // UUID (VLESS/VMess id, Remnawave user subId)
        "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b",
        // Share-ссылки подписки (vless/vmess/trojan/ss/ssr/hysteria2/awg)
        "(?i)\\b(vless|vmess|trojan|ss|ssr|hysteria2?|awg)://[^\\s]+",
        // NB: IP-адреса (IPv4/IPv6) НЕ маскируем — серверные адреса нужны для диагностики.
    ).map { it.toRegex() }

    // Полный PEM-блок (заголовок + тело + подвал). Маскируется целиком, иначе тело ключа утекает:
    // строки PEM по 64 символа короче порога base64-усечения и проходят как есть.
    private val pemBlockPattern = Regex(
        "-----BEGIN [^\\r\\n]*-----[\\s\\S]*?-----END [^\\r\\n]*-----"
    )

    // Long base64 strings (likely certs, keys, large blobs)
    private val base64Pattern = "([A-Za-z0-9+/]{${maxBase64Length},}={0,2})".toRegex()

    /**
     * Очищает текст лога перед отправкой.
     * Возвращает очищенный текст и флаг был ли изменён.
     */
    fun sanitize(text: String): SanitizedResult {
        if (text.isBlank()) return SanitizedResult(text, false)
        
        var result = text
        var modified = false

        // 0. Полный PEM-блок — целиком, до построчных правил (иначе тело ключа утекает).
        result = pemBlockPattern.replace(result) { "[REDACTED_PEM]" }
        if (!modified && result != text) modified = true

        // 1. Секреты (токены, пароли, ключи)
        for (pattern in secretPatterns) {
            val replacement = "[REDACTED]"
            result = pattern.replace(result) { replacement }
            if (!modified && result != text) modified = true
        }
        
        // 2. PII (если не разрешено)
        if (!allowPii) {
            for (pattern in piiPatterns) {
                val replacement = "[PII]"
                result = pattern.replace(result) { replacement }
                if (!modified && result != text) modified = true
            }
        }
        
        // 3. Длинные base64 строки (возможные сертификаты, ключи, большие блобы)
        result = base64Pattern.replace(result) { matchResult ->
            if (!modified) modified = true
            val original = matchResult.value
            val truncated = original.take(maxBase64Length)
            "$truncated...[TRUNCATED ${original.length - maxBase64Length} chars]"
        }
        
        return SanitizedResult(result, modified)
    }
    
    /**
     * Очищает только секреты (для быстрой проверки без PII)
     */
    fun sanitizeSecretsOnly(text: String): SanitizedResult {
        var result = text
        var modified = false
        for (pattern in secretPatterns) {
            result = pattern.replace(result) { "[REDACTED]" }
            if (!modified && result != text) modified = true
        }
        return SanitizedResult(result, modified)
    }
}