# Локальные российские rule-set

В ClickHide 0.11.3 здесь уже находятся **оба настоящих бинарных файла**, сохранённые из 0.11.2. Для их обновления:

- `geoip-ru.srs`: https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geoip/geoip-ru.srs
- `geosite-category-ru.srs`: https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geosite/geosite-category-ru.srs
- Альтернативный GeoIP: https://raw.githubusercontent.com/SagerNet/sing-geoip/rule-set/geoip-ru.srs

Скачайте бинарные файлы по прямым ссылкам. Не сохраняйте HTML-страницу GitHub вместо набора и не переименовывайте `.dat`/`.json` в `.srs`. В ветке release runetfreedom используйте именно папки sing-box/rule-set-geoip и sing-box/rule-set-geosite. Для прямого доступа нужны российские категории, а не списки блокировок ru-blocked.

В APK и исходники этого выпуска включены geoip-ru.srs (106191 байт) и geosite-category-ru.srs (8687 байт). Код приложения их не скачивает. При отсутствии, ошибке копирования или отказе проверки libbox обход отключается для этого запуска, обычный VPN продолжает работать; причина попадает в предупреждение журнала.

При старте с включённой настройкой оба файла копируются в приватный filesDir/rules. Маркер версии APK и времени установки предотвращает повторное копирование при каждом подключении и заменяет старую версию при обновлении приложения. Полный сброс удаляет копии, следующее включение создаёт их из assets снова. Резервная копия хранит только переключатель, без путей конкретного телефона и бинарных наборов.

После добавления/обновления наборов пересоберите APK и проверьте конфигурацию реальным libbox. Учитывайте условия лицензий выбранного источника при распространении.
