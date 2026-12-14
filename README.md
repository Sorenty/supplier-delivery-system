# Supply & Delivery

Учебная микросервисная информационная система поставщиков, заказов и доставки.
Практическая работа №8 по дисциплине «Разработка клиент-серверных приложений».

Приложение позволяет просматривать каталог товаров, создавать заказы с проверкой доступности товара, автоматически формировать доставки и отслеживать их состояния в реальном времени. Взаимодействие компонентов построено на REST API и асинхронном обмене событиями через RabbitMQ.

## Архитектура

```mermaid
flowchart TD
    C[Client / Browser] --> T[Traefik :8080]
    T --> G[API Gateway]
    G --> S[Supplier Service]
    G --> O[Order Service / WebFlux]
    G --> D[Delivery Service]
    O -->|REST: проверка товара| S
    S --> SD[(suppliers_db)]
    O --> OD[(orders_db)]
    D --> DD[(deliveries_db)]
    O -->|OrderCreated| R[RabbitMQ]
    R -->|OrderCreated| D
    D -->|DeliveryStatusChanged| R
    R -->|DeliveryStatusChanged| O
    O -.->|SSE| G
    G -.->|SSE| T
    T -.->|SSE| C
```

| Компонент | Ответственность |
| --- | --- |
| Supplier Service | Поставщики, каталог товаров, проверка доступного количества |
| Order Service | Создание и получение заказов, обработка событий доставки, история статусов, SSE |
| Delivery Service | Автоматическое создание доставки, изменение её состояния |
| API Gateway | Маршрутизация REST и SSE, корреляция HTTP-запросов |
| Traefik | Внешний reverse proxy |
| RabbitMQ | Асинхронная передача событий между сервисами |
| PostgreSQL | Три независимые базы данных бизнес-сервисов |

Каждый бизнес-сервис является самостоятельным приложением и обращается только к собственной базе данных. Базы изолированы отдельными Docker-сетями и используют постоянные volumes. Внутренние сервисы и базы не публикуют порты на хосте; все клиентские бизнес-запросы проходят через Traefik и API Gateway.

## Технологии

| Технология | Применение |
| --- | --- |
| Java 21, Maven | Разработка и сборка |
| Spring Boot 3.5.8 | Бизнес-сервисы |
| Spring Cloud 2025.0.1, Spring Cloud Gateway | Маршрутизация |
| Spring WebFlux, Reactor (Mono, Flux), SSE | Реактивное API и поток статусов |
| RestClient | Синхронное взаимодействие |
| Spring AMQP, RabbitMQ 4.1 | Обмен событиями |
| Spring JDBC, PostgreSQL 16 | Хранение данных |
| Resilience4j 2.3.0 | Retry и Circuit Breaker |
| Spring Boot Actuator | Health checks |
| Docker Compose, Traefik 3.5 | Развёртывание и внешняя маршрутизация |

## Запуск

**Требования:** Docker Engine с Docker Compose v2 либо Docker Desktop в режиме Linux containers. Для первой сборки требуется доступ к реестрам контейнеров и Maven Central. Локальная установка Java, Maven, PostgreSQL или RabbitMQ не требуется.

Выполнить из корневой директории репозитория:

```bash
docker compose up --build -d
docker compose ps
```

После запуска доступны девять контейнеров. Четыре Spring-приложения, три базы данных и RabbitMQ должны перейти в состояние `healthy`; Traefik — в состояние `Up`.

| Адрес | Назначение |
| --- | --- |
| <http://localhost:8080> | Веб-интерфейс и REST API |
| <http://localhost:15672> | RabbitMQ Management UI |
| <http://localhost:8080/actuator/health> | Состояние API Gateway |

Локальные учётные данные RabbitMQ: `lab` / `labpass` (учебная конфигурация).

Остановка приложения с сохранением данных:

```bash
docker compose down
```

Для полного сброса демонстрационных данных можно использовать `docker compose down -v`. Команда удаляет volumes проекта, включая базы данных и данные RabbitMQ.

## Основной сценарий работы

