# Windows 0.4.19 / 26

Загрузите `ClickHide-Windows-0419-update.zip` в `/root/` на сервер обновлений. Выполните от root с установленными Python 3 и OpenSSL.

```bash
set -e
cd /root
python3 -m zipfile -e ClickHide-Windows-0419-update.zip /root/
cd /root/clickhide-windows-0419
python3 publish.py publish --platform windows --dry-run
python3 publish.py publish --platform windows
python3 publish.py check --platform windows
```

Ожидаемый результат — `PASS windows 0.4.19`. В пакете есть подписанный манифест, архив приложения и установщик. Изменяется только канал Windows. При ручной установке выйдите из Click через значок в трее и запустите `ClickHide-0.4.19-windows-x64-setup.exe`.

## Архив инструкций

# Windows 0.4.1 / build 8: публикация

Загрузите `ClickHide-0.4.1-Windows-update.zip` в `/root/` сервера обновлений:

```bash
python3 -m zipfile -e /root/ClickHide-0.4.1-Windows-update.zip /root/
python3 /root/clickhide-windows-041/publish-all.py publish --platform windows
python3 /root/clickhide-windows-041/publish-all.py check --platform windows
```

ZIP, EXE Setup и подписанный latest.json уже внутри. Publisher проверяет
файлы и подпись до замены манифеста. Для проверки без публикации:

```bash
python3 /root/clickhide-windows-041/publish-all.py publish --platform windows --dry-run
```

В release.json только Windows. Android, сайт, бот, API и subpage не изменяются.
На ПК: «Выход» в трее старой версии, затем `ClickHide-0.4.1-windows-x64-setup.exe`.
Данные и HWID сохраняются. Приватный ключ на сервер не передаётся.

Канал: https://click.cs2-stats.ru/updates/windows/latest.json
Установщик: https://click.cs2-stats.ru/updates/windows/ClickHide-setup.exe

Публикация из чата не выполнялась. Сначала установщик/ZIP загружаются и
сверяются, затем атомарно меняется Windows manifest. Существующий Caddy
и TLS-настройки не меняются. Для проверки ECDSA на сервере нужен openssl.
