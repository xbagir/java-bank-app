# Bank App — микросервисное приложение «Банк»

Учебное приложение на Java 21 / Spring Boot 3.5 / Spring Cloud 2025.
Пользователь входит через Keycloak, редактирует профиль, пополняет и снимает деньги,
переводит средства другому клиенту.

## Как устроено

- `front` — HTML-интерфейс, OAuth2 Authorization Code Flow.
- `gateway` — единая точка входа, проверка JWT и маршрутизация в сервисы.
- `accounts` — профиль, баланс и внутренние операции со счётом.
- `cash` — пополнение и снятие наличных.
- `transfer` — переводы между счетами.
- `notifications` — Kafka-консьюмер уведомлений без бизнес-HTTP API; Actuator/Prometheus — на management-порту 8085.
- `discovery-server` и `config-server` — Eureka и внешняя конфигурация.

Cash и Transfer вызывают Accounts по REST с Client Credentials. Уведомления
Accounts, Cash и Transfer передают через Transactional Outbox в Kafka topic
`bank.notifications`, откуда их читает Notifications.

### Модули

| Модуль | Назначение | Порт |
|---|---|---:|
| `discovery-server` | Eureka Server | 8761 |
| `config-server` | Spring Cloud Config Server, native-профиль | 8888 |
| `gateway` | Spring Cloud Gateway, JWT, Circuit Breaker | 8081 |
| `front` | Spring MVC + Thymeleaf, OAuth2 Login | 8080 |
| `accounts` | аккаунты, баланс, профиль | 8082 |
| `cash` | пополнение и снятие | 8083 |
| `transfer` | переводы | 8084 |
| `notifications` | Kafka-консьюмер, лог и БД | 8085 (только management) |

## Наблюдаемость

```mermaid
flowchart LR
    U[Пользователь] --> F[front]
    F --> G[gateway]
    G --> A[accounts]
    G --> C[cash]
    G --> T[transfer]
    A --> DB[(PostgreSQL)]
    C --> DB
    T --> DB
    A --> K[(Kafka)]
    C --> K
    T --> K
    K --> N[notifications]
    N --> DB
    F -. трассы .-> Z[Zipkin]
    G -. трассы .-> Z
    A -. трассы .-> Z
    C -. трассы .-> Z
    T -. трассы .-> Z
    N -. трассы .-> Z
    ZP[Prometheus] -. scrape /actuator/prometheus .-> F
    ZP -. scrape .-> G
    ZP -. scrape .-> A
    ZP -. scrape .-> C
    ZP -. scrape .-> T
    ZP -. scrape .-> N
    ZP --> GR[Grafana]
    F -. JSON-логи .-> L[Logstash]
    G -. JSON-логи .-> L
    A -. JSON-логи .-> L
    C -. JSON-логи .-> L
    T -. JSON-логи .-> L
    N -. JSON-логи .-> L
    L --> ES[(Elasticsearch)]
    ES --> KB[Kibana]
```

Конфигурации инфраструктуры лежат в отдельных подпроектах:

```text
zipkin/       — in-memory Zipkin
prometheus/   — scrape-конфиг и правила алертов
grafana/      — datasource и дашборды
elk/          — Elasticsearch, Logstash, Kibana и saved objects
```

### Трейсинг

- Micrometer Observation + Micrometer Tracing Bridge Brave + Zipkin Reporter.
- Propagate-формат: B3 multi-header (`X-B3-TraceId`, `X-B3-SpanId`,
  `X-B3-ParentSpanId`, `X-B3-Sampled`).
- Front создаёт корневой trace, Gateway и сервисы продолжают его.
- Трассируются:
  - входящие и исходящие HTTP-запросы;
  - JDBC-запросы (`datasource-micrometer`);
  - отправка и получение сообщений Kafka.
- Kafka-span публикации outbox-события продолжает trace исходного
  HTTP-запроса: `traceId`/`spanId` сохраняются в outbox и восстанавливаются
  в `OutboxPublisher`.
- Все сервисы отправляют spans на `http://zipkin:9411/api/v2/spans`
  (локально — `http://localhost:9411/api/v2/spans`).

Проверка: откройте http://localhost:9411, выберите сервис `front` и нажмите
**Run Query**. В трейсе должны быть видны Gateway, сервис, БД и Kafka.

### Метрики

Каждый сервис и фронт отдают `/actuator/prometheus`:

- HTTP: RPS, 4xx, 5xx, p50/p95/p99;
- JVM: память, CPU, GC, потоки;
- HikariCP;
- Spring Boot / Kafka / JDBC метрики.

Кастомные бизнес-метрики:

