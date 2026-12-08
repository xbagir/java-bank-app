# ELK

Стек Elasticsearch + Logstash + Kibana собирает JSON-логи всех сервисов и
фронта.

- Elasticsearch: http://localhost:9200
- Logstash TCP input: `localhost:5000`
- Kibana: http://localhost:5601

## Как устроен поток

```text
Spring Boot (Logback + LogstashEncoder)
        │  TCP 5000, JSON lines
        ▼
     Logstash
        │  Elasticsearch output
        ▼
  Elasticsearch  ──►  Kibana (Discover, index pattern bank-logs-*)
```

## Формат логов

Каждая строка — JSON. Основные поля:

| Поле | Назначение |
|---|---|
| `@timestamp` | время события |
| `level` | `INFO`, `WARN`, `ERROR`, `DEBUG` |
| `service` | имя приложения |
| `logger_name` | класс-источник |
| `thread_name` | поток |
| `message` | сообщение |
| `traceId`, `spanId` | корреляция с Zipkin |
| `stack_trace` | stack trace для ошибок |

`traceId` и `spanId` попадают в MDC автоматически благодаря Micrometer
Tracing; LogstashEncoder включает их в JSON.

## Запуск

В составе всего приложения:

```bash
docker compose up -d elasticsearch logstash kibana
```

Проверка Elasticsearch:

```bash
curl -s http://localhost:9200/_cluster/health?pretty
```

## Kibana

Импорт data view и сохранённого поиска:

```bash
./elk/kibana/import-saved-objects.sh
```

После импорта:

1. Откройте http://localhost:5601.
2. Перейдите в **Discover**.
3. Выберите data view `bank-logs-*`.
4. Для поиска по конкретному трейсу используйте KQL:
   `traceId : "ваш-trace-id"`.

## Конфигурационные файлы

- `elasticsearch/elasticsearch.yml` — single-node, security выключена для
  локального учебного запуска.
- `logstash/config/logstash.yml` — настройки Logstash.
- `logstash/pipeline/logstash.conf` — TCP input, фильтры и Elasticsearch output.
- `kibana/kibana.yml` — подключение Kibana к Elasticsearch.
- `kibana/saved-objects.ndjson` — data view и saved search.
