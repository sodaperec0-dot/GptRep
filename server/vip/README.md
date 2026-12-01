# Закрытая бета ReMesh VIP

Сервис предоставляет POST /v1/assist. Разместите service.py за HTTPS-прокси на своём домене. Пример запуска на Linux из этого каталога после установки gunicorn:

    gunicorn --bind 127.0.0.1:8080 --workers 2 --threads 4 --timeout 75 service:application

Передайте DEEPSEEK_API_KEY через менеджер секретов хостинга и REMESH_VIP_DB с постоянным путём к SQLite. Для команды выдачи укажите тот же REMESH_VIP_DB. Ограничьте доступ к файлу БД пользователем сервиса. Настройте лимит тела запроса 32 КБ на прокси. Не журналируйте содержимое запросов, приглашения и Authorization.

    python service.py --invite https://YOUR-DOMAIN --days 7 --daily-limit 20

Выдайте полученное персональное приглашение участнику приватно. Ссылка является пропуском на весь срок, в базе хранится SHA-256. Участник вставляет приглашение в приложении. До 20 обращений в сутки по UTC на пропуск по умолчанию, включая обращения с ошибкой провайдера после резервирования. Для отзыва удалите запись passes по digest. При смене модели задайте DEEPSEEK_MODEL. Платежи в бете отсутствуют.

## FirstVDS и diktan.ru

Для существующего HTTPS-сайта подготовлены deploy/remesh-vip.service и deploy/nginx-location.conf. Приложение обращается к точному пути /v1/assist. До подключения проверьте, что путь и порт 18743 свободны. Сервис использует собственную системную учётную запись через DynamicUser и постоянный StateDirectory. На Debian/Ubuntu нужны python3-venv, nginx и systemd.

1. Разместите service.py в /opt/remesh-vip, создайте там venv и установите gunicorn в это окружение.
2. Создайте /etc/remesh-vip.env с правами 0600 для root. Введите DEEPSEEK_API_KEY на сервере. Поместите unit в /etc/systemd/system, выполните systemctl daemon-reload и systemctl enable --now remesh-vip.
3. Подключите nginx-location.conf внутри действующего HTTPS-блока diktan.ru. Сохраните резервную копию конфига. После успешного nginx -t выполните systemctl reload nginx.
4. Выполните POST без Authorization на https://diktan.ru/v1/assist и проверьте HTTP 403. Затем выдайте пропуск от root и после выдачи назначьте владельца БД по каталогу службы:

       env REMESH_VIP_DB=/var/lib/remesh-vip/vip.sqlite3 /opt/remesh-vip/venv/bin/python /opt/remesh-vip/service.py --invite https://diktan.ru

       chown --reference=/var/lib/remesh-vip /var/lib/remesh-vip/vip.sqlite3

5. Проверьте один вопрос по приглашению на телефоне. Для отключения уберите точечный location, проверьте и перечитайте nginx, затем остановите remesh-vip.
