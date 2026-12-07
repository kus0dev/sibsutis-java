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
