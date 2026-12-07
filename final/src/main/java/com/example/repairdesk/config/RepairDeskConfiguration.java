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