| Метрика | Теги | Смысл |
|---|---|---|
| `bank_cash_withdraw_failures_total` | `login` | неуспешные попытки снятия наличных |
| `bank_transfer_failures_total` | `sender`, `recipient` | неуспешные переводы |
| `bank_notifications_failures_total` | `login` | невозможность отправить уведомление |

Проверка:

```bash
curl -s http://localhost:8083/actuator/prometheus | grep bank_cash
curl -s http://localhost:8084/actuator/prometheus | grep bank_transfer
curl -s http://localhost:8085/actuator/prometheus | grep bank_notifications
```

### Grafana и алерты

Провижинятся три дашборда:

- `Bank — HTTP metrics`: RPS, 4xx, 5xx, персентили, топ endpoints;
- `Bank — JVM metrics`: heap/non-heap, CPU, GC, threads, HikariCP;
- `Bank — business metrics`: кастомные бизнес-метрики.

Алерты находятся в `prometheus/rules/alerts.yml`:

- `BankHigh5xxRate` — доля 5xx выше 5%;
- `BankHighP95Latency` — p95 HTTP latency выше 1 секунды;
- `BankCashWithdrawFailures` — больше 5 неуспешных снятий за 5 минут;
- `BankTransferFailures` — больше 5 неуспешных переводов за 5 минут;
- `BankNotificationFailures` — есть неуспешные уведомления;
- `BankServiceDown` — target недоступен более 2 минут.

Смотреть: http://localhost:9090/alerts.

### Логи

- Slf4j + Logback + `logstash-logback-encoder`.
- Все сервисы пишут JSON в Logstash по TCP `5000`.
- Единый формат: `@timestamp`, `level`, `service`, `logger_name`,
  `thread_name`, `message`, `traceId`, `spanId`, `stack_trace`.
- Используются все четыре уровня: `error`, `warn`, `info`, `debug`.
- Logstash складывает события в индекс `bank-logs-*` в Elasticsearch.
- Kibana data view и saved search импортируются скриптом:

```bash
./elk/kibana/import-saved-objects.sh
```

В Kibana откройте **Discover**, выберите `bank-logs-*` и ищите по `traceId`,
`service` или `level`. По умолчанию приложение пишет `INFO`; для диагностических
`DEBUG`-логов задайте `APP_LOG_LEVEL=DEBUG`.

## Требования

- JDK 21.
- Docker и Docker Compose.
- Maven не обязателен: используется `./mvnw`.
- Helm 3 и kubectl — только для запуска в Kubernetes.
- Для Elasticsearch на Linux поднимите лимит областей памяти ядра:
  `sudo sysctl -w vm.max_map_count=262144` (см. «Быстрый запуск»).

Если локально установлен JDK старше 21, сборку и тесты можно выполнить в контейнере:

```bash
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp \
  -v "$PWD":/workspace -v "$PWD/.m2-bank":/tmp/m2 -w /workspace \
  maven:3.9-eclipse-temurin-21 \
  mvn -B -Dmaven.repo.local=/tmp/m2/repository clean verify
```

## Быстрый запуск

Самый простой способ — Docker Compose:

```bash
docker compose up -d --build
```

Первый запуск занимает несколько минут: собираются образы и инициализируются
PostgreSQL, Keycloak, Kafka, Zipkin, Prometheus, Grafana и ELK. Для ELK
рекомендуется не менее 2–3 ГБ свободной памяти.

Перед первым запуском на Linux поднимите `vm.max_map_count` — иначе контейнер
Elasticsearch не стартует (`bootstrap checks failed: max virtual memory areas
vm.max_map_count [65530] is too low, increase to at least [262144]`):

```bash
sudo sysctl -w vm.max_map_count=262144
# чтобы сохранить после перезагрузки:
echo 'vm.max_map_count=262144' | sudo tee -a /etc/sysctl.conf
```

После запуска откройте:

- Front UI: http://localhost:8080
- Keycloak: http://localhost:8180 (admin / admin)
- Eureka: http://localhost:8761
- Config Server: http://localhost:8888
- Gateway: http://localhost:8081
- Zipkin: http://localhost:9411
- Prometheus: http://localhost:9090
- Grafana: http://localhost:3000 (admin / admin)
- Kibana: http://localhost:5601
- Elasticsearch: http://localhost:9200

Тестовые пользователи Keycloak (пароль `password`):

| Логин | ФИО |
|---|---|
| `ivanov` | Иванов Иван |
| `petrov` | Петров Пётр |
| `sidorov` | Сидоров Сидор |

Остановить приложение:

```bash
docker compose down
```

Остановить и удалить данные PostgreSQL, Kafka, Prometheus, Grafana и Elasticsearch:

```bash
docker compose down -v
```

