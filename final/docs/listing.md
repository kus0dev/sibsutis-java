# Итоговый проект RepairDesk — листинги

Полные исходные листинги проекта. В заголовке каждого листинга указан путь к файлу.

## Содержание

- Конфигурация сборки и приложения
- Точка входа и доменная модель
- Прикладной слой
- Инфраструктура
- Конфигурация приложения
- HTTP-слой
- Тесты

---

## Конфигурация сборки и приложения

### pom.xml

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>4.2.0</version>
        <relativePath/>
    </parent>

    <groupId>com.example</groupId>
    <artifactId>repairdesk</artifactId>
    <version>1.0.0</version>
    <name>RepairDesk</name>
    <description>Device repair ticket application</description>

    <properties>
        <java.version>25</java.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <dependencies>
        <!-- REST controllers, embedded Tomcat, Jackson JSON. -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webmvc</artifactId>
        </dependency>

        <!-- Jakarta Bean Validation for HTTP request bodies. -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>

        <!-- JUnit Jupiter, AssertJ, Mockito and MockMvc support. -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webmvc-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

### src/main/resources/application.yml

```yaml
spring:
  application:
    name: repairdesk

repair:
  sla:
    normal: 48h
    urgent: 8h
  report:
    directory: target/reports
```

---

## Точка входа и доменная модель

### src/main/java/com/example/repairdesk/RepairDeskApplication.java

```java
package com.example.repairdesk;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class RepairDeskApplication {

    public static void main(String[] args) {
        SpringApplication.run(RepairDeskApplication.class, args);
    }
}
```

### src/main/java/com/example/repairdesk/domain/TicketStatus.java

```java
package com.example.repairdesk.domain;

public enum TicketStatus {
    RECEIVED,
    IN_PROGRESS,
    READY,
    ISSUED
}
```

### src/main/java/com/example/repairdesk/domain/Priority.java

```java
package com.example.repairdesk.domain;

public enum Priority {
    NORMAL,
    URGENT
}
```

### src/main/java/com/example/repairdesk/domain/RepairSla.java

```java
package com.example.repairdesk.domain;

import java.time.Duration;

public record RepairSla(Duration normal, Duration urgent) {

    public RepairSla {
        requirePositive("normal", normal);
        requirePositive("urgent", urgent);
        if (urgent.compareTo(normal) >= 0) {
            throw new IllegalArgumentException("repair.sla.urgent must be less than repair.sla.normal");
        }
    }

    public Duration forPriority(Priority priority) {
        return priority == Priority.URGENT ? urgent : normal;
    }

    private static void requirePositive(String name, Duration value) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("repair.sla." + name + " must be positive");
        }
    }
}
```

### src/main/java/com/example/repairdesk/domain/Ticket.java

```java
package com.example.repairdesk.domain;

import java.time.Duration;
import java.time.Instant;

public class Ticket {

    private final long id;
    private final String deviceName;
    private final String issueDescription;
    private final Priority priority;
    private final Instant receivedAt;
    private final Instant deadline;
    private TicketStatus status;
    private Long technicianId;
    private String resolution;

    private Ticket(long id, String deviceName, String issueDescription, Priority priority,
                   Instant receivedAt, Instant deadline) {
        this.id = id;
        this.deviceName = deviceName;
        this.issueDescription = issueDescription;
        this.priority = priority;
        this.receivedAt = receivedAt;
        this.deadline = deadline;
        this.status = TicketStatus.RECEIVED;
    }

    public static Ticket receive(long id, String deviceName, String issueDescription,
                                 Priority priority, Instant receivedAt, RepairSla sla) {
        requireText(deviceName, "deviceName");
        requireText(issueDescription, "issueDescription");
        if (receivedAt == null) {
            throw new IllegalArgumentException("receivedAt is required");
        }
        if (sla == null) {
            throw new IllegalArgumentException("sla is required");
        }
        Priority actualPriority = priority == null ? Priority.NORMAL : priority;
        Duration duration = sla.forPriority(actualPriority);
        return new Ticket(id, deviceName, issueDescription, actualPriority,
                receivedAt, receivedAt.plus(duration));
    }

    public void requireTransitionTo(TicketStatus target) {
        if (!isAllowed(target)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " cannot change status from " + status + " to " + target);
        }
    }

    public void assignTechnician(long technicianId) {
        requireTransitionTo(TicketStatus.IN_PROGRESS);
        this.technicianId = technicianId;
        this.status = TicketStatus.IN_PROGRESS;
    }

    public void completeRepair(String resolution) {
        requireTransitionTo(TicketStatus.READY);
        if (resolution == null || resolution.isBlank()) {
            throw new IllegalArgumentException("resolution is required");
        }
        this.resolution = resolution;
        this.status = TicketStatus.READY;
    }

    public void issue() {
        requireTransitionTo(TicketStatus.ISSUED);
        this.status = TicketStatus.ISSUED;
    }

    public boolean isOverdue(Instant now) {
        boolean open = status == TicketStatus.RECEIVED || status == TicketStatus.IN_PROGRESS;
        return open && now.isAfter(deadline);
    }

    private boolean isAllowed(TicketStatus target) {
        return switch (status) {
            case RECEIVED -> target == TicketStatus.IN_PROGRESS;
            case IN_PROGRESS -> target == TicketStatus.READY;
            case READY -> target == TicketStatus.ISSUED;
            case ISSUED -> false;
        };
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }

    public long getId() {
        return id;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public String getIssueDescription() {
        return issueDescription;
    }

    public Priority getPriority() {
        return priority;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public Long getTechnicianId() {
        return technicianId;
    }

    public String getResolution() {
        return resolution;
    }
}
```

