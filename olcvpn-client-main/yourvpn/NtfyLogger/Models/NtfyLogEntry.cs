using System.Text.Json.Serialization;

namespace YourVPN.NtfyLogger.Models;

/// <summary>
/// Запись лога в очереди на отправку
/// </summary>
public class NtfyLogEntry
{
    public int Id { get; set; }

    [JsonPropertyName("level")]
    public Microsoft.Extensions.Logging.LogLevel LogLevel { get; set; }

    [JsonPropertyName("message")]
    public string Message { get; set; } = "";

    [JsonPropertyName("timestamp")]
    public DateTime Timestamp { get; set; } = DateTime.UtcNow;

    [JsonPropertyName("tags")]
    public List<string>? Tags { get; set; }

    [JsonPropertyName("retryCount")]
    public int RetryCount { get; set; } = 0;
}