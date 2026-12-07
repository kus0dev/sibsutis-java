package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.TicketStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record StatusChangeRequest(
        @NotNull(message = "status is required") TicketStatus status,
        Long technicianId,
        String resolution) {

    @AssertTrue(message = "technicianId is required for IN_PROGRESS")
    public boolean isTechnicianIdValid() {
        return status != TicketStatus.IN_PROGRESS || technicianId != null;
    }

    @AssertTrue(message = "resolution is required for READY")
    public boolean isResolutionValid() {
        return status != TicketStatus.READY || (resolution != null && !resolution.isBlank());
    }
}
