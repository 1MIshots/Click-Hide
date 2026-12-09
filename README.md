# ClickHide

Исходный код клиентов ClickHide. Android и Windows собраны в одном репозитории и выпускаются независимо.

| Клиент | Исходники | Текущая версия |
| --- | --- | --- |
| Android | [work/aster](work/aster) | [0.12.9 (74)](https://github.com/1MIshots/Click-Hide/releases/tag/android-v0.12.9) |
| Windows | [work/clickhide-windows](work/clickhide-windows) | [0.4.14 (21)](https://github.com/1MIshots/Click-Hide/releases/tag/windows-v0.4.14) |

## Локальная сборка

Android требует JDK 17, Android SDK 36, Build Tools 36.1.0 и NDK 29.0.14206865. На Windows запустите из PowerShell 7 в каталоге `work/aster`:

```powershell
.\bootstrap.ps1
.\gradlew.bat assembleDirectDebug
```

На Windows для сборки настольного клиента нужны PowerShell 7 и Python 3.12+. Из каталога `work/clickhide-windows`:

```powershell
.\build.ps1 -Test
```

Скрипты сборки загружают закреплённые версии зависимостей и проверяют их контрольные суммы. Для сборки установщика Windows скрипту `build-setup.ps1` нужен подписанный манифест для ZIP, полученного из `build.ps1`. Релизная подпись выполняется в отдельной среде.

Правила выпуска описаны в [AGENTS.md](AGENTS.md). У каждого клиента есть файл LICENSE.
