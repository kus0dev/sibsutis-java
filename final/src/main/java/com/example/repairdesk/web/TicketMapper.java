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
