using Microsoft.Data.Sqlite;
using Microsoft.Extensions.Logging;
using YourVPN.NtfyLogger.Config;
using YourVPN.NtfyLogger.Models;

namespace YourVPN.NtfyLogger;

/// <summary>
/// Управляет очередью логов в SQLite. Thread-safe, открывает/закрывает соединение на каждую операцию.
/// </summary>
public class NtfyQueue : IDisposable
{
    private readonly string _connectionString;
    private readonly ILogger<NtfyQueue> _logger;
    private readonly NtfyConfig _config;
    private readonly object _initLock = new();
    private bool _initialized;

    public NtfyQueue(NtfyConfig config, ILogger<NtfyQueue> logger)
    {
        _config = config;
        _logger = logger;
        // Приводим путь к абсолютному и заранее создаём каталог: относительный путь писался бы в
        // рабочий каталог службы, а отсутствующий каталог валил бы открытие SQLite.
        var dbPath = Path.IsPathRooted(config.DatabasePath)
            ? config.DatabasePath
            : Path.Combine(AppContext.BaseDirectory, config.DatabasePath);
        var dbDir = Path.GetDirectoryName(dbPath);
        if (!string.IsNullOrEmpty(dbDir))
        {
            Directory.CreateDirectory(dbDir);
        }
        _connectionString = $"Data Source={dbPath};Mode=ReadWriteCreate;Cache=Shared";
        EnsureDatabaseInitialized();
    }

