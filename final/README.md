# RepairDesk

Spring Boot-приложение для приёма устройств в ремонт. Заявка проходит через
`RECEIVED -> IN_PROGRESS -> READY -> ISSUED`, а мастерская может смотреть
очередь, просроченные заявки и отчёт о загрузке.

Выбранный модуль: **Files** (атомарный экспорт отчёта о загрузке в CSV).

Черновик отчёта: [`docs/report.md`](docs/report.md).
Полные листинги: [`docs/listing.md`](docs/listing.md).

## Стек и зависимости

- JDK 25, без preview-функций
- Maven 3.10+
- Spring Boot **4.2.0** (версия закреплена в parent в `pom.xml`)
- JUnit Jupiter (входит в Spring Boot test starter)

Зависимости в `pom.xml`:

| Зависимость | Назначение |
|-------------|------------|
| `spring-boot-starter-webmvc` | REST-контроллеры, встроенный Tomcat, JSON-сериализация |
| `spring-boot-starter-validation` | Jakarta Bean Validation для тел запросов |
| `spring-boot-starter-webmvc-test` | JUnit Jupiter, AssertJ, Mockito, MockMvc для тестов |

## Сборка, запуск и тестирование

Выполняйте команды из каталога `final/`:

```bash
mvn verify                 # сборка и запуск всех тестов
mvn spring-boot:run        # запуск на http://localhost:8080
```

Либо соберите jar и запустите его:

```bash
mvn clean package
java -jar target/repairdesk-1.0.0.jar
```

Приложению нужен JDK 25 или новее.

## Демонстрационные данные

Демо-данные создаются при каждом запуске, потому что хранилище находится в памяти:

- Техники: `1` Alice, `2` Bob
- Заявка `1`: Laptop, `NORMAL`, `RECEIVED` (доступна для назначения)
- Заявка `2`: Phone, `URGENT`, `IN_PROGRESS`, техник `1`
  (принята 10 часов назад, дедлайн был через 8 часов после приёма, поэтому заявка просрочена)
- Заявка `3`: Tablet, `NORMAL`, `READY`, техник `2`, решение `Screen replaced`

Новая заявка при чистом запуске получает ID `4`. После перезапуска заявки и
техники сбрасываются.

## HTTP-цепочка от приёма до выдачи

Создание заявки:

```bash
curl -i -X POST localhost:8080/tickets \
  -H 'Content-Type: application/json' \
  -d '{"deviceName":"Monitor","issueDescription":"No signal","priority":"URGENT"}'
```

Ответ — `201` с заголовком `Location` (например, `/tickets/4`), DTO заявки,
временем приёма и дедлайном через 8 часов после приёма. Без `priority` заявка
получает `NORMAL` и дедлайн через 48 часов.

Назначение техника, завершение ремонта и выдача устройства:

```bash
curl -i -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"IN_PROGRESS","technicianId":1}'

curl -i -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"READY","resolution":"Cable replaced"}'

curl -i -X PATCH localhost:8080/tickets/4/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'
```

Чтение заявки и отчётов:

```bash
curl localhost:8080/tickets/4
curl 'localhost:8080/tickets?status=IN_PROGRESS&priority=URGENT'
curl localhost:8080/reports/workload
```

`GET /tickets` применяет оба фильтра вместе и сортирует: `URGENT` раньше
`NORMAL`, затем по времени приёма, затем по ID. Отчёт о загрузке всегда содержит
все четыре статуса, включая нулевые значения, и `overdueCount`.

## Примеры ошибок

Неизвестная заявка:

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

Недопустимый переход (заявка `1` всё ещё в статусе `RECEIVED`):

```bash
curl -i -X PATCH localhost:8080/tickets/1/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'
```

Результат — `409` с `code: INVALID_TRANSITION`. Остальные коды ошибок:
`INVALID_REQUEST` (400), `TECHNICIAN_NOT_FOUND` (404) и
`REPORT_EXPORT_FAILED` (500).

## Переопределение YAML и валидация

Значения SLA находятся в `src/main/resources/application.yml`:

