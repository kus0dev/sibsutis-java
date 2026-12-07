# Final Project: RepairDesk

**Opened:** Saturday, 5 December 2026, 00:00  
**Deadline:** Sunday, 20 December 2026, 00:00

## Task

Create a Spring Boot application from scratch for accepting devices for repair. An employee registers a device and fault, assigns a technician, records the repair result, and issues the device to the client. The workshop sees the queue and tickets with expired repair deadlines.

**Stack:** JDK 25 (no preview features), Maven, Spring Boot 4.x, JUnit Jupiter. Pin the Spring Boot version in `pom.xml` and explain the purpose of additional dependencies.

## 1. Model and Workshop Rules

A repair ticket contains: ID, device name, issue description, priority (`NORMAL` or `URGENT`), status, reception time, and repair deadline. Technician ID appears upon assignment; resolution description appears upon repair completion. Seed two technicians and at least three tickets of different priorities and statuses, including one available for assignment.

| Action | Transition | Conditions |
|--------|------------|------------|
| Receive | → `RECEIVED` | Device name and issue description required. Default priority `NORMAL`. Reception time from injected `Clock`. Deadline = reception time + duration for priority, stored in ticket. |
| Assign technician | `RECEIVED` → `IN_PROGRESS` | Requires existing technician ID. If two requests concurrently assign different technicians to the same ticket, exactly one succeeds. The successful request's technician is saved. |
| Complete repair | `IN_PROGRESS` → `READY` | Non-empty resolution description required. Technician ID is saved. |
| Issue device | `READY` → `ISSUED` | Device can be issued only after repair completion. Ticket history remains available. |

Skipping, repeating, or reversing a transition yields a state error. A ticket is overdue if current time is strictly after the stored deadline and the ticket is in `RECEIVED` or `IN_PROGRESS`. Use `Instant` and `Duration` for calculations.

## 2. HTTP Contract

| Method & Path | Behavior |
|---------------|----------|
| `POST /tickets` | Accepts `deviceName`, `issueDescription`, optional `priority`. Returns 201, ticket DTO, and `Location` header for reading. |
| `GET /tickets/{id}` | Returns 200 and ticket DTO in any status. All model fields including deadline are available. |
| `GET /tickets` | Accepts optional `status` and `priority` filters, applied together. Sorts by priority (`URGENT` before `NORMAL`), then reception time ascending, then ID ascending. |
| `PATCH /tickets/{id}/status` | Accepts `status` and, depending on new status, `technicianId` or `resolution`. Returns 200 and updated ticket. For `IN_PROGRESS` requires `technicianId`; for `READY` requires `resolution`; for `ISSUED` no additional data. |
| `GET /reports/workload` | Returns object `byStatus` with count of tickets in each of four statuses (including zeros) and total overdue tickets in `overdueCount`. Use Stream API for aggregation. |

**Errors:** Return in Problem Details format with `code` field.
- Invalid JSON, unknown status/priority, missing or blank required text field → `400 INVALID_REQUEST`
- Unknown ticket → `404 TICKET_NOT_FOUND`
- Unknown technician → `404 TECHNICIAN_NOT_FOUND`
- Invalid transition, including losing concurrent assignment → `409 INVALID_TRANSITION`

Order of validation for status change: first request, then ticket existence, then transition validity, then technician existence (if required).

## 3. Spring Core, YAML, and Onion Architecture