### src/main/java/com/example/repairdesk/domain/Technician.java

```java
package com.example.repairdesk.domain;

public record Technician(long id, String name) {
}
```

### src/main/java/com/example/repairdesk/domain/TicketRepository.java

```java
package com.example.repairdesk.domain;

import java.util.List;
import java.util.Optional;

public interface TicketRepository {

    long nextId();

    Ticket save(Ticket ticket);

    Optional<Ticket> findById(long id);

    List<Ticket> findAll();

    boolean assignTechnician(long ticketId, long technicianId);
}
```

### src/main/java/com/example/repairdesk/domain/TechnicianRepository.java

```java
package com.example.repairdesk.domain;

import java.util.Optional;

public interface TechnicianRepository {

    void save(Technician technician);

    Optional<Technician> findById(long id);
}
```

### src/main/java/com/example/repairdesk/domain/InvalidTransitionException.java

```java
package com.example.repairdesk.domain;

public class InvalidTransitionException extends RuntimeException {

    public InvalidTransitionException(String message) {
        super(message);
    }
}
```

---

## Прикладной слой

### src/main/java/com/example/repairdesk/application/TicketService.java

```java
package com.example.repairdesk.application;

import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.RepairSla;
import com.example.repairdesk.domain.TechnicianRepository;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import com.example.repairdesk.domain.TicketStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public class TicketService {

    private final TicketRepository ticketRepository;
    private final TechnicianRepository technicianRepository;
    private final Clock clock;
    private final RepairSla sla;

    public TicketService(TicketRepository ticketRepository,
                         TechnicianRepository technicianRepository,
                         Clock clock,
                         RepairSla sla) {
        this.ticketRepository = ticketRepository;
        this.technicianRepository = technicianRepository;
        this.clock = clock;
        this.sla = sla;
    }

    public Ticket create(String deviceName, String issueDescription, Priority priority) {
        Instant receivedAt = clock.instant();
        Ticket ticket = Ticket.receive(ticketRepository.nextId(), deviceName,
                issueDescription, priority, receivedAt, sla);
        return ticketRepository.save(ticket);
    }

    public Ticket find(long id) {
        return ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException(id));
    }

    public List<Ticket> search(TicketStatus status, Priority priority) {
        return ticketRepository.findAll().stream()
                .filter(ticket -> status == null || ticket.getStatus() == status)
                .filter(ticket -> priority == null || ticket.getPriority() == priority)
                .sorted(Comparator
                        .comparingInt((Ticket ticket) -> ticket.getPriority() == Priority.URGENT ? 0 : 1)
                        .thenComparing(Ticket::getReceivedAt)
                        .thenComparingLong(Ticket::getId))
                .toList();
    }

    public Ticket changeStatus(long id, TicketStatus newStatus, Long technicianId, String resolution) {
        if (newStatus == null) {
            throw new InvalidRequestException("status is required");
        }
        if (newStatus == TicketStatus.IN_PROGRESS && technicianId == null) {
            throw new InvalidRequestException("technicianId is required for IN_PROGRESS");
        }
        if (newStatus == TicketStatus.READY && (resolution == null || resolution.isBlank())) {
            throw new InvalidRequestException("resolution is required for READY");
        }

        Ticket ticket = find(id);
        switch (newStatus) {
            case RECEIVED -> ticket.requireTransitionTo(TicketStatus.RECEIVED);
            case IN_PROGRESS -> assignTechnician(id, ticket, technicianId);
            case READY -> completeRepair(ticket, resolution);
            case ISSUED -> issue(ticket);
        }
        return find(id);
    }

    private void assignTechnician(long id, Ticket ticket, long technicianId) {
        ticket.requireTransitionTo(TicketStatus.IN_PROGRESS);
        technicianRepository.findById(technicianId)
                .orElseThrow(() -> new TechnicianNotFoundException(technicianId));
        if (!ticketRepository.assignTechnician(id, technicianId)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " was already assigned to another technician");
        }
    }

    private void completeRepair(Ticket ticket, String resolution) {
        ticket.requireTransitionTo(TicketStatus.READY);
        ticket.completeRepair(resolution);
        ticketRepository.save(ticket);
    }

    private void issue(Ticket ticket) {
        ticket.requireTransitionTo(TicketStatus.ISSUED);
        ticket.issue();
        ticketRepository.save(ticket);
    }
}
```

### src/main/java/com/example/repairdesk/application/ReportService.java