```yaml
repair:
  sla:
    normal: 48h
    urgent: 8h
```

Переопределение без пересборки:

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=4h
```

После перезапуска новая срочная заявка получит дедлайн через 4 часа после приёма,
а обычная — по-прежнему через 48 часов. Значения связываются через `SlaProperties`
(`@ConfigurationProperties` с типом `Duration`) и превращаются в доменный
`RepairSla`. Отсутствующие, нулевые или отрицательные значения, а также
`urgent >= normal` останавливают запуск с ошибкой конфигурации. Например,
следующая команда завершится ошибкой при старте:

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=60h
```

## Модуль Files: экспорт отчёта о загрузке в CSV

Модуль встроен в приложение; отдельный профиль или локальный сервис не нужен.

```bash
curl -i -X POST localhost:8080/reports/workload/export
cat target/reports/workload.csv
```

Каталог задаётся в YAML (`repair.report.directory`, по умолчанию
`target/reports`). CSV в кодировке UTF-8 содержит заголовок и по одной строке на
каждый статус плюс строку просроченных заявок:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,0
OVERDUE,1
```

Экспортёр пишет `workload.csv.tmp` в тот же каталог и публикует файл через
`Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`. Если атомарное перемещение не
поддерживается, запрос завершается с `500 REPORT_EXPORT_FAILED`; прежний
`workload.csv` при этом не заменяется. Неудачное обновление также оставляет
ранее опубликованный файл доступным (это проверяет
`CsvWorkloadReportExporterTest`).

## Архитектура

```text
domain/          Ticket, статусы, приоритет, SLA, правила переходов и просрочки,
                 интерфейсы TicketRepository/TechnicianRepository
application/     TicketService, ReportService, исключения приложения
config/          бины Clock и сервисов, свойства SLA/отчёта, демо-данные
infrastructure/  in-memory репозитории, CSV-экспортёр
web/             REST-контроллеры, DTO, маппер заявки, обработчик Problem Details
```

Зависимости направлены внутрь: в `domain` нет импортов Spring, `application`
использует только доменные типы, а классы Spring, хранилищ и HTTP находятся
снаружи.

- Правила переходов и расчёт дедлайна реализованы только в `Ticket`.
- `POST /tickets` использует внедрённый `Clock`, поэтому unit-тесты могут
  фиксировать время.
- Назначение техника — атомарная проверка и обновление в
  `InMemoryTicketRepository.assignTechnician`: метод держит одну блокировку,
  вызывает доменный переход и возвращает `false` проигравшему. Сервис
  преобразует это в `409 INVALID_TRANSITION`, поэтому сохраняется ровно один
  техник.
- `Clock` и оба сервиса приложения объявлены как `@Bean` в
  `RepairDeskConfiguration`; значения `@ConfigurationProperties` попадают в
  сервис через бин `RepairSla`.
- `TicketMapper` — внешний `@Component`, который преобразует заявку в общий DTO
  для создания, чтения и смены статуса.

## Тесты

`mvn verify` запускает:

- `TicketServiceTest` — фиксированный `Clock`, оба дедлайна, просрочка ровно в
  момент дедлайна и после него, полный жизненный цикл, запрещённый переход,
  совместные фильтры, сортировка
- `ReportServiceTest` — отчёт с нулевыми значениями
- `TicketControllerTest` — `201` с `Location`, успешная смена статуса, `400`,
  `404`, `409` с проверкой поля `code`
- `RepairDeskIntegrationTest` — реальный HTTP-запрос через контроллер, сервис и
  хранилище, от приёма до выдачи
- `SlaOverrideTest` — `repair.sla.urgent=4h` меняет дедлайн новых срочных заявок
- `InvalidSlaStartupTest` — недопустимая комбинация длительностей останавливает
  запуск
- `TicketAssignmentConcurrencyTest` — синхронизированные конкурентные назначения,
  ровно один успех с ограниченным ожиданием, сохранённый техник совпадает с
  победителем
- `CsvWorkloadReportExporterTest` — формат CSV и граница неудачного обновления

Весь набор тестов запускается без Docker и внешних сервисов.