1. Открыть веб-интерфейс и выбрать товар, количество и адрес доставки. Начальный каталог содержит Keyboard, Mouse и Monitor.
2. Нажать «Создать заказ». Order Service синхронно запрашивает доступность товара в Supplier Service. При успешной проверке заказ сохраняется со статусом `CREATED` (HTTP 201).
3. Событие `OrderCreated` публикуется в RabbitMQ. Delivery Service получает его, создаёт доставку и отправляет обратное событие. В интерфейсе автоматически появляется `DELIVERY_CREATED`.
4. Нажать «В пути», затем после получения обновления — «Доставлено». Изменения статуса поступают в интерфейс без перезагрузки страницы через SSE.

Последовательность состояний:

```text
CREATED → DELIVERY_CREATED → IN_TRANSIT → DELIVERED
```

## REST API

Все адреса приведены относительно `http://localhost:8080`.

| Метод | Маршрут | Назначение |
| --- | --- | --- |
| GET | `/api/suppliers` | Список поставщиков |
| GET | `/api/suppliers/products` | Каталог товаров |
| GET | `/api/suppliers/products/{id}/availability?quantity=2` | Проверка наличия |
| POST | `/api/orders` | Создание заказа |
| GET | `/api/orders` | Список заказов |
| GET | `/api/orders/{id}` | Получение заказа |
| GET | `/api/orders/{id}/events` | SSE-поток статусов заказа |
| POST | `/api/orders/{id}/replay-event` | Повторная публикация исходного события |
| GET | `/api/deliveries` | Список доставок |
| GET | `/api/deliveries/by-order/{orderId}` | Доставка по идентификатору заказа |
| PATCH | `/api/deliveries/{deliveryId}/status` | Изменение статуса доставки |
| GET | `/actuator/health` | Health check API Gateway |
| GET | `/health/supplier`, `/health/order`, `/health/delivery` | Health checks бизнес-сервисов |

Пример тела `POST /api/orders` (`Content-Type: application/json`):

```json
{
  "productId": 1,
  "quantity": 2,
  "address": "Москва, проспект Вернадского, 78"
}
```

Пример тела `PATCH /api/deliveries/{deliveryId}/status`:

```json
{
  "status": "IN_TRANSIT"
}
```

Допустимый следующий статус после `IN_TRANSIT` — `DELIVERED`.

## Обмен событиями и согласованность данных

| Очередь RabbitMQ | Издатель | Потребитель |
| --- | --- | --- |
| `order.created` | Order Service | Delivery Service |
| `delivery.status` | Delivery Service | Order Service |

События передаются в формате JSON. Контракты содержат только необходимые данные:

- `OrderCreated`: `eventId`, `orderId`, `address`, `requestId`.
- `DeliveryStatusChanged`: `eventId`, `orderId`, `status`, `version`, `requestId`.

Используется паттерн **Transactional Outbox**: бизнес-изменение и запись события сохраняются в одной локальной транзакции. Планировщик отправляет событие в RabbitMQ и отмечает его опубликованным после подтверждения брокера. При ошибке публикация повторяется. Это обеспечивает модель доставки at-least-once, допускающую повторное получение сообщения.

Идемпотентность Delivery Service обеспечивается уникальным ограничением `order_id` и `INSERT ... ON CONFLICT DO NOTHING`. Order Service контролирует последовательность версий статуса и игнорирует уже обработанные версии. Для сообщений, обработка которых завершилась ошибкой после повторных попыток, предусмотрены dead-letter очереди `order.created.dead` и `delivery.status.dead`.

Для проверки повторной обработки используется кнопка «Повторить OrderCreated» либо соответствующий REST endpoint. Идентификатор и состояние существующей доставки не изменяются; в логах потребителя появляется `DUPLICATE ignored`.

## Реактивный поток событий

Order Service использует `Mono` для HTTP-операций и `Flux<ServerSentEvent<...>>` для передачи истории и новых статусов заказа. История хранится в `orders_db`, опрашивается с интервалом в одну секунду и передаётся клиенту по мере появления новых версий. Поток завершается после статуса `DELIVERED`. Блокирующие JDBC и RestClient операции выполняются на `Schedulers.boundedElastic()` отдельно от Netty event loop.

## Отказоустойчивость

Для синхронного запроса Order Service → Supplier Service используются следующие параметры:

