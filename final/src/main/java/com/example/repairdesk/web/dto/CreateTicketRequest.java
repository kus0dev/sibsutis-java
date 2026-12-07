package com.example.repairdesk.web.dto;

import com.example.repairdesk.domain.Priority;
import jakarta.validation.constraints.NotBlank;

public record CreateTicketRequest(
        @NotBlank(message = "deviceName is required") String deviceName,
        @NotBlank(message = "issueDescription is required") String issueDescription,
        Priority priority) {
}
