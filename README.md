<p align="center">
  <img src="olcvpn-client-main/icon/your_vpn.png" alt="Your VPN" width="128">
</p>

<h1 align="center">Your VPN</h1>

<p align="center">
  <b>VLESS, AmneziaWG, WDTT и другие протоколы в одном клиенте для Android и Windows.</b><br>
  Один тап — и вы в сети. Подписки, пинг, раздельное туннелирование и обходные транспорты из коробки.
</p>

<p align="center">
  <a href="https://your-vpn.website.yandexcloud.net/"><b>Скачать и узнать больше на сайте</b></a>
  &nbsp;·&nbsp;
  <a href="https://t.me/VPN_onlimbot"><b>Telegram-бот VPN_onlimbot</b></a>
</p>

<p align="center">
  <a href="https://github.com/skurihinnikita-div/YourVPN-public/actions/workflows/android-apk.yml"><img src="https://github.com/skurihinnikita-div/YourVPN-public/actions/workflows/android-apk.yml/badge.svg" alt="Android APK"></a>
  <a href="https://github.com/skurihinnikita-div/YourVPN-public/actions/workflows/windows-desktop.yml"><img src="https://github.com/skurihinnikita-div/YourVPN-public/actions/workflows/windows-desktop.yml/badge.svg" alt="Windows desktop"></a>
</p>

<p align="center">
  <img src="tools/s3-site/screenshots/app-main-1.5.6.jpg" alt="Главный экран Your VPN" width="240">
  <img src="tools/s3-site/screenshots/app-2.jpg" alt="Настройки приложения Your VPN" width="160">
</p>

> **Your VPN — это переработанный форк приложения [Yptun](https://github.com/yanisplugg/yptun).**
> Оригинальный проект: https://github.com/yanisplugg/yptun

---

## О приложении

**Your VPN** — клиент для Android и Windows, который подключает к сети в один тап и помогает держать соединение стабильным в любой сети. Добавьте ссылку на подписку или файл конфигурации — список серверов появится автоматически, с флагами, адресами и задержкой.

Приложение разрабатывается для **VPN-сервиса**: подписка, доступ и конфигурации выдаются через Telegram-бота **[VPN_onlimbot](https://t.me/VPN_onlimbot)**. Откройте бота, получите ссылку на подписку и вставьте её в приложение.

Внутри несколько протоколов и движков (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard/AmneziaWG и обходные транспорты для нестабильных сетей), автоматический подбор самого быстрого сервера по пингу и гибкие правила: какие сайты и приложения идут через VPN, а какие — напрямую.

## Возможности

- **Один тап для подключения.** Крупная кнопка со статусом, таймером сессии и пингом сервера.
- **Подписки.** Вставьте ссылку — серверы обновляются сами; есть и ручное обновление.
- **Проверка пинга и «Авто».** Замер задержки всех серверов и автоподключение к быстрому.
- **Много протоколов.** VLESS, VMess, Trojan, Shadowsocks, Hysteria2, WireGuard/AmneziaWG и обходные транспорты.
- **Правила маршрутизации.** Раздельное туннелирование: что идёт через VPN, а что — напрямую.
- **Два режима на Windows.** Системный прокси (без прав администратора) или TUN-туннель.
- **Автозапуск и тихий старт** на Windows.
- **Много языков.** Русский, английский и другие.

## Платформы

| Платформа | Статус | Режимы |
| --- | --- | --- |
| Android | Поддерживается | TUN, прокси, раздельное туннелирование |
| Windows x64 | Поддерживается | Системный прокси, TUN |
| iOS, Linux | Не входят в релизную сборку | — |

## Загрузка

Актуальные сборки и инструкции по установке — на сайте:

**[https://your-vpn.website.yandexcloud.net/](https://your-vpn.website.yandexcloud.net/)**

Подписка и доступ выдаются через Telegram-бота **[VPN_onlimbot](https://t.me/VPN_onlimbot)**.

Промежуточные сборки также публикуются в артефактах GitHub Actions:

- Android: `Android APK` → артефакт `your-vpn-android-*` (debug и release, все ABI).
- Windows: `Windows desktop` → артефакт `yourvpn-windows-x64` (installer и portable).

Если Android пишет «установка заблокирована» — разрешите установку из неизвестного источника для браузера или файлового менеджера. На Windows SmartScreen может предупредить при запуске установщика — нажмите «Подробнее» → «Всё равно запустить».

## Происхождение

This project is a reworked fork of the **Yptun** application.

- **Оригинал:** [github.com/yanisplugg/yptun](https://github.com/yanisplugg/yptun)
- Your VPN перерабатывает и развивает кодовую базу оригинального проекта: Android/Windows-клиент, поддержка подписок и дополнительные протоколы.
- Лицензия и авторство оригинального проекта сохраняются (см. раздел «Лицензия»).

## Лицензия

Проект распространяется под лицензией **MIT**. Текст лицензии — в файле [`olcvpn-client-main/yourvpn/LICENSE`](olcvpn-client-main/yourvpn/LICENSE).

Copyright (c) 2026 alananisimov — оригинальный проект Yptun.

## Важно

Автор ничего не продаёт. Не продаются приложение, доступ, конфигурации, подписки или услуги поддержки. Возможен только добровольный донат.

Программное обеспечение предоставляется для разработки, тестирования и исследований, без каких-либо гарантий. Пользователь самостоятельно отвечает за соблюдение применимого законодательства.
