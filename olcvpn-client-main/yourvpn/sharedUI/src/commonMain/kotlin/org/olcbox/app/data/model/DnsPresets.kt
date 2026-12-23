package org.olcbox.app.data.model

/**
 * Список DNS-серверов, «зашитый» в приложение, и разбор пользовательского ввода.
 *
 * Формат значения — как у ядра qWDTT (`go_dns`), поэтому список работает без правок ядра:
 * - простые DNS: `yandex` | `cloudflare` | `google` | `custom:<IP>[,<IP>]`;
 * - DoH: `doh-yandex` | `doh-cloudflare` | `doh-google` | `doh:<URL>[,<URL>]`;
 * - пустая строка = «по умолчанию» (Яндекс).
 */
internal object DnsPresets {

    data class Preset(
        val id: String,
        val label: String,
        /** Значение в формате ядра; пусто — «по умолчанию» (Яндекс). */
        val arg: String,
        val isDoh: Boolean,
        /** Адреса для простой проверки (UDP :53) — пусто у DoH-пресетов. */
        val plainServers: List<String> = emptyList(),
        /** Endpoint-ы для DoH-проверки — пусто у простых пресетов. */
        val dohEndpoints: List<String> = emptyList()
    )

    const val CUSTOM_PLAIN_ID = "custom"
    const val CUSTOM_DOH_ID = "custom-doh"

    /** Пресеты: «по умолчанию» + 5 простых + 5 DoH (порядок как в списке настроек). */
    val presets: List<Preset> = listOf(
        Preset(id = "default", label = "По умолчанию (Яндекс)", arg = "", isDoh = false, plainServers = listOf("77.88.8.8", "77.88.8.1")),
        Preset(id = "yandex", label = "Яндекс DNS", arg = "yandex", isDoh = false, plainServers = listOf("77.88.8.8", "77.88.8.1")),
        Preset(id = "cloudflare", label = "Cloudflare 1.1.1.1", arg = "cloudflare", isDoh = false, plainServers = listOf("1.1.1.1", "1.0.0.1")),
        Preset(id = "google", label = "Google 8.8.8.8", arg = "google", isDoh = false, plainServers = listOf("8.8.8.8", "8.8.4.4")),
        Preset(
            id = "quad9", label = "Quad9 9.9.9.9", arg = "custom:9.9.9.9,149.112.112.112", isDoh = false,
            plainServers = listOf("9.9.9.9", "149.112.112.112")
        ),
        Preset(
            id = "adguard", label = "AdGuard 94.140.14.14", arg = "custom:94.140.14.14,94.140.15.15", isDoh = false,
            plainServers = listOf("94.140.14.14", "94.140.15.15")
        ),
        Preset(
            id = "doh-yandex", label = "Яндекс DoH", arg = "doh-yandex", isDoh = true,
            dohEndpoints = listOf("https://77.88.8.8/dns-query", "https://common.dot.dns.yandex.net/dns-query")
        ),
        Preset(
            id = "doh-cloudflare", label = "Cloudflare DoH", arg = "doh-cloudflare", isDoh = true,
            dohEndpoints = listOf("https://1.1.1.1/dns-query", "https://cloudflare-dns.com/dns-query")
        ),
        Preset(
            id = "doh-google", label = "Google DoH", arg = "doh-google", isDoh = true,
            dohEndpoints = listOf("https://8.8.8.8/dns-query", "https://dns.google/dns-query")
        ),
        Preset(
            id = "doh-quad9", label = "Quad9 DoH", arg = "doh:https://dns.quad9.net/dns-query", isDoh = true,
            dohEndpoints = listOf("https://dns.quad9.net/dns-query")
        ),
        Preset(
            id = "doh-adguard", label = "AdGuard DoH", arg = "doh:https://dns.adguard-dns.com/dns-query", isDoh = true,
            dohEndpoints = listOf("https://dns.adguard-dns.com/dns-query")
        )
    )

