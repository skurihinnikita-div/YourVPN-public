using System.Text.Json.Serialization;

namespace YourVPN.NtfyLogger.Config;

public class NtfyConfig
{
    [JsonPropertyName("baseUrl")]
    public string BaseUrl { get; set; } = "https://ntfy.sh";

    [JsonPropertyName("topic")]
    public string Topic { get; set; } = "";

    [JsonPropertyName("authToken")]
    public string AuthToken { get; set; } = "";

    [JsonPropertyName("minLogLevel")]
    public string MinLogLevel { get; set; } = "Warning";

    [JsonPropertyName("sanitizeEnabled")]
    public bool SanitizeEnabled { get; set; } = true;

    [JsonPropertyName("enabled")]
    public bool Enabled { get; set; } = true;

    [JsonPropertyName("minSendIntervalMinutes")]
    public int MinSendIntervalMinutes { get; set; } = 30;

    [JsonPropertyName("processIntervalSeconds")]
    public int ProcessIntervalSeconds { get; set; } = 30;

    [JsonPropertyName("batchSize")]
    public int BatchSize { get; set; } = 10;

    [JsonPropertyName("maxRetryAttempts")]
    public int MaxRetryAttempts { get; set; } = 5;

    [JsonPropertyName("requestTimeoutSeconds")]
    public int RequestTimeoutSeconds { get; set; } = 10;

    // Абсолютный путь по умолчанию: относительный “ntfy_logs.db” писался бы в рабочий каталог
    // службы (меняется между запусками/сессиями) и мог быть недоступен по правам. ProgramData
    // стабилен для службы LocalSystem и совпадает с общепринятым местом данных приложения.
    [JsonPropertyName("databasePath")]
    public string DatabasePath { get; set; } = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.CommonApplicationData),
        "your_vpn",
        "ntfy_logs.db");

    public string TopicUrl => $"{BaseUrl.TrimEnd('/')}/{Topic}";
}