# Сторонние компоненты ClickHide Windows 0.1.0

Официальные неизменённые исполняемые сборки:

| Компонент | Версия | Исходники / лицензия |
|---|---|---|
| sing-box | 1.14.4 | https://github.com/SagerNet/sing-box/tree/v1.14.4 · GPL-3.0-or-later |
| Xray-core | 26.10.21 | https://github.com/XTLS/Xray-core/tree/v26.10.21 · MPL-2.0 |
| Mieru | 3.39.0 | https://github.com/enfein/mieru/tree/v3.39.0 · GPL-3.0 |
| Cronet Go | 0d28acc44093 | https://github.com/SagerNet/cronet-go/tree/0d28acc44093 · GPL-3.0-or-later |
| NaiveProxy / Chromium | из официального sing-box ZIP | https://github.com/klzgrad/naiveproxy · BSD и лицензии сторонних библиотек Chromium |
| Wintun | из официального Xray ZIP | https://www.wintun.net/ · лицензия в Assets/licenses/xray-LICENSE-Wintun |
| .NET / WindowsDesktop | 10.0.14 | https://github.com/dotnet/runtime/tree/v10.0.14 · MIT / Third Party Notices |
| QRCoder | 1.8.1 | https://github.com/codebude/QRCoder · MIT |
| ZXing.Net | 0.16.11 | https://github.com/micjahn/ZXing.Net · Apache-2.0 |

Точные URL архивов SDK/ядер и контрольные суммы: `tools/dependencies.lock.json`.
Хеши DLL/EXE и `.srs` встроены в приложение и проверяются перед запуском.
Корневые сертификаты Windows не изменяются. Для NaiveProxy `libcronet.dll`
находится рядом с `sing-box.exe`, как требует официальная сборка.

Бинарные наборы российских адресов и доменов взяты без изменения из текущего
Android-проекта ClickHide. Источники: https://github.com/runetfreedom/russia-v2ray-rules-dat
и https://github.com/SagerNet/sing-geoip .
Проверяемые копии уже находятся в Assets/rules.

ClickHide — отдельное приложение. Ядра не модифицировались. В исходный архив
включены код интерфейса и запуска, скрипты сборки, конфигурация зависимостей,
публичный ключ проверки обновлений и локальные тесты. Приватный ключ автора
обновлений, пользовательские подписки и данные устройств туда не входят.
При публикации бинарной версии размещайте рядом соответствующий исходный архив.
