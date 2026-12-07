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
