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