| Параметр | Значение |
| --- | --- |
| Connect timeout | 1 с |
| Read timeout | 1,5 с |
| Retry | До 3 попыток при временных сетевых ошибках и HTTP 5xx |
| Интервал повторной попытки | 250 мс |
| Порог Circuit Breaker | 50% ошибок |
| Размер скользящего окна / минимум вызовов | 4 / 2 |
| Время в состоянии OPEN | 8 с |
| Проверочные вызовы в HALF_OPEN | 1 |

Обычные запросы Gateway дополнительно ограничены response timeout 12 с; для SSE это ограничение отключено.

**Проверка отказа:**

```bash
docker compose stop supplier-service
```

Обновить health checks в веб-интерфейсе и попробовать создать заказ, используя уже загруженный каталог. Ожидается HTTP 503 с сообщением `Supplier temporarily unavailable; retry later`. Остальные сервисы остаются доступны. При достаточном числе неудачных вызовов Circuit Breaker переходит в `OPEN` и блокирует последующие вызовы до пробного запроса в `HALF_OPEN`.

**Восстановление:**

```bash
docker compose start supplier-service
docker compose ps
```

После перехода Supplier Service в `healthy` и разрешения пробного вызова Circuit Breaker повторить создание заказа. При успешном ответе поставщика заказ создаётся, а Circuit Breaker возвращается в `CLOSED`.

## Наблюдаемость

API Gateway принимает или генерирует `X-Request-ID`, возвращает его в HTTP-заголовке ответа и передаёт внутренним сервисам. Order Service передаёт идентификатор при вызове Supplier Service и сохраняет его в событиях RabbitMQ. Это позволяет сопоставлять записи различных компонентов для одной операции.

Общий просмотр логов:

```bash
docker compose logs -f api-gateway order-service supplier-service delivery-service
```

Примеры фильтрации логов в PowerShell:

```powershell
# Идентификатор создания заказа из интерфейса или HTTP-заголовка ответа
$rid = Read-Host 'X-Request-ID'
docker compose logs --no-color api-gateway order-service supplier-service delivery-service | Select-String -SimpleMatch $rid

# Публикация, получение и повторная обработка событий
docker compose logs --no-color order-service delivery-service | Select-String 'PUBLISHED|CONSUMED|DUPLICATE'

# Состояния Circuit Breaker
docker compose logs --no-color order-service | Select-String 'CIRCUIT|SUPPLIER_UNAVAILABLE'
```

Состояние очередей доступно в RabbitMQ Management UI или через команду:

```bash
docker compose exec rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged consumers
```

## Тестирование

При сборке Docker-образов Maven выполняет unit-тесты классификации временных HTTP-ошибок и переходов состояний доставки.

После запуска всех контейнеров можно выполнить автоматизированный smoke-тест (Windows PowerShell):

```powershell
powershell -ExecutionPolicy Bypass -File scripts/smoke.ps1
```

Скрипт проверяет health checks, создание заказа, обмен событиями, идемпотентность, переходы статусов и выдачу истории SSE. Для проверки отказоустойчивости используется отдельный сценарий остановки и восстановления Supplier Service, описанный выше.

## Структура репозитория

```text
supplier-delivery-system/
├── api-gateway/          # Gateway и веб-интерфейс
├── supplier-service/     # Поставщики и товары
├── order-service/        # Заказы и SSE
├── delivery-service/     # Доставки
├── scripts/              # Smoke-тест
├── compose.yaml          # Конфигурация Docker Compose
├── traefik.yml           # Маршрутизация Traefik
├── pom.xml               # Корневой Maven-проект
└── README.md
```

Каждое Spring-приложение содержит собственные `pom.xml`, `Dockerfile` и конфигурацию `application.yml`.

## Ограничения реализации

Проект предназначен для локальной учебной демонстрации. Проверка наличия товара не резервирует и не списывает остатки; состояние доставки изменяется вручную. Аутентификация бизнес-API не предусмотрена. Endpoint повторной публикации предназначен для тестирования идемпотентности. Используются демонстрационные учётные данные, а порты привязаны к localhost. Для промышленной эксплуатации потребуются аутентификация, управление секретами и дополнительная координация outbox при горизонтальном масштабировании.
