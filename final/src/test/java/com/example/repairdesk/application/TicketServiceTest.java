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
