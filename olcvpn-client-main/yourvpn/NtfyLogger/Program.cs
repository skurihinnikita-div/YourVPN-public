using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;
using YourVPN.NtfyLogger.Config;

namespace YourVPN.NtfyLogger;

/// <summary>
/// Точка входа для Windows-сервиса ntfy logger.
/// Настраивает DI, конфигурацию и запускает фоновый сервис.
/// </summary>
public class Program
{
    public static async Task<int> Main(string[] args)
    {
        using IHost host = Host.CreateDefaultBuilder(args)
            .UseWindowsService()
            .ConfigureAppConfiguration((context, config) =>
            {
                config.AddJsonFile("appsettings.json", optional: false, reloadOnChange: true);
                if (context.HostingEnvironment.IsDevelopment())
                {
                    config.AddJsonFile("appsettings.Development.json", optional: true);
                }
            })
            .ConfigureServices((context, services) =>
            {
                var ntfyConfig = context.Configuration.Get<NtfyConfig>() ?? new NtfyConfig();

                services.AddSingleton(ntfyConfig);
                services.AddSingleton<NtfyQueue>();
                services.AddHttpClient<NtfyHttpClient>();
                services.AddHostedService<NtfyBackgroundService>();
            })
            .ConfigureLogging(logging =>
            {
                logging.ClearProviders();
                logging.AddConsole();
                logging.AddDebug();
            })
            .Build();

        await host.RunAsync();
        return 0;
    }
}