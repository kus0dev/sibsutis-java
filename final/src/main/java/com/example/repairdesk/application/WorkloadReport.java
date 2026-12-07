package com.example.repairdesk.application;

import com.example.repairdesk.domain.TicketStatus;

import java.util.Map;

public record WorkloadReport(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
