# ИТОГОВЫЙ ПРОЕКТ

## RepairDesk — приём устройств в ремонт

| | |
|---|---|
| Университет | ФГБОУ ВО «Сибирский государственный университет телекоммуникаций и информатики» (СибГУТИ) |
| Институт | Институт вычислительной техники (ИВТ) |
| Кафедра | Кафедра вычислительных систем (ВС) |
| Дисциплина | Основы разработки на Java |
| Студент | Устюжанин Денис Константинович |
| Группа | ИС-541 |
| Преподаватель | Нигматулин Руслан Раульевич |
| Город, дата | Новосибирск, 2026 |

> Черновик отчёта. Полные команды запуска, демонстрационная цепочка запросов и
> описание модуля также находятся в `final/README.md`, полные исходники — в
> [`listing.md`](listing.md).

---

## Введение

### Цель работы

Разработать Spring Boot-приложение для приёма устройств в ремонт: регистрация
устройства и неисправности, назначение техника, фиксация результата ремонта и
выдача устройства клиенту. Мастерская должна видеть очередь заявок, заявки с
истёкшим дедлайном и отчёт о загрузке.

### Стек

- JDK 25, без preview-функций;
- Maven;
- Spring Boot 4.2.0 (версия закреплена в `pom.xml`);
- JUnit Jupiter;
- выбранный модуль — **Files** (экспорт отчёта в CSV).

### Структура проекта

```text
final/
  pom.xml
  README.md
  src/main/java/com/example/repairdesk/
    domain/          модель, правила, интерфейсы репозиториев
    application/     сервисы сценариев и отчёт
    config/          бины, @ConfigurationProperties, демо-данные
    infrastructure/  in-memory репозитории, CSV-экспортёр
    web/             REST-контроллеры, DTO, маппер, обработка ошибок
  src/main/resources/application.yml
  src/test/java/...  unit, web, integration, concurrency, module tests
  docs/report.md     этот черновик
  docs/listing.md    полные листинги
```

Зависимости направлены внутрь: домен не знает о Spring, прикладные сервисы
используют только доменные типы, а контроллеры, хранилища и конфигурация
находятся во внешнем слое.

### Ключевые понятия

1. **Заявка (`Ticket`).** Содержит ID, название устройства, описание
   неисправности, приоритет, статус, время приёма и дедлайн.
2. **Жизненный цикл.** `RECEIVED -> IN_PROGRESS -> READY -> ISSUED`; пропуск,
   повтор и обратный переход запрещены.
3. **SLA.** Длительность ремонта зависит от приоритета: `NORMAL` — 48 часов,
   `URGENT` — 8 часов. Дедлайн хранится в заявке.
4. **Просрочка.** Заявка просрочена, если текущее время строго больше дедлайна и
   она находится в `RECEIVED` или `IN_PROGRESS`.
5. **Атомарность.** Одновременное назначение двух разных техников должно дать
   ровно один успешный результат.
6. **Problem Details.** Ошибки возвращаются в стандартном формате с полем `code`.

---

## 1. Модель и правила мастерской

### Реализация

`Ticket` — изменяемая доменная сущность с неизменяемыми полями создания
(устройство, неисправность, приоритет, время приёма, дедлайн) и изменяемыми
полями жизненного цикла (статус, техник, решение). Дедлайн вычисляется один раз
в фабричном методе `Ticket.receive` и сохраняется в заявке.

```java
public static Ticket receive(long id, String deviceName, String issueDescription,
                             Priority priority, Instant receivedAt, RepairSla sla) {
    requireText(deviceName, "deviceName");
    requireText(issueDescription, "issueDescription");
    Priority actualPriority = priority == null ? Priority.NORMAL : priority;
    Duration duration = sla.forPriority(actualPriority);
    return new Ticket(id, deviceName, issueDescription, actualPriority,
            receivedAt, receivedAt.plus(duration));
}
```

Правила переходов также находятся в домене и не дублируются в сервисах или
контроллерах:

```java
private boolean isAllowed(TicketStatus target) {
    return switch (status) {
        case RECEIVED -> target == TicketStatus.IN_PROGRESS;
        case IN_PROGRESS -> target == TicketStatus.READY;
        case READY -> target == TicketStatus.ISSUED;
        case ISSUED -> false;
    };
}

public boolean isOverdue(Instant now) {
    boolean open = status == TicketStatus.RECEIVED || status == TicketStatus.IN_PROGRESS;
    return open && now.isAfter(deadline);
}
```

### Демонстрационные данные

При старте создаются два техника и три заявки:

| ID | Устройство | Приоритет | Статус | Особенность |
|---|---|---|---|---|
| 1 | Laptop | `NORMAL` | `RECEIVED` | доступна для назначения |
| 2 | Phone | `URGENT` | `IN_PROGRESS` | техник 1, просрочена |
| 3 | Tablet | `NORMAL` | `READY` | техник 2, есть решение |

