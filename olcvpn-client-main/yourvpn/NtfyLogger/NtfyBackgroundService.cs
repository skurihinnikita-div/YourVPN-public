using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;
using YourVPN.NtfyLogger.Config;

namespace YourVPN.NtfyLogger;

/// <summary>
/// Фоновый сервис для периодической обработки очереди логов и отправки их на ntfy сервер.
/// Реализует минимальный интервал между отправками (по умолчанию 30 мин) и очистку после успеха.
/// </summary>
public class NtfyBackgroundService : BackgroundService
{
    private readonly ILogger<NtfyBackgroundService> _logger;
    private readonly IServiceProvider _serviceProvider;
    private readonly NtfyConfig _config;
    private readonly string _lastSendFile;
    private DateTime _lastSuccessfulSend = DateTime.MinValue;

    public NtfyBackgroundService(
        ILogger<NtfyBackgroundService> logger,
        IServiceProvider serviceProvider,
        NtfyConfig config)
    {
        _logger = logger;
        _serviceProvider = serviceProvider;
        _config = config;

        // Метку последней успешной отправки персистим рядом с БД: иначе после рестарта службы
        // троттлинг сбрасывался и логи уходили сразу при первом тике.
        var dbDir = Path.GetDirectoryName(config.DatabasePath);
        _lastSendFile = Path.Combine(
            string.IsNullOrEmpty(dbDir) ? AppContext.BaseDirectory : dbDir,
            "last_send.txt");
        _lastSuccessfulSend = LoadLastSuccessfulSend();
    }

    private DateTime LoadLastSuccessfulSend()
    {
        try
        {
            if (File.Exists(_lastSendFile) &&
                DateTime.TryParse(
                    File.ReadAllText(_lastSendFile).Trim(),
                    System.Globalization.CultureInfo.InvariantCulture,
                    System.Globalization.DateTimeStyles.RoundtripKind,
                    out var parsed))
            {
                return parsed.ToUniversalTime();
            }
        }
        catch (Exception ex)
        {
            _logger.LogDebug(ex, "Не удалось прочитать метку последней отправки");
        }
        return DateTime.MinValue;
    }

    private void SaveLastSuccessfulSend()
    {
        try
        {
            var dir = Path.GetDirectoryName(_lastSendFile);
            if (!string.IsNullOrEmpty(dir))
            {
                Directory.CreateDirectory(dir);
            }
            File.WriteAllText(_lastSendFile, _lastSuccessfulSend.ToString("O"));
        }
        catch (Exception ex)
        {
            _logger.LogDebug(ex, "Не удалось сохранить метку последней отправки");
        }
    }

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        _logger.LogInformation("Фоновый сервис ntfy logger запущен. Интервал проверки: {Interval}с, мин. интервал отправки: {MinInterval} мин",
            _config.ProcessIntervalSeconds, _config.MinSendIntervalMinutes);

        using var timer = new PeriodicTimer(TimeSpan.FromSeconds(_config.ProcessIntervalSeconds));

        while (!stoppingToken.IsCancellationRequested &&
               await timer.WaitForNextTickAsync(stoppingToken))
        {
            try
            {
                await ProcessQueueIfAllowedAsync(stoppingToken);
                await CleanOldLogsAsync(stoppingToken);
            }
            catch (OperationCanceledException)
            {
                break;
            }
            catch (Exception ex)
            {
                _logger.LogError(ex, "Неожиданная ошибка при обработке очереди логов");
            }
        }

