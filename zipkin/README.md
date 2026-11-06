# Zipkin

Система распределённой трассировки. В учебном проекте используется
in-memory storage: после перезапуска контейнера трейсы очищаются.

Запуск только Zipkin:

```bash
docker compose -f zipkin/docker-compose.yml up -d
```

В составе всего приложения Zipkin поднимается из корневого `docker-compose.yml`.

- UI: http://localhost:9411
- Collector endpoint: `http://localhost:9411/api/v2/spans`

Сервисы отправляют трейсы через Micrometer Tracing + Brave:

```yaml
management:
  zipkin:
    tracing:
      endpoint: ${ZIPKIN_ENDPOINT:http://localhost:9411/api/v2/spans}
```

Для просмотра откройте UI, выберите сервис (`front`, `gateway`, `accounts`,
`cash`, `transfer`, `notifications`) и нажмите **Run Query**.