## Локальный запуск

Если сервисы нужно запустить не в контейнерах:

```bash
docker compose up -d postgres keycloak kafka kafka-init \
  zipkin prometheus grafana elasticsearch logstash kibana
./mvnw clean package
cp .env.example .env
./scripts/run-local.sh
```

Скрипт запускает все JAR и останавливает их по `Ctrl+C`. Для локального Kafka
используется `localhost:9092`, для PostgreSQL — `localhost:5432`, Zipkin —
`localhost:9411`, Logstash — `localhost:5000`.

Для Prometheus при локальном запуске JAR используйте `prometheus-local.yml`:
он скрапит сервисы через `host.docker.internal`.

Notifications в локальном режиме не занимает бизнес-порт: `server.port=-1`,
Actuator доступен на `http://localhost:8085/actuator/prometheus`.

## Kafka и уведомления

- Topic: `bank.notifications`, consumer group: `bank-notifications`.
- В Compose topic создаёт контейнер `kafka-init`, в Helm — Job-хук после установки.
- Локально и в Helm используется один брокер Kafka в режиме KRaft.
- В Docker Compose Kafka доступна как `kafka:9092` внутри сети и `localhost:9092` с хоста.
- Accounts, Cash и Transfer сохраняют уведомление в outbox вместе с бизнес-операцией,
  затем `OutboxPublisher` публикует JSON в Kafka.
- Сообщение содержит `eventId`, `recipient`, `type`, `message`; ключ сообщения — `eventId`.
- Notifications дедуплицирует события по `eventId`, коммитит оффсет после записи
  и при ошибке повторяет обработку.
- Отдельного REST API и маршрута Gateway для Notifications нет.

## OAuth 2.0

Realm: `bank`.

| Клиент | Flow | Scopes |
|---|---|---|
| `front` | Authorization Code | `accounts.read`, `accounts.write`, `cash.write`, `transfer.write` |
| `cash-service` | Client Credentials | `service`, `accounts.read`, `accounts.write` |
| `transfer-service` | Client Credentials | `service`, `accounts.read`, `accounts.transfer` |

- JWT пользователя содержит `preferred_username` и scopes для Front.
- Внутренние `/internal/**` методы Accounts требуют `SCOPE_service` и нужный scope.
- Gateway проверяет JWT и пробрасывает `Authorization: Bearer ...`.
- Accounts не использует Client Credentials для Notifications.

## REST API

| Сервис | Метод | Путь | Доступ |
|---|---|---|---|
| Accounts | GET | `/accounts/me` | пользователь, `accounts.read` |
| Accounts | PUT | `/accounts/me` | пользователь, `accounts.write` |
| Accounts | GET | `/accounts/others` | пользователь, `accounts.read` |
| Accounts | GET | `/internal/accounts/{login}` | сервис, `service` |
| Accounts | POST | `/internal/accounts/{login}/deposit` | сервис, `accounts.write` |
| Accounts | POST | `/internal/accounts/{login}/withdraw` | сервис, `accounts.write` |
| Accounts | POST | `/internal/accounts/transfer` | сервис, `accounts.transfer` |
| Cash | POST | `/cash/deposit` | пользователь, `cash.write` |
| Cash | POST | `/cash/withdraw` | пользователь, `cash.write` |
| Transfer | POST | `/transfer` | пользователь, `transfer.write` |

Для Cash и Transfer обязателен заголовок `Idempotency-Key: <UUID>`.
Front обращается к сервисам через Gateway по путям `/api/accounts/**`,
`/api/cash/**` и `/api/transfer/**`.

## Денежные операции

- Суммы проверяются на положительное значение и не более двух знаков после запятой.
- Баланс не может стать отрицательным.
- Accounts блокирует счёт через `SELECT ... FOR UPDATE`; перевод блокирует оба счёта
  в детерминированном порядке.
- Повторный запрос с тем же `request_id` возвращает сохранённый результат.
- Cash и Transfer фиксируют операцию как `PENDING`, затем `SUCCESS` или `FAILED`;
  зависшие операции повторяются планировщиком.
- Outbox использует `FOR UPDATE SKIP LOCKED` и переводит событие в `SENT`
  только после подтверждения Kafka.

## Тесты

```bash
./mvnw clean verify
```

Проверяются:

- unit- и MVC-тесты сервисов и контроллеров;
- интеграционные тесты на H2 в режиме PostgreSQL;
- конкурентные операции Accounts на Testcontainers PostgreSQL;
- Kafka-тесты через `@EmbeddedKafka`: публикация outbox, ретраи, дедупликация
  и продолжение обработки после перезапуска consumer’а;