Заявка 2 принята на 10 часов раньше запуска, а её SLA равно 8 часам, поэтому она
сразу попадает в `overdueCount`.

---

## 2. HTTP-контракт

### Эндпоинты

| Метод и путь | Поведение |
|---|---|
| `POST /tickets` | Создаёт заявку, возвращает `201`, DTO и `Location` |
| `GET /tickets/{id}` | Возвращает заявку в любом статусе |
| `GET /tickets` | Фильтры `status` и `priority`, сортировка по приоритету, времени приёма и ID |
| `PATCH /tickets/{id}/status` | Меняет статус; для `IN_PROGRESS` нужен `technicianId`, для `READY` — `resolution` |
| `GET /reports/workload` | Количество заявок по статусам и общее число просроченных |
| `POST /reports/workload/export` | Экспорт отчёта в CSV (модуль Files) |

### Валидация и ошибки

Входные DTO проверяются Jakarta Bean Validation. Ошибки преобразуются в
`ProblemDetail` в `@RestControllerAdvice`; в тело добавляется поле `code`.

Порядок проверки при смене статуса:

1. корректность запроса;
2. существование заявки;
3. допустимость перехода;
4. существование техника, если он требуется.

| Ситуация | HTTP | `code` |
|---|---|---|
| Некорректный JSON, неизвестный статус/приоритет, пустое текстовое поле | 400 | `INVALID_REQUEST` |
| Неизвестная заявка | 404 | `TICKET_NOT_FOUND` |
| Неизвестный техник | 404 | `TECHNICIAN_NOT_FOUND` |
| Недопустимый переход, в том числе проигранное конкурентное назначение | 409 | `INVALID_TRANSITION` |

### Пример запроса

```bash
curl -i -X POST localhost:8080/tickets \
  -H 'Content-Type: application/json' \
  -d '{"deviceName":"Monitor","issueDescription":"No signal","priority":"URGENT"}'
```

Фактический ответ из демонстрационного запуска:

```http
HTTP/1.1 201
Location: http://localhost:8080/tickets/4
Content-Type: application/json
```

```json
{
  "id": 4,
  "deviceName": "Monitor",
  "issueDescription": "No signal",
  "priority": "URGENT",
  "status": "RECEIVED",
  "receivedAt": "2026-12-07T07:34:35.208230456Z",
  "deadline": "2026-12-07T15:34:35.208230456Z",
  "technicianId": null,
  "resolution": null,
  "overdue": false
}
```

Пример ошибки:

```bash
curl -i localhost:8080/tickets/999999
```

```json
{
  "type": "about:blank",
  "title": "Ticket not found",
  "status": 404,
  "detail": "Ticket 999999 not found",
  "code": "TICKET_NOT_FOUND"
}
```

---

## 3. Spring Core, YAML и onion-архитектура

### Слои и бины

- `web` — контроллеры, HTTP DTO и `ApiExceptionHandler`;
- `application` — `TicketService` и `ReportService`; они не зависят от Spring и
  тестируются с обычными Java-объектами;
- `domain` — `Ticket`, `RepairSla`, перечисления и интерфейсы репозиториев;
- `config` — `Clock`, сервисы, свойства и демо-данные;
- `infrastructure` — in-memory реализации репозиториев и CSV-экспортёр.

Конфигурация через `@Bean`:

```java
@Bean
public Clock clock() {
    return Clock.systemUTC();
}

@Bean
public RepairSla repairSla(SlaProperties properties) {
    return new RepairSla(properties.getNormal(), properties.getUrgent());
}

@Bean
public TicketService ticketService(TicketRepository ticketRepository,
                                   TechnicianRepository technicianRepository,
                                   Clock clock,
                                   RepairSla sla) {
    return new TicketService(ticketRepository, technicianRepository, clock, sla);
}
```

`SlaProperties` связывается с YAML через `@ConfigurationProperties` и хранит
`Duration`. Домен `RepairSla` проверяет значения при создании, поэтому
некорректная конфигурация останавливает запуск:

```yaml
repair:
  sla:
    normal: 48h
    urgent: 8h
```

Проверка в `RepairSla`:

```java
public RepairSla {
    requirePositive("normal", normal);
    requirePositive("urgent", urgent);
    if (urgent.compareTo(normal) >= 0) {
        throw new IllegalArgumentException("repair.sla.urgent must be less than repair.sla.normal");
    }
}
```

### Переопределение без пересборки

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=4h
```

После перезапуска срочная заявка получает дедлайн через 4 часа, обычная — через
48 часов. Это проверяет `SlaOverrideTest`. Команда с `--repair.sla.urgent=60h`
завершается ошибкой запуска; это проверяет `InvalidSlaStartupTest`.

---

## 4. Модуль Files: экспорт отчёта в CSV

Экспорт доступен через `POST /reports/workload/export`. Каталог задаётся
свойством `repair.report.directory` (по умолчанию `target/reports`). Формат:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,0
OVERDUE,1
```

Заголовок `status,count`; далее четыре статуса и псевдостатус `OVERDUE` с числом
просроченных заявок. Файл записывается в UTF-8.

