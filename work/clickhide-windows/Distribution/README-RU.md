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
