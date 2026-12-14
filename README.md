# Olcbox (your_vpn)

Kotlin Multiplatform + Compose VPN client for Android, iOS, macOS, Windows and Linux.

See `olcvpn-client-main/yourvpn/` for the actual project (sharedUI, androidApp, desktopApp).

## Quick links

- Project README: `olcvpn-client-main/yourvpn/README.MD`
- Developer commands: AGENTS.md
- Native assets / Go cores: see AGENTS.md

## Status

Alpha. Not intended for production use.

## Сборки через GitHub Actions

Сборки выполняются на серверах GitHub, а не на локальном компьютере. Откройте вкладку **Actions**,
выберите нужный workflow и нажмите **Run workflow**:

- **Android APK** — отладочная APK; также запускается автоматически при изменениях исходников на `main`.
- **Windows desktop** — установщик и portable-сборка для x64 и ARM64; без настроенного SignPath файлы не подписаны.
- **Linux .deb desktop** — `.deb` и AppImage для amd64 и arm64.
- **iOS** — неподписанный `.ipa`; подпись и публикация в TestFlight требуют настроенных Apple-секретов.

Готовый файл скачивается со страницы завершённого запуска в разделе **Artifacts**. Артефакты
хранятся 30 дней (для неподписанной промежуточной Windows-сборки — 7 дней).

Android workflow собирает отладочную APK без релизного ключа. Если приложение с тем же
идентификатором уже установлено с другой подписью, Android не установит APK поверх него: потребуется
удалить прежнюю версию либо настроить сборку с прежним ключом. Приватный ключ нельзя добавлять
в репозиторий.