```java
package com.example.repairdesk.application;

import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import com.example.repairdesk.domain.TicketStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class ReportService {

    private final TicketRepository ticketRepository;
    private final Clock clock;

    public ReportService(TicketRepository ticketRepository, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.clock = clock;
    }

    public WorkloadReport getWorkload() {
        List<Ticket> tickets = ticketRepository.findAll();
        Instant now = clock.instant();

        Map<TicketStatus, Long> counts = tickets.stream()
                .collect(Collectors.groupingBy(
                        Ticket::getStatus,
                        () -> new EnumMap<>(TicketStatus.class),
                        Collectors.counting()));

        Map<TicketStatus, Long> byStatus = new EnumMap<>(TicketStatus.class);
        for (TicketStatus status : TicketStatus.values()) {
            byStatus.put(status, counts.getOrDefault(status, 0L));
        }

        long overdueCount = tickets.stream()
                .filter(ticket -> ticket.isOverdue(now))
                .count();

        return new WorkloadReport(byStatus, overdueCount);
    }
}
```

### src/main/java/com/example/repairdesk/application/WorkloadReport.java

```java
package com.example.repairdesk.application;

import com.example.repairdesk.domain.TicketStatus;

import java.util.Map;

public record WorkloadReport(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
```

### src/main/java/com/example/repairdesk/application/InvalidRequestException.java

```java
package com.example.repairdesk.application;

public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
```

### src/main/java/com/example/repairdesk/application/TicketNotFoundException.java

```java
package com.example.repairdesk.application;

public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException(long id) {
        super("Ticket " + id + " not found");
    }
}
```

### src/main/java/com/example/repairdesk/application/TechnicianNotFoundException.java

```java
package com.example.repairdesk.application;

public class TechnicianNotFoundException extends RuntimeException {

    public TechnicianNotFoundException(long id) {
        super("Technician " + id + " not found");
    }
}
```

---

## Инфраструктура

### src/main/java/com/example/repairdesk/infrastructure/InMemoryTicketRepository.java

```java
package com.example.repairdesk.infrastructure;

import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class InMemoryTicketRepository implements TicketRepository {

    private final Map<Long, Ticket> tickets = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Object assignmentLock = new Object();

    @Override
    public long nextId() {
        return sequence.incrementAndGet();
    }

    @Override
    public Ticket save(Ticket ticket) {
        tickets.put(ticket.getId(), ticket);
        return ticket;
    }

    @Override
    public Optional<Ticket> findById(long id) {
        return Optional.ofNullable(tickets.get(id));
    }

    @Override
    public List<Ticket> findAll() {
        return List.copyOf(tickets.values());
    }

    @Override
    public boolean assignTechnician(long ticketId, long technicianId) {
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
    }
}
```

### src/main/java/com/example/repairdesk/infrastructure/InMemoryTechnicianRepository.java

```java
package com.example.repairdesk.infrastructure;

import com.example.repairdesk.domain.Technician;
import com.example.repairdesk.domain.TechnicianRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class InMemoryTechnicianRepository implements TechnicianRepository {

    private final Map<Long, Technician> technicians = new ConcurrentHashMap<>();

    @Override
    public void save(Technician technician) {
        technicians.put(technician.id(), technician);
    }

    @Override
    public Optional<Technician> findById(long id) {
        return Optional.ofNullable(technicians.get(id));
    }
}
```

### src/main/java/com/example/repairdesk/infrastructure/report/CsvWorkloadReportExporter.java

```java
package com.example.repairdesk.infrastructure.report;

import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.config.ReportProperties;
import com.example.repairdesk.domain.TicketStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

@Component
public class CsvWorkloadReportExporter {

    private static final String FILE_NAME = "workload.csv";
    private static final String TEMP_FILE_NAME = "workload.csv.tmp";

    private final Path directory;

    public CsvWorkloadReportExporter(ReportProperties properties) {
        if (properties.directory() == null) {
            throw new IllegalArgumentException("repair.report.directory is required");
        }
        this.directory = properties.directory();
    }

    public String export(WorkloadReport report) {
        String csv = toCsv(report);
        Path target = directory.resolve(FILE_NAME);
        Path temp = directory.resolve(TEMP_FILE_NAME);

        try {
            Files.createDirectories(directory);
            Files.writeString(temp, csv, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);

            try {
                Files.move(temp, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                throw new ReportExportException(
                        "Atomic publish is not supported for " + target, e);
            }
        } catch (IOException e) {
            throw new ReportExportException(
                    "Could not publish workload report to " + target, e);
        }
        return csv;
    }

    private String toCsv(WorkloadReport report) {
        StringBuilder csv = new StringBuilder("status,count\n");
        for (TicketStatus status : TicketStatus.values()) {
            csv.append(status.name())
                    .append(',')
                    .append(report.byStatus().getOrDefault(status, 0L))
                    .append('\n');
        }
        csv.append("OVERDUE,").append(report.overdueCount()).append('\n');
        return csv.toString();
    }
}
```

