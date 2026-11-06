# Prometheus

Prometheus собирает метрики Spring Boot Actuator с endpoint
`/actuator/prometheus` у всех сервисов и фронта.

## Запуск

В составе всего приложения:

```bash
docker compose up -d prometheus
```

Только Prometheus (из корня проекта):

```bash
docker run --rm -p 9090:9090 \
  -v "$PWD/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
  -v "$PWD/prometheus/rules:/etc/prometheus/rules:ro" \
  prom/prometheus:v2.55.1
```

- UI: http://localhost:9090
- Targets: http://localhost:9090/targets
- Alerts: http://localhost:9090/alerts
- Rules: http://localhost:9090/rules

## Что собирается

- HTTP-метрики: `http_server_requests_seconds_count`, `_sum`, `_bucket`;
- JVM: `jvm_memory_used_bytes`, `process_cpu_usage`, `system_cpu_usage`,
  `jvm_gc_pause_seconds_*`, `jvm_threads_live_threads`;
- HikariCP: `hikaricp_connections_*`;
- бизнес-метрики:
  - `bank_cash_withdraw_failures_total{login}`;
  - `bank_transfer_failures_total{sender,recipient}`;
  - `bank_notifications_failures_total{login}`.

## Алерты

Файл `rules/alerts.yml` содержит алерты:

| Алерт | Условие |
|---|---|
| `BankHigh5xxRate` | доля 5xx больше 5% |
| `BankHighP95Latency` | p95 HTTP latency больше 1 c |
| `BankCashWithdrawFailures` | больше 5 неуспешных снятий за 5 минут |
| `BankTransferFailures` | больше 5 неуспешных переводов за 5 минут |
| `BankNotificationFailures` | есть неуспешные уведомления |
| `BankServiceDown` | target недоступен более 2 минут |

Алерты отображаются в Prometheus UI. Alertmanager в учебном проекте не
подключается: задача требует настроить пороговые алерты, а не внешнюю доставку.

## Локальный запуск JAR

Если сервисы запущены на хосте, используйте `prometheus-local.yml` и добавьте
Prometheus-контейнеру доступ к хосту:

```bash
docker run --rm -p 9090:9090 --add-host=host.docker.internal:host-gateway \
  -v "$PWD/prometheus/prometheus-local.yml:/etc/prometheus/prometheus.yml:ro" \
  -v "$PWD/prometheus/rules:/etc/prometheus/rules:ro" \
  prom/prometheus:v2.55.1
```
