using System.Text.RegularExpressions;
using Microsoft.Extensions.Logging;

namespace YourVPN.NtfyLogger;

/// <summary>
/// Очищает логи от конфиденциальных данных (PII, пароли, токены) перед отправкой на ntfy сервер.
/// </summary>
public static class LogSanitizer
{
    private static readonly Regex PasswordRegex = new(
        @"(?i)(password|passwd|pwd|token|api[_-]?key|secret|authorization)\s*[=:]\s*(?<value>[^""'\s,;]+)",
        RegexOptions.Compiled);

    private static readonly Regex EmailRegex = new(
        @"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Z|a-z]{2,}\b",
        RegexOptions.Compiled);

    // Полный PEM-блок (заголовок + тело + подвал) целиком: иначе тело ключа утекает,
    // т.к. построчные правила его не ловят.
    private static readonly Regex PemBlockRegex = new(
        @"-----BEGIN [^\r\n]*-----[\s\S]*?-----END [^\r\n]*-----",
        RegexOptions.Compiled);

    private static readonly Regex MacAddressRegex = new(
        @"\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b",
        RegexOptions.Compiled);

    private static readonly Regex BearerTokenRegex = new(
        @"(?i)(bearer\s+)(?<token>[a-zA-Z0-9\-._~+/]+=*)",
        RegexOptions.Compiled);

    public static string Sanitize(string message)
    {
        if (string.IsNullOrEmpty(message))
            return message;

        // Полный PEM-блок — целиком, до построчных правил.
        message = PemBlockRegex.Replace(message, "***REDACTED_PEM***");

        // Маскировка паролей и токенов
        message = PasswordRegex.Replace(message, m =>
        {
            var key = m.Groups[1].Value;
            return $"{key}=***REDACTED***";
        });

        // Маскировка bearer токенов
        message = BearerTokenRegex.Replace(message, "bearer ***REDACTED***");

        // Маскировка email адресов (оставляем первые 3 символа)
        message = EmailRegex.Replace(message, match =>
        {
            var email = match.Value;
            var atIndex = email.IndexOf('@');
            if (atIndex > 3)
                return email.Substring(0, 3) + "***@" + email.Substring(atIndex + 1);
            return "***@***";
        });

        // NB: IP-адреса НЕ маскируем - серверные адреса нужны для диагностики.

        // Маскировка MAC-адресов
        message = MacAddressRegex.Replace(message, "***:**:**:**:**:**");

        // Маскировка номеров телефонов (российские +7 и другие)
        message = Regex.Replace(message, @"(?:(?:\+?\d{1,3}[-.\s]?)?\(?\d{3}\)?[-.\s]?\d{3}[-.\s]?\d{2}[-.\s]?\d{2})", "***REDACTED_PHONE***");

        return message;
    }

    public static string SanitizeLogLevel(LogLevel logLevel)
    {
        return logLevel switch
        {
            LogLevel.Trace => "TRACE",
            LogLevel.Debug => "DEBUG",
            LogLevel.Information => "INFO",
            LogLevel.Warning => "WARN",
            LogLevel.Error => "ERROR",
            LogLevel.Critical => "CRITICAL",
            LogLevel.None => "NONE",
            _ => "UNKNOWN"
        };
    }
}