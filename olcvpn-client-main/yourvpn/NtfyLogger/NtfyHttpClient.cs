using System.Net.Http.Headers;
using System.Text;
using Microsoft.Extensions.Logging;
using YourVPN.NtfyLogger.Config;
using YourVPN.NtfyLogger.Models;

namespace YourVPN.NtfyLogger;

/// <summary>Итог одной попытки отправки в ntfy.</summary>
public enum SendOutcome
{
    /// <summary>2xx — запись отправлена.</summary>
    Success,

    /// <summary>Временная ошибка (сеть/таймаут/429/5xx) — повторить позже.</summary>
    Retryable,

    /// <summary>Постоянная ошибка (4xx) — повтор не поможет.</summary>
    Permanent
}

/// <summary>
/// HTTP клиент для отправки логов на ntfy.sh сервер.
/// ntfy API: POST message body, headers для Priority, Tags, Title, Authorization.
/// </summary>
public class NtfyHttpClient
{
    private readonly HttpClient _httpClient;
    private readonly NtfyConfig _config;
    private readonly ILogger<NtfyHttpClient> _logger;

    private static readonly Dictionary<LogLevel, int> PriorityMap = new()
    {
        { LogLevel.Trace, 1 },
        { LogLevel.Debug, 2 },
        { LogLevel.Information, 3 },
        { LogLevel.Warning, 4 },
        { LogLevel.Error, 5 },
        { LogLevel.Critical, 5 },
        { LogLevel.None, 3 }
    };

    private static readonly Dictionary<LogLevel, string> TagMap = new()
    {
        { LogLevel.Trace, "lady_beetle" },
        { LogLevel.Debug, "bug" },
        { LogLevel.Information, "information_source" },
        { LogLevel.Warning, "warning" },
        { LogLevel.Error, "rotating_light" },
        { LogLevel.Critical, "boom" },
        { LogLevel.None, "memo" }
    };

    public NtfyHttpClient(HttpClient httpClient, NtfyConfig config, ILogger<NtfyHttpClient> logger)
    {
        _httpClient = httpClient;
        _config = config;
        _logger = logger;
        _httpClient.Timeout = TimeSpan.FromSeconds(_config.RequestTimeoutSeconds);
    }

    public async Task<SendOutcome> SendLogAsync(NtfyLogEntry entry)
    {
        try
        {
            var sanitizedMessage = _config.SanitizeEnabled
                ? LogSanitizer.Sanitize(entry.Message)
                : entry.Message;

            var request = new HttpRequestMessage(HttpMethod.Post, _config.TopicUrl)
            {
                Content = new StringContent(sanitizedMessage, Encoding.UTF8, "text/plain")
            };

            // Priority header (1-5)
            var priority = PriorityMap.TryGetValue(entry.LogLevel, out var p) ? p : 3;
            if (priority >= 1 && priority <= 5)
            {
                request.Headers.Add("Priority", priority.ToString());
            }

            // Tags header (multiple allowed)
            var tag = TagMap.TryGetValue(entry.LogLevel, out var t) ? t : "memo";
            request.Headers.Add("Tags", tag);

            // Additional user tags
            if (entry.Tags != null)
            {
                foreach (var userTag in entry.Tags)
                {
                    request.Headers.Add("Tags", userTag);
                }
            }

            // Auth token
            if (!string.IsNullOrEmpty(_config.AuthToken))
            {
                request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", _config.AuthToken);
            }

            var response = await _httpClient.SendAsync(request);

            if (response.IsSuccessStatusCode)
            {
                _logger.LogTrace("Лог успешно отправлен на ntfy (priority={Priority})", priority);
                return SendOutcome.Success;
            }

            var status = (int)response.StatusCode;
            var responseBody = await response.Content.ReadAsStringAsync();

            // 429 (rate limit), 408 (timeout) и 5xx — временные: повторяем позже.
            // Прочие 4xx (400/401/403/404/413) — постоянные: повтор ничего не изменит.
            if (status == 408 || status == 429 || status >= 500)
            {
                _logger.LogWarning("Временная ошибка ntfy. Статус: {StatusCode}, ответ: {ResponseBody}",
                    response.StatusCode, responseBody);
                return SendOutcome.Retryable;
            }

            _logger.LogError("Постоянная ошибка ntfy (повтор бессмыслен). Статус: {StatusCode}, ответ: {ResponseBody}",
                response.StatusCode, responseBody);
            return SendOutcome.Permanent;
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при отправке лога на ntfy сервер");
            return SendOutcome.Retryable;
        }
    }

    /// <summary>
    /// Отправляет несколько логов последовательно (ntfy не поддерживает bulk API).
    /// </summary>
    public async Task<int> SendLogsAsync(IEnumerable<NtfyLogEntry> entries)
    {
        var sentCount = 0;
        foreach (var entry in entries)
        {
            if (await SendLogAsync(entry) == SendOutcome.Success)
            {
                sentCount++;
            }
            else
            {
                // Прерываем при первой ошибке, остальные останутся в очереди для retry
                break;
            }
        }
        return sentCount;
    }
}