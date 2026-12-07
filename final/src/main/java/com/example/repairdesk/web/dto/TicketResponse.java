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