    fun presetById(id: String): Preset? = presets.firstOrNull { it.id == id }

    /**
     * Эффективное значение DNS из настроек: пусто, если не задано или некорректно (тогда используется
     * DNS локации/умолчание и туннель гарантированно поднимается). Используется и Android-сервисом,
     * и десктопным контроллером — единая логика для всех платформ.
     */
    fun effectiveArg(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return ""
        if (validateArg(value)) return value
        return normalizeCustomInput(
            value,
            doh = value.startsWith("https://", ignoreCase = true)
        ).orEmpty()
    }

    /** Пресет, соответствующий значению из настроек (или null, если это своё значение/пусто). */
    fun presetForArg(arg: String): Preset? {
        val a = arg.trim()
        if (a.isEmpty()) return presets.first()
        return presets.firstOrNull { it.arg.equals(a, ignoreCase = true) && it.arg.isNotEmpty() }
    }

    /**
     * Проверяет и нормализует пользовательский ввод в формат ядра. Возвращает null, если ввод
     * некорректен — тогда НЕ применяем его (чтобы не сломать подъём туннеля) и остаёмся на умолчании.
     * Допускаем «человеческие» формы: `9.9.9.9`, `9.9.9.9,8.8.8.8`, `https://dns.example/dns-query`.
     */
    fun normalizeCustomInput(raw: String, doh: Boolean): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        // Уже в формате ядра.
        if (value.startsWith("custom:") || value.startsWith("doh:")) {
            return if (validateArg(value)) value else null
        }
        return if (doh) {
            val urls = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { part ->
                if (part.startsWith("https://", ignoreCase = true)) part else "https://$part/dns-query"
            }
            val arg = "doh:" + urls.joinToString(",")
            if (validateArg(arg)) arg else null
        } else {
            val arg = "custom:$value"
            if (validateArg(arg)) arg else null
        }
    }

    /** Грубая проверка корректности значения в формате ядра (без сетевых запросов). */
    fun validateArg(arg: String): Boolean {
        val a = arg.trim()
        if (a.isEmpty()) return true // «по умолчанию» — допустимо
        if (a.startsWith("doh:")) {
            val urls = a.removePrefix("doh:").split(',').map { it.trim() }.filter { it.isNotEmpty() }
            return urls.isNotEmpty() && urls.all { it.startsWith("https://", ignoreCase = true) && it.contains('.') }
        }
        if (a.startsWith("custom:")) {
            val parts = a.removePrefix("custom:").split(',').map { it.trim() }.filter { it.isNotEmpty() }
            return parts.isNotEmpty() && parts.all { isHostOrIpPort(it) }
        }
        // Именованные пресеты ядра.
        return a.lowercase() in setOf("yandex", "cloudflare", "google", "doh-yandex", "doh-cloudflare", "doh-google")
    }

    private fun isHostOrIpPort(part: String): Boolean {
        val host = part.substringBefore(':')
        if (host.isEmpty() || host.any { it.isWhitespace() }) return false
        // IPv4/IPv6/hostname — достаточно простой проверки на допустимые символы.
        return host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == ':' || it == '[' || it == ']' }
    }

    /** Что проверять утилите «Проверить DNS»: простые серверы (UDP) и/или DoH-endpoint-ы. */
    fun probeTargets(arg: String): Pair<List<String>, List<String>> {
        val a = arg.trim()
        presetForArg(a)?.let { p -> return p.plainServers to p.dohEndpoints }
        if (a.startsWith("custom:")) {
            val servers = a.removePrefix("custom:").split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { if (it.contains(':')) it else "$it:53" }
            return servers to emptyList<String>()
        }
        if (a.startsWith("doh:")) {
            val urls = a.removePrefix("doh:").split(',').map { it.trim() }.filter { it.isNotEmpty() }
            return emptyList<String>() to urls
        }
        return listOf("77.88.8.8") to emptyList<String>()
    }
}
