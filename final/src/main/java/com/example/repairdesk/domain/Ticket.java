package com.example.repairdesk.domain;

import java.time.Duration;
import java.time.Instant;

public class Ticket {

    private final long id;
    private final String deviceName;
    private final String issueDescription;
    private final Priority priority;
    private final Instant receivedAt;
    private final Instant deadline;
    private TicketStatus status;
    private Long technicianId;
    private String resolution;

    private Ticket(long id, String deviceName, String issueDescription, Priority priority,
                   Instant receivedAt, Instant deadline) {
        this.id = id;
        this.deviceName = deviceName;
        this.issueDescription = issueDescription;
        this.priority = priority;
        this.receivedAt = receivedAt;
        this.deadline = deadline;
        this.status = TicketStatus.RECEIVED;
    }

    public static Ticket receive(long id, String deviceName, String issueDescription,
                                 Priority priority, Instant receivedAt, RepairSla sla) {
        requireText(deviceName, "deviceName");
        requireText(issueDescription, "issueDescription");
        if (receivedAt == null) {
            throw new IllegalArgumentException("receivedAt is required");
        }
        if (sla == null) {
            throw new IllegalArgumentException("sla is required");
        }
        Priority actualPriority = priority == null ? Priority.NORMAL : priority;
        Duration duration = sla.forPriority(actualPriority);
        return new Ticket(id, deviceName, issueDescription, actualPriority,
                receivedAt, receivedAt.plus(duration));
    }

    public void requireTransitionTo(TicketStatus target) {
        if (!isAllowed(target)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " cannot change status from " + status + " to " + target);
        }
    }

    public void assignTechnician(long technicianId) {
        requireTransitionTo(TicketStatus.IN_PROGRESS);
        this.technicianId = technicianId;
        this.status = TicketStatus.IN_PROGRESS;
    }

    public void completeRepair(String resolution) {
        requireTransitionTo(TicketStatus.READY);
        if (resolution == null || resolution.isBlank()) {
            throw new IllegalArgumentException("resolution is required");
        }
        this.resolution = resolution;
        this.status = TicketStatus.READY;
    }

    public void issue() {
        requireTransitionTo(TicketStatus.ISSUED);
        this.status = TicketStatus.ISSUED;
    }

    public boolean isOverdue(Instant now) {
        boolean open = status == TicketStatus.RECEIVED || status == TicketStatus.IN_PROGRESS;
        return open && now.isAfter(deadline);
    }

    private boolean isAllowed(TicketStatus target) {
        return switch (status) {
            case RECEIVED -> target == TicketStatus.IN_PROGRESS;
            case IN_PROGRESS -> target == TicketStatus.READY;
            case READY -> target == TicketStatus.ISSUED;
            case ISSUED -> false;
        };
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }

    public long getId() {
        return id;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public String getIssueDescription() {
        return issueDescription;
    }

    public Priority getPriority() {
        return priority;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getDeadline() {
        return deadline;
    }

    public Long getTechnicianId() {
        return technicianId;
    }

    public String getResolution() {
        return resolution;
    }
}