    private void EnsureDatabaseInitialized()
    {
        if (_initialized) return;

        lock (_initLock)
        {
            if (_initialized) return;

            using var connection = new SqliteConnection(_connectionString);
            connection.Open();

            using var command = connection.CreateCommand();
            command.CommandText = @"
                CREATE TABLE IF NOT EXISTS ntfy_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    level INTEGER NOT NULL,
                    message TEXT NOT NULL,
                    timestamp TEXT NOT NULL,
                    tags TEXT,
                    retry_count INTEGER DEFAULT 0,
                    next_retry_at TEXT,
                    created_at TEXT NOT NULL DEFAULT (datetime('now')),
                    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
                );

                CREATE INDEX IF NOT EXISTS idx_ntfy_logs_retry ON ntfy_logs(retry_count);
                CREATE INDEX IF NOT EXISTS idx_ntfy_logs_created ON ntfy_logs(created_at);
            ";
            command.ExecuteNonQuery();

            // Миграция для БД, созданных до появления backoff: колонки next_retry_at ещё нет.
            try
            {
                using var migrate = connection.CreateCommand();
                migrate.CommandText = "ALTER TABLE ntfy_logs ADD COLUMN next_retry_at TEXT";
                migrate.ExecuteNonQuery();
            }
            catch (SqliteException)
            {
                // Колонка уже существует — ожидаемо, ничего не делаем.
            }

            _initialized = true;
            _logger.LogTrace("База данных SQLite инициализирована: {Path}", _config.DatabasePath);
        }
    }

    public async Task<int> EnqueueAsync(LogLevel level, string message, List<string>? tags = null)
    {
        try
        {
            using var connection = new SqliteConnection(_connectionString);
            await connection.OpenAsync();

            using var command = connection.CreateCommand();
            command.CommandText = @"
                INSERT INTO ntfy_logs (level, message, timestamp, tags, retry_count)
                VALUES (@level, @message, @timestamp, @tags, 0)";

            command.Parameters.AddWithValue("@level", (int)level);
            command.Parameters.AddWithValue("@message", _config.SanitizeEnabled ? LogSanitizer.Sanitize(message) : message);
            command.Parameters.AddWithValue("@timestamp", DateTime.UtcNow.ToString("O"));
            command.Parameters.AddWithValue("@tags", tags != null ? string.Join(",", tags) : (object)DBNull.Value);

            await command.ExecuteNonQueryAsync();

            using var idCommand = connection.CreateCommand();
            idCommand.CommandText = "SELECT last_insert_rowid()";
            var id = Convert.ToInt32(await idCommand.ExecuteScalarAsync());

            _logger.LogTrace("Лог добавлен в очередь (id={Id})", id);
            return id;
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при добавлении лога в очередь");
            return -1;
        }
    }

    public async Task<List<NtfyLogEntry>> GetPendingEntriesAsync(int limit = 50)
    {
        try
        {
            var entries = new List<NtfyLogEntry>();

            using var connection = new SqliteConnection(_connectionString);
            await connection.OpenAsync();

            using var command = connection.CreateCommand();
            command.CommandText = @"
                SELECT id, level, message, timestamp, tags, retry_count
                FROM ntfy_logs
                WHERE retry_count < @maxRetries
                  AND (next_retry_at IS NULL OR next_retry_at <= @now)
                ORDER BY created_at ASC
                LIMIT @limit";

            command.Parameters.AddWithValue("@maxRetries", _config.MaxRetryAttempts);
            command.Parameters.AddWithValue("@now", DateTime.UtcNow.ToString("O"));
            command.Parameters.AddWithValue("@limit", limit);

            using var reader = await command.ExecuteReaderAsync();
            while (await reader.ReadAsync())
            {
                var entry = new NtfyLogEntry
                {
                    Id = reader.GetInt32(0),
                    LogLevel = (LogLevel)reader.GetInt32(1),
                    Message = reader.GetString(2),
                    Timestamp = DateTime.Parse(reader.GetString(3)),
                    Tags = reader.IsDBNull(4) ? null : reader.GetString(4).Split(',', StringSplitOptions.RemoveEmptyEntries).ToList(),
                    RetryCount = reader.GetInt32(5)
                };
                entries.Add(entry);
            }
            return entries;
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при получении логов из очереди");
            return new List<NtfyLogEntry>();
        }
    }

    /// <summary>
    /// Планирует следующую попытку: увеличивает счётчик и откладывает запись до
    /// <paramref name="nextRetryAt"/> (экспоненциальный backoff), чтобы при сбое сети/сервера
    /// не долбить ntfy каждые process-interval секунд.
    /// </summary>
    public async Task ScheduleRetryAsync(int id, int retryCount, DateTime nextRetryAt)
    {
        try
        {
            using var connection = new SqliteConnection(_connectionString);
            await connection.OpenAsync();

            using var command = connection.CreateCommand();
            command.CommandText = @"
                UPDATE ntfy_logs
                SET retry_count = @retryCount, next_retry_at = @nextRetryAt, updated_at = datetime('now')
                WHERE id = @id";

            command.Parameters.AddWithValue("@retryCount", retryCount);
            command.Parameters.AddWithValue("@nextRetryAt", nextRetryAt.ToUniversalTime().ToString("O"));
            command.Parameters.AddWithValue("@id", id);

            await command.ExecuteNonQueryAsync();
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при обновлении retry count для id={Id}", id);
        }
    }

    public async Task DeleteEntryAsync(int id)
    {
        try
        {
            using var connection = new SqliteConnection(_connectionString);
            await connection.OpenAsync();

            using var command = connection.CreateCommand();
            command.CommandText = "DELETE FROM ntfy_logs WHERE id = @id";
            command.Parameters.AddWithValue("@id", id);

            await command.ExecuteNonQueryAsync();
            _logger.LogTrace("Обработанный лог удален из очереди (id={Id})", id);
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при удалении лога id={Id}", id);
        }
    }

    public async Task<int> CleanOldEntriesAsync(TimeSpan maxAge)
    {
        try
        {
            using var connection = new SqliteConnection(_connectionString);
            await connection.OpenAsync();

            using var command = connection.CreateCommand();
            command.CommandText = @"
                DELETE FROM ntfy_logs
                WHERE created_at < datetime('now', '-' || @maxAgeMinutes || ' minutes')";

            command.Parameters.AddWithValue("@maxAgeMinutes", maxAge.TotalMinutes);

            var rowsAffected = await command.ExecuteNonQueryAsync();
            if (rowsAffected > 0)
            {
                _logger.LogDebug("Удалено {Count} старых записей из очереди", rowsAffected);
            }
            return rowsAffected;
        }
        catch (Exception ex)
        {
            _logger.LogError(ex, "Ошибка при очистке старых записей");
            return 0;
        }
    }

    public void Dispose()
    {
        // Ничего не делаем, соединения создаются и закрываются на каждой операции
    }
}