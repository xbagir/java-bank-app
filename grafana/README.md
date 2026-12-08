# Grafana

Grafana визуализирует метрики Prometheus. Datasource и дашборды
провижинятся автоматически при старте контейнера.

- UI: http://localhost:3000
- Логин/пароль по умолчанию: `admin` / `admin`
- Datasource: `Prometheus` (`http://prometheus:9090`)

## Дашборды

| UID | Файл | Содержимое |
|---|---|---|
| `bank-http` | `dashboards/bank-http.json` | RPS, 4xx, 5xx, p50/p95/p99, топ endpoints |
| `bank-jvm` | `dashboards/bank-jvm.json` | heap/non-heap, CPU, GC, threads, HikariCP |
| `bank-business` | `dashboards/bank-business.json` | неуспешные снятия, переводы и уведомления |

Дашборды лежат в папке **Bank**.

## Запуск

В составе всего приложения:

```bash
docker compose up -d grafana
```

Grafana зависит от Prometheus. Если Prometheus ещё не поднят, запустите его
первым или используйте общий `docker compose up -d`.

Проверка provisioning:

```bash
curl -s http://localhost:3000/api/health
```

## Изменение дашбордов

Дашборды провижинятся из файлов. Правки, сделанные в UI, не сохраняются в Git.
Экспортируйте JSON из Grafana и положите его в `grafana/dashboards/`.
