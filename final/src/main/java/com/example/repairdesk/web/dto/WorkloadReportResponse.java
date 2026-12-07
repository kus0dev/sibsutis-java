package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.TicketStatus;

import java.util.Map;

public record WorkloadReportResponse(Map<TicketStatus, Long> byStatus, long overdueCount) {
}