### src/main/java/com/example/repairdesk/infrastructure/report/ReportExportException.java

```java
package com.example.repairdesk.infrastructure.report;

public class ReportExportException extends RuntimeException {

    public ReportExportException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

---

## Конфигурация приложения

### src/main/java/com/example/repairdesk/config/RepairDeskConfiguration.java

```java
package com.example.repairdesk.config;

import com.example.repairdesk.application.ReportService;
import com.example.repairdesk.application.TicketService;
import com.example.repairdesk.domain.RepairSla;
import com.example.repairdesk.domain.TechnicianRepository;
import com.example.repairdesk.domain.TicketRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({SlaProperties.class, ReportProperties.class})
public class RepairDeskConfiguration {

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

    @Bean
    public ReportService reportService(TicketRepository ticketRepository, Clock clock) {
        return new ReportService(ticketRepository, clock);
    }
}
```

### src/main/java/com/example/repairdesk/config/SlaProperties.java

```java
package com.example.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "repair.sla")
public class SlaProperties {

    private Duration normal;
    private Duration urgent;

    public Duration getNormal() {
        return normal;
    }

    public void setNormal(Duration normal) {
        this.normal = normal;
    }

    public Duration getUrgent() {
        return urgent;
    }

    public void setUrgent(Duration urgent) {
        this.urgent = urgent;
    }
}
```

### src/main/java/com/example/repairdesk/config/ReportProperties.java

```java
package com.example.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

@ConfigurationProperties(prefix = "repair.report")
public record ReportProperties(Path directory) {
}
```

### src/main/java/com/example/repairdesk/config/SeedDataConfiguration.java

```java
package com.example.repairdesk.config;

import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.RepairSla;
import com.example.repairdesk.domain.Technician;
import com.example.repairdesk.domain.TechnicianRepository;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Configuration
public class SeedDataConfiguration {

    @Bean
    public ApplicationRunner seedData(TicketRepository ticketRepository,
                                      TechnicianRepository technicianRepository,
                                      RepairSla sla,
                                      Clock clock) {
        return args -> {
            if (!ticketRepository.findAll().isEmpty()) {
                return;
            }

            technicianRepository.save(new Technician(1, "Alice"));
            technicianRepository.save(new Technician(2, "Bob"));

            Instant now = clock.instant();

            Ticket received = Ticket.receive(ticketRepository.nextId(), "Laptop",
                    "Does not power on", Priority.NORMAL, now.minus(Duration.ofHours(2)), sla);
            ticketRepository.save(received);

            Ticket inProgress = Ticket.receive(ticketRepository.nextId(), "Phone",
                    "Broken charging port", Priority.URGENT, now.minus(Duration.ofHours(10)), sla);
            inProgress.assignTechnician(1);
            ticketRepository.save(inProgress);

            Ticket ready = Ticket.receive(ticketRepository.nextId(), "Tablet",
                    "Cracked screen", Priority.NORMAL, now.minus(Duration.ofDays(3)), sla);
            ready.assignTechnician(2);
            ready.completeRepair("Screen replaced");
            ticketRepository.save(ready);
        };
    }
}
```

---

## HTTP-слой

### src/main/java/com/example/repairdesk/web/TicketController.java

```java
package com.example.repairdesk.web;

import com.example.repairdesk.application.TicketService;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketStatus;
import com.example.repairdesk.web.dto.CreateTicketRequest;
import com.example.repairdesk.web.dto.StatusChangeRequest;
import com.example.repairdesk.web.dto.TicketResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/tickets")
public class TicketController {

    private final TicketService ticketService;
    private final TicketMapper ticketMapper;

    public TicketController(TicketService ticketService, TicketMapper ticketMapper) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
    }

    @PostMapping
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        Ticket ticket = ticketService.create(
                request.deviceName(), request.issueDescription(), request.priority());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(ticket.getId())
                .toUri();
        return ResponseEntity.created(location).body(ticketMapper.toResponse(ticket));
    }

    @GetMapping("/{id}")
    public TicketResponse find(@PathVariable long id) {
        return ticketMapper.toResponse(ticketService.find(id));
    }

    @GetMapping
    public List<TicketResponse> search(@RequestParam(required = false) TicketStatus status,
                                       @RequestParam(required = false) Priority priority) {
        return ticketService.search(status, priority).stream()
                .map(ticketMapper::toResponse)
                .toList();
    }

    @PatchMapping("/{id}/status")
    public TicketResponse changeStatus(@PathVariable long id,
                                       @Valid @RequestBody StatusChangeRequest request) {
        Ticket ticket = ticketService.changeStatus(
                id, request.status(), request.technicianId(), request.resolution());
        return ticketMapper.toResponse(ticket);
    }
}
```

### src/main/java/com/example/repairdesk/web/ReportController.java

```java
package com.example.repairdesk.web;

import com.example.repairdesk.application.ReportService;
import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.infrastructure.report.CsvWorkloadReportExporter;
import com.example.repairdesk.web.dto.WorkloadReportResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
public class ReportController {

