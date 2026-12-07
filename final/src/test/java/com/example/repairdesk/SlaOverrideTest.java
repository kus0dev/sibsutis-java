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