        _logger.LogInformation("Фоновый сервис ntfy logger остановлен");
    }

    /// <summary>
    /// Внешний триггер для отправки при переподключении VPN.
    /// Отправляет, только если с последней успешной отправки прошло не меньше
    /// <see cref="NtfyConfig.MinSendIntervalMinutes"/> минут (иначе пропускает, чтобы не спамить ntfy).
    /// </summary>
    public async Task TriggerSendOnReconnectAsync(CancellationToken cancellationToken = default)
    {
        if (!_config.Enabled)
            return;

        var timeSinceLastSend = DateTime.UtcNow - _lastSuccessfulSend;
        if (timeSinceLastSend < TimeSpan.FromMinutes(_config.MinSendIntervalMinutes))
        {
            _logger.LogDebug("Пропуск отправки при переподключении: с последней отправки прошло {Minutes} мин (мин. {Required} мин)",
                timeSinceLastSend.TotalMinutes, _config.MinSendIntervalMinutes);
            return;
        }

        _logger.LogInformation("Запуск отправки логов по триггеру переподключения VPN");
        await ProcessQueueAsync(cancellationToken);
    }

    private async Task ProcessQueueIfAllowedAsync(CancellationToken cancellationToken)
    {
        var timeSinceLastSend = DateTime.UtcNow - _lastSuccessfulSend;
        if (timeSinceLastSend < TimeSpan.FromMinutes(_config.MinSendIntervalMinutes))
        {
            _logger.LogTrace("Пропуск тика: с последней успешной отправки прошло {Minutes:F1} мин (мин. {Required} мин)",
                timeSinceLastSend.TotalMinutes, _config.MinSendIntervalMinutes);
            return;
        }

        await ProcessQueueAsync(cancellationToken);
    }

    private async Task ProcessQueueAsync(CancellationToken cancellationToken)
    {
        using var scope = _serviceProvider.CreateScope();
        var queue = scope.ServiceProvider.GetRequiredService<NtfyQueue>();
        var httpClient = scope.ServiceProvider.GetRequiredService<NtfyHttpClient>();

        if (!_config.Enabled)
            return;

        var entries = await queue.GetPendingEntriesAsync(_config.BatchSize);
        if (entries.Count == 0)
        {
            _logger.LogTrace("Очередь логов пуста");
            return;
        }

        _logger.LogInformation("Обрабатывается {Count} логов из очереди", entries.Count);

        var sentCount = 0;
        foreach (var entry in entries)
        {
            if (cancellationToken.IsCancellationRequested)
                break;

            var outcome = await httpClient.SendLogAsync(entry);

            switch (outcome)
            {
                case SendOutcome.Success:
                    await queue.DeleteEntryAsync(entry.Id);
                    sentCount++;
                    break;

                case SendOutcome.Permanent:
                    // 4xx (кроме 408/429): повтор ничего не изменит — помечаем запись исчерпанной,
                    // чтобы она выпала из выборки (retry_count < maxRetries) и не крутилась вечно.
                    await queue.ScheduleRetryAsync(
                        entry.Id, _config.MaxRetryAttempts, DateTime.UtcNow.AddYears(1));
                    _logger.LogError(
                        "Лог (id={Id}) отклонён сервером (постоянная ошибка), снят с повторной отправки",
                        entry.Id);
                    break;

                default: // SendOutcome.Retryable
                    var newRetryCount = entry.RetryCount + 1;
                    // Экспоненциальный backoff: 30s, 60s, 120s … с потолком 15 минут.
                    var delaySeconds = Math.Min(30.0 * Math.Pow(2, entry.RetryCount), 900.0);
                    await queue.ScheduleRetryAsync(
                        entry.Id, newRetryCount, DateTime.UtcNow.AddSeconds(delaySeconds));
                    _logger.LogWarning(
                        "Лог (id={Id}) не отправлен, попытка {RetryCount}/{MaxRetries}, следующий через {Delay:F0}с",
                        entry.Id, newRetryCount, _config.MaxRetryAttempts, delaySeconds);
                    break;
            }

            await Task.Delay(100, cancellationToken);
        }

        if (sentCount > 0)
        {
            _lastSuccessfulSend = DateTime.UtcNow;
            SaveLastSuccessfulSend();
            _logger.LogInformation("Успешно отправлено {SentCount} логов. Следующая отправка не ранее чем через {Minutes} мин",
                sentCount, _config.MinSendIntervalMinutes);
        }
    }

    private async Task CleanOldLogsAsync(CancellationToken cancellationToken)
    {
        try
        {
            using var scope = _serviceProvider.CreateScope();
            var queue = scope.ServiceProvider.GetRequiredService<NtfyQueue>();
            var maxAge = TimeSpan.FromHours(24);
            await queue.CleanOldEntriesAsync(maxAge);
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при очистке старых логов");
        }
    }
}