| Mandatory Element | Requirement |
|-------------------|-------------|
| REST controller | `@RestController` receives requests, validates HTTP DTOs, calls services, returns HTTP responses. Error-to-HTTP conversion in outer layer, e.g., `@RestControllerAdvice`. |
| Component | Separate `@Component` with a real responsibility in outer layer, e.g., converting ticket to shared DTO for create, read, and status change. |
| Services | Application services implement ticket creation, status change, search, and report. They use domain model and repository interfaces, testable with mocks without Spring container. |
| Repositories | Repository interfaces for tickets and technicians declared in inner layer. Working implementations in outer layer, registered in container (e.g., `@Repository`). In-memory storage sufficient for base part. |
| Configuration via beans | `@Configuration` class declares at least `Clock` and one application service via `@Bean`. Dependencies injected via constructor and factory method parameters. |
| `application.yml` | Set `repair.sla.normal: 48h` and `repair.sla.urgent: 8h`. Bind via `@ConfigurationProperties` with `Duration` type. On startup, verify both durations are set, positive, and urgent < normal. Pass values to application service from configuration. |

Domain model and application scenario packages use Java and own types. Spring configuration, HTTP DTOs, and storage implementations are outside; dependencies point inward. Transition rules and deadline calculation have exactly one implementation. For technician assignment, use atomic check-and-update. Code names and comments in English.

**Demonstration:** Override `repair.sla.urgent` to `4h` without rebuilding. On restart, new urgent ticket deadline should be 4 hours after reception; normal ticket 48 hours. Invalid duration combination must stop startup with configuration error.

## 4. Choose One Module

| Module | What to Implement | Verifiable Boundary |
|--------|-------------------|---------------------|
| Files | Export workload report to CSV with header and UTF-8 encoding. Directory set in YAML. Write to temp file and publish via atomic move in same directory. Report error if atomic move unsupported. Document format. | Update error leaves previously published report accessible. |
| HTTP & Async | Ticket summary shows status, parts availability estimate, and delivery estimate. Last two from independent local HTTP stubs. Call them in parallel; set addresses and total timeout via YAML. | Error or timeout from one stub explicitly reflected in summary; successful part preserved if received before total deadline. |
| PostgreSQL | Store tickets and technicians in PostgreSQL; include schema and startup commands. Atomic assignment transition ensured at storage level. Same HTTP contract works with this adapter. | Two concurrent assignment requests for different technicians yield exactly one success. Test uses PostgreSQL. After restart, technician, status, and original deadline preserved. |
| Security & Ops | Protect status change and report via Spring Security. `TECHNICIAN` can change status; `MANAGER` can read report; health endpoint public. Test secrets supplied externally. | Anonymous gets 401 on protected route. User with wrong role gets 403. |

## 5. Automated Tests

| Level | Mandatory Proof |
|-------|-----------------|
| Unit | With fixed `Clock`, test both repair deadlines and overdue exactly at deadline and after. Test full ticket lifecycle, at least one forbidden transition, combined filters, and report with zero values. Tests run without Spring. |
| Web | Test 201 and `Location`, successful status change, one case each for 400, 404, and 409 with `code` field verification. |
| Integration | Running context passes HTTP request through controller, service, and storage. Separately test deadline change for new ticket under YAML override and startup failure for invalid duration. |
| Concurrent | Synchronize start of two assignments of same ticket to different technicians; await results with bounded timeout. Verify exactly one success and saved technician from successful operation. |
| Chosen Module | Reproduce boundary or failure from module table. |

## 6. Submission and Defense

In `README`, include:
- Build, run, and test commands
- Demo data preparation
- HTTP request chain from reception to issuance
- Example failure
- YAML override
- How to run chosen module

Mandatory tests run via `mvn verify`. If module requires local service, describe its preparation and verification command, possibly with separate Maven profile.

**On defense:** Show ticket creation, one transition, and one failure. Explain request path from REST controller to repository, where YAML is connected, and where atomicity is guaranteed. Teacher will propose a local change for 5–10 minutes. Implement it independently, show result via test or request, and explain your diff. Generative tools allowed during preparation. During the change, use IDE, code search, and documentation with generative assistants disabled.

**Grading:** Based on project and defense. Project evaluated on functionality and concurrent correctness, architecture and readability, Spring and YAML, tests, chosen module, and reproducibility. Defense evaluates explanation of project, independent change, and its verification.