- контрактные тесты Accounts через Spring Cloud Contract;
- Gateway fallback и Front MVC/Thymeleaf;
- unit-тесты кастомных бизнес-метрик Cash, Transfer и Notifications;
- проверки инкремента метрик при неуспешных операциях.

Для тестов Accounts с Testcontainers нужен Docker. Без Docker они пропускаются.
Тесты используют `logback-test.xml` и не отправляют логи в Logstash.

## База данных

| Сервис | БД | Пользователь |
|---|---|---|
| accounts | `accounts_db` | `accounts_user` |
| cash | `cash_db` | `cash_user` |
| transfer | `transfer_db` | `transfer_user` |
| notifications | `notifications_db` | `notifications_user` |

Миграции выполняет Flyway. Начальные аккаунты создаются миграцией
`V2__seed_accounts.sql`.

## Конфигурация

Общие настройки сервисов находятся в `config-server/src/main/resources/config-repo/`.
Переменные окружения и локальные `application.yml` задают значения по умолчанию.
Для production секреты нужно передавать через переменные окружения или Kubernetes Secret.

Основные observability-переменные:

| Переменная | Назначение | Значение по умолчанию |
|---|---|---|
| `ZIPKIN_ENDPOINT` | collector Zipkin | `http://localhost:9411/api/v2/spans` |
| `LOGSTASH_DESTINATION` | TCP-адрес Logstash | `localhost:5000` |
| `TRACING_SAMPLING_PROBABILITY` | доля сэмплируемых трейсов | `1.0` |
| `APP_LOG_LEVEL` | уровень логов приложений | `INFO` |
| `MANAGEMENT_SERVER_PORT` | management-порт notifications | `8085` |

## Kubernetes (Helm)

Чарт `helm/bank-app/` содержит сабчарты всех сервисов и Kafka:

```text
helm/bank-app/
├── Chart.yaml
├── values.yaml
├── values-dev.yaml
├── values-dev-docker.yaml
├── values-test.yaml
├── values-prod.yaml
└── charts/
    ├── discovery-server/  config-server/  gateway/  front/
    ├── accounts/  cash/  transfer/  notifications/
    └── kafka/
```

Kafka разворачивается как StatefulSet с PVC, одним брокером KRaft и Job-хуком,
который создаёт topic `bank.notifications`. PostgreSQL и Keycloak в чарт не входят:
для них используйте Docker Compose или отдельные сервисы Kubernetes. Допускается
только один брокер: `kafka.replicas` и `kafka.topic.replicationFactor` должны быть
равны `1`.

Сабчарты сервисов получают переменные `ZIPKIN_ENDPOINT`, `LOGSTASH_DESTINATION` и
`TRACING_SAMPLING_PROBABILITY`. Notifications публикует Service на порт `8085`
только для Actuator/Prometheus; бизнес-HTTP API и маршрута Gateway нет. Сам
observability-стек (Zipkin, Prometheus, Grafana, ELK) в Helm-чарт не входит:
для локального запуска используйте Docker Compose, для Kubernetes — внешние
адреса в `values*.yaml`.

| Окружение | Namespace | Values | Kafka PVC | Партиции |
|---|---|---|---:|---:|
| dev | `bank-dev` | `values-dev.yaml` | 2Gi | 3 |
| test | `bank-test` | `values-test.yaml` | 2Gi | 3 |
| prod | `bank-prod` | `values-prod.yaml` | 10Gi | 6 |

Установка:

```bash
kubectl create namespace bank-dev
helm upgrade --install bank ./helm/bank-app \
  -n bank-dev \
  -f helm/bank-app/values-dev.yaml
```

Если PostgreSQL и Keycloak запущены в Docker Compose, используйте overlay:

```bash
helm upgrade --install bank ./helm/bank-app \
  -n bank-dev \
  -f helm/bank-app/values-dev.yaml \
  -f helm/bank-app/values-dev-docker.yaml
```

Для Docker Desktop подходит `host.docker.internal`, для minikube —
`host.minikube.internal`, для kind нужно указать IP хоста в overlay.

Kafka использует PVC, поэтому в кластере должен быть StorageClass по умолчанию:

```bash
kubectl get storageclass
```

Если его нет, установите provisioner или задайте класс явно:

```bash
helm upgrade --install bank ./helm/bank-app -n bank-dev \
  -f helm/bank-app/values-dev.yaml \
  --set kafka.persistence.storageClass=local-path
```

Kafka запускается с `fsGroup: 1000`, чтобы могла писать в PVC.

Проверка чарта и удаление:

```bash
helm lint ./helm/bank-app
helm template bank ./helm/bank-app -n bank-dev -f helm/bank-app/values-dev.yaml
helm uninstall bank -n bank-dev
```
