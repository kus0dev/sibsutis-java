# RepairDesk

Spring Boot application for receiving devices for repair. A ticket moves through
`RECEIVED -> IN_PROGRESS -> READY -> ISSUED`, and the workshop can inspect the
queue, overdue tickets, and a workload report.

Chosen module: **Files** (atomic CSV workload export).

## Stack and dependencies

- JDK 25, no preview features
- Maven 3.10+
- Spring Boot **4.2.0** (pinned in the parent in `pom.xml`)
- JUnit Jupiter (comes with the Spring Boot test starter)

Dependencies in `pom.xml`:

| Dependency | Purpose |
|------------|---------|
| `spring-boot-starter-webmvc` | REST controllers, embedded Tomcat, JSON serialization |
| `spring-boot-starter-validation` | Jakarta Bean Validation for request bodies |
| `spring-boot-starter-webmvc-test` | JUnit Jupiter, AssertJ, Mockito, MockMvc for tests |

## Build, run, and test

Run from `final/`:

```bash
mvn verify                 # build and run all tests
mvn spring-boot:run        # start on http://localhost:8080
```

Or build a jar and run it:

```bash
mvn clean package
java -jar target/repairdesk-1.0.0.jar
```

The application needs JDK 25 or newer.

## Demo data

Seed data is created on every startup because storage is in memory:

- Technicians: `1` Alice, `2` Bob
- Ticket `1`: Laptop, `NORMAL`, `RECEIVED` (available for assignment)
- Ticket `2`: Phone, `URGENT`, `IN_PROGRESS`, technician `1`
  (received 10 hours ago, deadline was 8 hours after reception, so it is overdue)
- Ticket `3`: Tablet, `NORMAL`, `READY`, technician `2`, resolution `Screen replaced`

A newly created ticket in a fresh run gets ID `4`. Restarting resets tickets and
technicians.

## HTTP chain from reception to issuance

Create a ticket:

```bash
curl -i -X POST localhost:8080/tickets \
  -H 'Content-Type: application/json' \
  -d '{"deviceName":"Monitor","issueDescription":"No signal","priority":"URGENT"}'
```

The response is `201` with a `Location` header such as `/tickets/4`, the ticket
DTO, reception time, and a deadline 8 hours after reception. Without `priority`
the ticket is `NORMAL` with a 48-hour deadline.

Assign a technician, complete the repair, and issue the device:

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

Read the ticket and the reports:

```bash
curl localhost:8080/tickets/4
curl 'localhost:8080/tickets?status=IN_PROGRESS&priority=URGENT'
curl localhost:8080/reports/workload
```

`GET /tickets` applies both filters together and sorts by `URGENT` before
`NORMAL`, then reception time, then ID. The workload report always contains all
four status counts, including zeros, plus `overdueCount`.

## Example failures

Unknown ticket:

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

Invalid transition (ticket `1` is still `RECEIVED`):

```bash
curl -i -X PATCH localhost:8080/tickets/1/status \
  -H 'Content-Type: application/json' \
  -d '{"status":"ISSUED"}'
```

The result is `409` with `code: INVALID_TRANSITION`. Other problem codes are
`INVALID_REQUEST` (400), `TECHNICIAN_NOT_FOUND` (404), and
`REPORT_EXPORT_FAILED` (500).

## YAML override and validation

SLA values are in `src/main/resources/application.yml`:

```yaml
repair:
  sla:
    normal: 48h
    urgent: 8h
```

Override without rebuilding:

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=4h
```

On restart, a new urgent ticket gets a deadline 4 hours after reception; a normal
ticket still gets 48 hours. The values are bound by `SlaProperties`
(`@ConfigurationProperties` with `Duration`) and turned into the domain
`RepairSla`. Missing, zero, negative, or `urgent >= normal` values stop startup
with a configuration error. For example, this command fails at startup:

```bash
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=60h
```

## Files module: CSV workload export

The module is built in; no extra profile or local service is needed.

```bash
curl -i -X POST localhost:8080/reports/workload/export
cat target/reports/workload.csv
```

The directory is set in YAML (`repair.report.directory`, default
`target/reports`). The CSV is UTF-8 with a header and one row per status plus an
overdue row:

```csv
status,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,0
OVERDUE,1
```

The exporter writes `workload.csv.tmp` in the same directory and publishes it
with `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`. If atomic move is not
supported, the request fails with `500 REPORT_EXPORT_FAILED`; the previous
`workload.csv` is not replaced. A failed update also leaves the previously
published file accessible (covered by `CsvWorkloadReportExporterTest`).

## Architecture

```text
domain/          Ticket, statuses, priority, SLA, transition and overdue rules,
                 TicketRepository/TechnicianRepository interfaces
application/     TicketService, ReportService, application exceptions
config/          Clock and service beans, SLA/report properties, seed data
infrastructure/  In-memory repositories, CSV exporter
web/             REST controllers, DTOs, ticket mapper, Problem Details handler
```

Dependencies point inward: `domain` has no Spring imports, `application` uses
only domain types, and Spring/storage/HTTP classes sit outside.

- Transition rules and deadline calculation exist only in `Ticket`.
- `POST /tickets` uses the injected `Clock`, so unit tests can fix time.
- Technician assignment is an atomic check-and-update in
  `InMemoryTicketRepository.assignTechnician`: the method holds one lock, calls
  the domain transition, and returns `false` for the loser. The service maps that
  to `409 INVALID_TRANSITION`, so exactly one technician is saved.
- `Clock` and both application services are declared as `@Bean`s in
  `RepairDeskConfiguration`; `@ConfigurationProperties` values reach the service
  through the `RepairSla` bean.
- `TicketMapper` is the outer `@Component` that converts a ticket to the shared
  DTO for create, read, and status change.

## Tests

`mvn verify` runs:

- `TicketServiceTest` - fixed `Clock`, both deadlines, overdue exactly at/after
  the deadline, full lifecycle, forbidden transition, combined filters, sorting
- `ReportServiceTest` - report with zero counts
- `TicketControllerTest` - 201 with `Location`, successful status change, 400,
  404, 409 with problem `code`
- `RepairDeskIntegrationTest` - real HTTP request through controller, service,
  and storage, reception to issuance
- `SlaOverrideTest` - `repair.sla.urgent=4h` changes new urgent deadlines
- `InvalidSlaStartupTest` - invalid duration combination stops startup
- `TicketAssignmentConcurrencyTest` - synchronized concurrent assignments, one
  success with a bounded timeout, saved technician matches the winner
- `CsvWorkloadReportExporterTest` - CSV format and failed-update boundary

The whole suite runs without Docker or external services.