    private final ReportService reportService;
    private final CsvWorkloadReportExporter reportExporter;

    public ReportController(ReportService reportService,
                            CsvWorkloadReportExporter reportExporter) {
        this.reportService = reportService;
        this.reportExporter = reportExporter;
    }

    @GetMapping("/workload")
    public WorkloadReportResponse workload() {
        WorkloadReport report = reportService.getWorkload();
        return new WorkloadReportResponse(report.byStatus(), report.overdueCount());
    }

    @PostMapping(value = "/workload/export", produces = "text/csv")
    public ResponseEntity<String> exportWorkload() {
        String csv = reportExporter.export(reportService.getWorkload());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"workload.csv\"")
                .body(csv);
    }
}
```

### src/main/java/com/example/repairdesk/web/TicketMapper.java

```java
package com.example.repairdesk.web;

import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.web.dto.TicketResponse;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
public class TicketMapper {

    private final Clock clock;

    public TicketMapper(Clock clock) {
        this.clock = clock;
    }

    public TicketResponse toResponse(Ticket ticket) {
        return new TicketResponse(
                ticket.getId(),
                ticket.getDeviceName(),
                ticket.getIssueDescription(),
                ticket.getPriority(),
                ticket.getStatus(),
                ticket.getReceivedAt(),
                ticket.getDeadline(),
                ticket.getTechnicianId(),
                ticket.getResolution(),
                ticket.isOverdue(clock.instant()));
    }
}
```

### src/main/java/com/example/repairdesk/web/ApiExceptionHandler.java

```java
package com.example.repairdesk.web;

import com.example.repairdesk.application.InvalidRequestException;
import com.example.repairdesk.application.TechnicianNotFoundException;
import com.example.repairdesk.application.TicketNotFoundException;
import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.infrastructure.report.ReportExportException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(TicketNotFoundException.class)
    public ResponseEntity<ProblemDetail> ticketNotFound(TicketNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND",
                "Ticket not found", exception.getMessage());
    }

    @ExceptionHandler(TechnicianNotFoundException.class)
    public ResponseEntity<ProblemDetail> technicianNotFound(TechnicianNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TECHNICIAN_NOT_FOUND",
                "Technician not found", exception.getMessage());
    }

    @ExceptionHandler(InvalidTransitionException.class)
    public ResponseEntity<ProblemDetail> invalidTransition(InvalidTransitionException exception) {
        return problem(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                "Invalid transition", exception.getMessage());
    }

    @ExceptionHandler({InvalidRequestException.class, IllegalArgumentException.class})
    public ResponseEntity<ProblemDetail> invalidRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> invalidBody(MethodArgumentNotValidException exception) {
        String detail = exception.getBindingResult().getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", detail.isBlank() ? "Request validation failed" : detail);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ProblemDetail> unreadableRequest(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", "Invalid JSON or unknown status/priority value");
    }

    @ExceptionHandler(ReportExportException.class)
    public ResponseEntity<ProblemDetail> reportExport(ReportExportException exception) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_EXPORT_FAILED",
                "Report export failed", exception.getMessage());
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String code,
                                                  String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
```

### src/main/java/com/example/repairdesk/web/dto/CreateTicketRequest.java

```java
package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.Priority;
import jakarta.validation.constraints.NotBlank;

public record CreateTicketRequest(
        @NotBlank(message = "deviceName is required") String deviceName,
        @NotBlank(message = "issueDescription is required") String issueDescription,
        Priority priority) {
}
```

### src/main/java/com/example/repairdesk/web/dto/StatusChangeRequest.java

```java
package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.TicketStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record StatusChangeRequest(
        @NotNull(message = "status is required") TicketStatus status,
        Long technicianId,
        String resolution) {

    @AssertTrue(message = "technicianId is required for IN_PROGRESS")
    public boolean isTechnicianIdValid() {
        return status != TicketStatus.IN_PROGRESS || technicianId != null;
    }

    @AssertTrue(message = "resolution is required for READY")
    public boolean isResolutionValid() {
        return status != TicketStatus.READY || (resolution != null && !resolution.isBlank());
    }
}
```

### src/main/java/com/example/repairdesk/web/dto/TicketResponse.java

```java
package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.TicketStatus;

import java.time.Instant;

public record TicketResponse(
        long id,
        String deviceName,
        String issueDescription,
        Priority priority,
        TicketStatus status,
        Instant receivedAt,
        Instant deadline,
        Long technicianId,
        String resolution,
        boolean overdue) {
}
```

### src/main/java/com/example/repairdesk/web/dto/WorkloadReportResponse.java

```java
package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.TicketStatus;

import java.util.Map;