Публикация атомарная: сначала создаётся `workload.csv.tmp` в том же каталоге,
затем выполняется перемещение с `ATOMIC_MOVE`:

```java
Files.writeString(temp, csv, StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.TRUNCATE_EXISTING,
        StandardOpenOption.WRITE);

try {
    Files.move(temp, target,
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING);
} catch (AtomicMoveNotSupportedException e) {
    throw new ReportExportException("Atomic publish is not supported for " + target, e);
}
```

Если атомарное перемещение не поддерживается, возвращается
`500 REPORT_EXPORT_FAILED`. Неудачная запись временного файла не трогает уже
опубликованный `workload.csv`; тест
`CsvWorkloadReportExporterTest.failedUpdateKeepsPreviouslyPublishedReport`
проверяет это, блокируя временный путь и читая старый отчёт после ошибки.

---

## 5. Автоматические тесты

`mvn verify` запускает 21 тест. Все проходят без Docker и внешних сервисов.

| Уровень | Класс | Что проверяется |
|---|---|---|
| Unit | `TicketServiceTest` | фиксированный `Clock`, дедлайны 48/8 часов, просрочка ровно в дедлайн и после, полный цикл, запрещённый переход, фильтры, сортировка |
| Unit | `ReportServiceTest` | отчёт с нулевыми значениями |
| Web | `TicketControllerTest` | `201` и `Location`, смена статуса, `400`, `404`, `409` с полем `code` |
| Integration | `RepairDeskIntegrationTest` | реальный HTTP-запрос через контроллер, сервис и хранилище |
| Integration | `SlaOverrideTest` | переопределение `repair.sla.urgent=4h` |
| Integration | `InvalidSlaStartupTest` | остановка запуска при `urgent >= normal` |
| Concurrent | `TicketAssignmentConcurrencyTest` | два одновременных назначения, ровно один успех, победивший техник сохранён |
| Module | `CsvWorkloadReportExporterTest` | формат CSV и сохранность старого отчёта при ошибке |

### Конкурентное назначение

Тест запускает два назначения через `CountDownLatch`, ждёт результаты с
ограничением времени и проверяет, что успешным был ровно один вызов:

```java
Future<Attempt> first = executor.submit(assign(ticket.getId(), 1L, start));
Future<Attempt> second = executor.submit(assign(ticket.getId(), 2L, start));
start.countDown();

List<Attempt> attempts = List.of(
        first.get(5, TimeUnit.SECONDS),
        second.get(5, TimeUnit.SECONDS));
```

Атомарность обеспечивает репозиторий: проверка статуса и назначение выполняются
под одной блокировкой, а доменное правило перехода вызывается внутри неё.

```java
synchronized (assignmentLock) {
    Ticket ticket = tickets.get(ticketId);
    if (ticket == null) {
        return false;
    }
    try {
        ticket.assignTechnician(technicianId);
        return true;
    } catch (InvalidTransitionException e) {
        return false;
    }
}
```

---

## 6. Запуск и демонстрация

```bash
cd final
mvn verify
mvn spring-boot:run
```

Цепочка запросов:

```bash
# 1. Приём
curl -X POST localhost:8080/tickets \
  -H 'Content-Type: application/json' \
  -d '{"deviceName":"Monitor","issueDescription":"No signal","priority":"URGENT"}'

# 2. Назначение техника
curl -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"IN_PROGRESS","technicianId":1}'

# 3. Завершение ремонта
curl -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"READY","resolution":"Cable replaced"}'

# 4. Выдача
curl -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'

# 5. Отчёт и экспорт
curl localhost:8080/reports/workload
curl -X POST localhost:8080/reports/workload/export
cat target/reports/workload.csv
```

Пример отчёта:

```json
{
  "byStatus": {
    "RECEIVED": 2,
    "IN_PROGRESS": 1,
    "READY": 1,
    "ISSUED": 0
  },
  "overdueCount": 1
}
```

---

## Итоги

| Требование | Реализация |
|---|---|
| Модель и переходы | `Ticket`, `TicketStatus`, `Priority`; правила только в домене |
| Дедлайн и просрочка | `Instant`, `Duration`, `RepairSla`, `Ticket.isOverdue` |
| HTTP-контракт | `TicketController`, `ReportController`, DTO и `ProblemDetail` |
| Spring и YAML | `@Configuration`, `@Bean`, `@ConfigurationProperties`, `application.yml` |
| Onion-архитектура | домен и приложение без Spring, адаптеры снаружи |
| Атомарность | блокировка в `InMemoryTicketRepository.assignTechnician` |
| Модуль Files | UTF-8 CSV, временный файл, `ATOMIC_MOVE`, граница ошибки |
| Тесты | `mvn verify`: 21 тест, unit/web/integration/concurrency/module |

Проект покрывает полный сценарий ремонта, корректно обрабатывает ошибки и
конкурентное назначение, а конфигурация SLA может меняться без пересборки.