public record WorkloadReportResponse(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
```

---

## Тесты

### src/test/java/com/example/repairdesk/application/TicketServiceTest.java

```java
package com.example.repairdesk.application;

import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.RepairSla;
import com.example.repairdesk.domain.Technician;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketStatus;
import com.example.repairdesk.infrastructure.InMemoryTechnicianRepository;
import com.example.repairdesk.infrastructure.InMemoryTicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryTicketRepository ticketRepository = new InMemoryTicketRepository();
    private final InMemoryTechnicianRepository technicianRepository = new InMemoryTechnicianRepository();
    private final TicketService service = new TicketService(
            ticketRepository, technicianRepository, CLOCK,
            new RepairSla(Duration.ofHours(48), Duration.ofHours(8)));

    @BeforeEach
    void seedTechnicians() {
        technicianRepository.save(new Technician(1, "Alice"));
        technicianRepository.save(new Technician(2, "Bob"));
    }

    @Test
    void createUsesNormalDeadlineByDefault() {
        Ticket ticket = service.create("Laptop", "Does not power on", null);

        assertThat(ticket.getPriority()).isEqualTo(Priority.NORMAL);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.RECEIVED);
        assertThat(ticket.getReceivedAt()).isEqualTo(NOW);
        assertThat(ticket.getDeadline()).isEqualTo(NOW.plus(Duration.ofHours(48)));
    }

    @Test
    void createUsesUrgentDeadline() {
        Ticket ticket = service.create("Phone", "Broken port", Priority.URGENT);

        assertThat(ticket.getDeadline()).isEqualTo(NOW.plus(Duration.ofHours(8)));
    }

    @Test
    void overdueIsStrictlyAfterDeadlineAndOnlyForOpenTickets() {
        Ticket received = service.create("Laptop", "No power", null);
        assertThat(received.isOverdue(received.getDeadline())).isFalse();
        assertThat(received.isOverdue(received.getDeadline().plusMillis(1))).isTrue();

        Ticket ready = service.create("Tablet", "Cracked screen", null);
        service.changeStatus(ready.getId(), TicketStatus.IN_PROGRESS, 1L, null);
        service.changeStatus(ready.getId(), TicketStatus.READY, null, "Screen replaced");

        assertThat(ready.isOverdue(ready.getDeadline().plus(Duration.ofDays(10)))).isFalse();
    }

    @Test
    void fullLifecycleKeepsTechnicianAndResolution() {
        Ticket ticket = service.create("Laptop", "No power", null);

        Ticket inProgress = service.changeStatus(ticket.getId(), TicketStatus.IN_PROGRESS, 1L, null);
        assertThat(inProgress.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(inProgress.getTechnicianId()).isEqualTo(1L);

        Ticket ready = service.changeStatus(ticket.getId(), TicketStatus.READY, null, "Battery replaced");
        assertThat(ready.getStatus()).isEqualTo(TicketStatus.READY);
        assertThat(ready.getResolution()).isEqualTo("Battery replaced");
        assertThat(ready.getTechnicianId()).isEqualTo(1L);

        Ticket issued = service.changeStatus(ticket.getId(), TicketStatus.ISSUED, null, null);
        assertThat(issued.getStatus()).isEqualTo(TicketStatus.ISSUED);
        assertThat(issued.getResolution()).isEqualTo("Battery replaced");
        assertThat(issued.getTechnicianId()).isEqualTo(1L);
    }

    @Test
    void skippingTransitionIsForbidden() {
        Ticket ticket = service.create("Laptop", "No power", null);

        assertThatThrownBy(() -> service.changeStatus(ticket.getId(), TicketStatus.ISSUED, null, null))
                .isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void searchCombinesFilters() {
        Ticket normal = service.create("Laptop", "No power", null);
        Ticket urgentReady = service.create("Phone", "Broken port", Priority.URGENT);
        service.changeStatus(urgentReady.getId(), TicketStatus.IN_PROGRESS, 1L, null);
        service.changeStatus(urgentReady.getId(), TicketStatus.READY, null, "Port replaced");
        Ticket urgentReceived = service.create("Tablet", "Cracked screen", Priority.URGENT);

        List<Ticket> filtered = service.search(TicketStatus.READY, Priority.URGENT);

        assertThat(filtered).extracting(Ticket::getId).containsExactly(urgentReady.getId());
        assertThat(filtered).doesNotContain(normal, urgentReceived);
    }

    @Test
    void searchSortsByPriorityThenReceptionThenId() {
        Ticket normal = service.create("Laptop", "No power", null);
        Ticket urgentFirst = service.create("Phone", "Broken port", Priority.URGENT);
        Ticket urgentSecond = service.create("Tablet", "Cracked screen", Priority.URGENT);

        List<Ticket> all = service.search(null, null);

        assertThat(all).extracting(Ticket::getId)
                .containsExactly(urgentFirst.getId(), urgentSecond.getId(), normal.getId());
    }
}
```

### src/test/java/com/example/repairdesk/application/ReportServiceTest.java

```java
package com.example.repairdesk.application;

import com.example.repairdesk.domain.TicketRepository;
import com.example.repairdesk.domain.TicketStatus;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportServiceTest {

    @Test
    void reportContainsAllStatusesWithZeroWhenThereAreNoTickets() {
        TicketRepository ticketRepository = mock(TicketRepository.class);
        when(ticketRepository.findAll()).thenReturn(List.of());
        Clock clock = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
        ReportService service = new ReportService(ticketRepository, clock);

        WorkloadReport report = service.getWorkload();

        assertThat(report.byStatus())
                .containsEntry(TicketStatus.RECEIVED, 0L)
                .containsEntry(TicketStatus.IN_PROGRESS, 0L)
                .containsEntry(TicketStatus.READY, 0L)
                .containsEntry(TicketStatus.ISSUED, 0L)
                .hasSize(TicketStatus.values().length);
        assertThat(report.overdueCount()).isZero();
    }
}
```

### src/test/java/com/example/repairdesk/infrastructure/report/CsvWorkloadReportExporterTest.java

```java
package com.example.repairdesk.infrastructure.report;

import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.config.ReportProperties;
import com.example.repairdesk.domain.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvWorkloadReportExporterTest {

    @TempDir
    Path directory;

    @Test
    void exportsUtf8CsvAndPublishesIt() throws Exception {
        CsvWorkloadReportExporter exporter = new CsvWorkloadReportExporter(new ReportProperties(directory));
        WorkloadReport report = new WorkloadReport(Map.of(
                TicketStatus.RECEIVED, 1L,
                TicketStatus.IN_PROGRESS, 0L,
                TicketStatus.READY, 2L,
                TicketStatus.ISSUED, 0L), 2L);

        String csv = exporter.export(report);

        Path published = directory.resolve("workload.csv");
        assertThat(Files.readString(published, StandardCharsets.UTF_8)).isEqualTo(csv);
        assertThat(csv).startsWith("status,count\n");
        assertThat(csv).contains("RECEIVED,1\n", "READY,2\n", "OVERDUE,2\n");
        assertThat(directory.resolve("workload.csv.tmp")).doesNotExist();
    }

    @Test
    void failedUpdateKeepsPreviouslyPublishedReport() throws Exception {
        Path published = directory.resolve("workload.csv");
        Files.writeString(published, "previous report", StandardCharsets.UTF_8);

        // A directory at the temporary path makes the new write fail before publishing.
        Files.createDirectory(directory.resolve("workload.csv.tmp"));

        CsvWorkloadReportExporter exporter = new CsvWorkloadReportExporter(new ReportProperties(directory));
        WorkloadReport report = new WorkloadReport(Map.of(
                TicketStatus.RECEIVED, 0L,
                TicketStatus.IN_PROGRESS, 0L,
                TicketStatus.READY, 0L,
                TicketStatus.ISSUED, 0L), 0L);

        assertThatThrownBy(() -> exporter.export(report))
                .isInstanceOf(ReportExportException.class);

        assertThat(Files.readString(published, StandardCharsets.UTF_8)).isEqualTo("previous report");
    }
}
```

### src/test/java/com/example/repairdesk/web/TicketControllerTest.java

```java
package com.example.repairdesk.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class TicketControllerTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void createReturns201WithLocationAndTicketDto() throws Exception {
        MvcResult result = mockMvc.perform(post("/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deviceName":"Phone","issueDescription":"Cracked screen"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.priority").value("NORMAL"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.receivedAt").isNotEmpty())
                .andExpect(jsonPath("$.deadline").isNotEmpty())
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        assertThat(location).isNotNull().endsWith("/tickets/"
                + JsonPath.<Number>read(result.getResponse().getContentAsString(), "$.id"));
        mockMvc.perform(get(URI.create(location).getPath()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"));
    }

    @Test
    void statusChangeReturnsUpdatedTicket() throws Exception {
        long id = createTicket("""
                {"deviceName":"Laptop","issueDescription":"No power","priority":"URGENT"}
                """);

        mockMvc.perform(patch("/tickets/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS","technicianId":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.technicianId").value(1));
    }

    @Test
    void statusChangeWithoutRequiredFieldReturns400WithCode() throws Exception {
        long id = createTicket("""
                {"deviceName":"Laptop","issueDescription":"No power"}
                """);

        mockMvc.perform(patch("/tickets/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"READY"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void blankDeviceNameReturns400WithCode() throws Exception {
        mockMvc.perform(post("/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"deviceName":" ","issueDescription":"No power"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void unknownTicketReturns404WithCode() throws Exception {
        mockMvc.perform(get("/tickets/999999"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("TICKET_NOT_FOUND"));
    }

    @Test
    void unknownTechnicianReturns404WithCode() throws Exception {
        long id = createTicket("""
                {"deviceName":"Laptop","issueDescription":"No power"}
                """);

        mockMvc.perform(patch("/tickets/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"IN_PROGRESS","technicianId":999999}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TECHNICIAN_NOT_FOUND"));
    }

    @Test
    void forbiddenTransitionReturns409WithCode() throws Exception {
        long id = createTicket("""
                {"deviceName":"Laptop","issueDescription":"No power"}
                """);

        mockMvc.perform(patch("/tickets/{id}/status", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"ISSUED"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    private long createTicket(String json) throws Exception {
        MvcResult result = mockMvc.perform(post("/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.<Number>read(result.getResponse().getContentAsString(), "$.id").longValue();
    }
}
```

### src/test/java/com/example/repairdesk/RepairDeskIntegrationTest.java

```java
package com.example.repairdesk;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RepairDeskIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void httpRequestPassesControllerServiceAndStorageFromReceptionToIssuance() throws Exception {
        HttpResponse<String> created = post("/tickets", """
                {"deviceName":"Integration laptop","issueDescription":"No display"}
                """);

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.headers().firstValue("Location")).isPresent();
        Number createdId = JsonPath.read(created.body(), "$.id");
        long id = createdId.longValue();

        HttpResponse<String> assigned = patch("/tickets/" + id + "/status", """
                {"status":"IN_PROGRESS","technicianId":2}
                """);
        assertThat(assigned.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(assigned.body(), "$.technicianId").longValue()).isEqualTo(2);

        HttpResponse<String> ready = patch("/tickets/" + id + "/status", """
                {"status":"READY","resolution":"Display cable replaced"}
                """);
        assertThat(ready.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(ready.body(), "$.resolution")).isEqualTo("Display cable replaced");

        HttpResponse<String> issued = patch("/tickets/" + id + "/status", """
                {"status":"ISSUED"}
                """);
        assertThat(issued.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(issued.body(), "$.status")).isEqualTo("ISSUED");

        HttpResponse<String> report = get("/reports/workload");
        assertThat(report.statusCode()).isEqualTo(200);
        Number issuedCount = JsonPath.read(report.body(), "$.byStatus.ISSUED");
        assertThat(issuedCount.longValue()).isGreaterThanOrEqualTo(1);
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return send("POST", path, body);
    }

    private HttpResponse<String> patch(String path, String body) throws Exception {
        return send("PATCH", path, body);
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri(path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
```

### src/test/java/com/example/repairdesk/SlaOverrideTest.java

```java
package com.example.repairdesk;

import com.example.repairdesk.application.TicketService;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.Ticket;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "repair.sla.urgent=4h")
class SlaOverrideTest {

    @Autowired
    private TicketService ticketService;

    @Test
    void newUrgentTicketUsesOverriddenDeadline() {
        Ticket urgent = ticketService.create("Phone", "Broken port", Priority.URGENT);
        Ticket normal = ticketService.create("Laptop", "No power", null);

        assertThat(Duration.between(urgent.getReceivedAt(), urgent.getDeadline()))
                .isEqualTo(Duration.ofHours(4));
        assertThat(Duration.between(normal.getReceivedAt(), normal.getDeadline()))
                .isEqualTo(Duration.ofHours(48));
    }
}
```

### src/test/java/com/example/repairdesk/InvalidSlaStartupTest.java

```java
package com.example.repairdesk;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvalidSlaStartupTest {

    @Test
    void urgentSlaNotShorterThanNormalStopsStartup() {
        assertThatThrownBy(() -> {
            try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(RepairDeskApplication.class)
                    .web(WebApplicationType.NONE)
                    .run("--repair.sla.urgent=60h")) {
                // startup must fail before this block can finish
            }
        })
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasRootCauseMessage("repair.sla.urgent must be less than repair.sla.normal");
    }
}
```

### src/test/java/com/example/repairdesk/TicketAssignmentConcurrencyTest.java

```java
package com.example.repairdesk;

import com.example.repairdesk.application.TicketService;
import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TicketAssignmentConcurrencyTest {

    @Autowired
    private TicketService ticketService;

    @Test
    void twoConcurrentAssignmentsProduceExactlyOneSuccess() throws Exception {
        Ticket ticket = ticketService.create("Laptop", "No power", null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Attempt> first = executor.submit(assign(ticket.getId(), 1L, start));
            Future<Attempt> second = executor.submit(assign(ticket.getId(), 2L, start));
            start.countDown();

            List<Attempt> attempts = List.of(
                    first.get(5, TimeUnit.SECONDS),
                    second.get(5, TimeUnit.SECONDS));

            List<Attempt> successes = attempts.stream()
                    .filter(attempt -> attempt.failure() == null)
                    .toList();
            List<Attempt> failures = attempts.stream()
                    .filter(attempt -> attempt.failure() != null)
                    .toList();

            assertThat(successes).hasSize(1);
            assertThat(failures).hasSize(1);
            assertThat(failures.getFirst().failure()).isInstanceOf(InvalidTransitionException.class);

            Ticket saved = ticketService.find(ticket.getId());
            assertThat(saved.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(saved.getTechnicianId()).isEqualTo(successes.getFirst().technicianId());
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Attempt> assign(long ticketId, long technicianId, CountDownLatch start) {
        return () -> {
            if (!start.await(5, TimeUnit.SECONDS)) {
                return new Attempt(technicianId, new IllegalStateException("start timed out"));
            }
            try {
                ticketService.changeStatus(ticketId, TicketStatus.IN_PROGRESS, technicianId, null);
                return new Attempt(technicianId, null);
            } catch (RuntimeException exception) {
                return new Attempt(technicianId, exception);
            }
        };
    }

    private record Attempt(long technicianId, RuntimeException failure) {
    }
}
```
