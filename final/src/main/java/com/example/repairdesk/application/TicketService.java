package com.example.repairdesk.application;

import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.RepairSla;
import com.example.repairdesk.domain.TechnicianRepository;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import com.example.repairdesk.domain.TicketStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public class TicketService {

    private final TicketRepository ticketRepository;
    private final TechnicianRepository technicianRepository;
    private final Clock clock;
    private final RepairSla sla;

    public TicketService(TicketRepository ticketRepository,
                         TechnicianRepository technicianRepository,
                         Clock clock,
                         RepairSla sla) {
        this.ticketRepository = ticketRepository;
        this.technicianRepository = technicianRepository;
        this.clock = clock;
        this.sla = sla;
    }

    public Ticket create(String deviceName, String issueDescription, Priority priority) {
        Instant receivedAt = clock.instant();
        Ticket ticket = Ticket.receive(ticketRepository.nextId(), deviceName,
                issueDescription, priority, receivedAt, sla);
        return ticketRepository.save(ticket);
    }

    public Ticket find(long id) {
        return ticketRepository.findById(id)
                .orElseThrow(() -> new TicketNotFoundException(id));
    }

    public List<Ticket> search(TicketStatus status, Priority priority) {
        return ticketRepository.findAll().stream()
                .filter(ticket -> status == null || ticket.getStatus() == status)
                .filter(ticket -> priority == null || ticket.getPriority() == priority)
                .sorted(Comparator
                        .comparingInt((Ticket ticket) -> ticket.getPriority() == Priority.URGENT ? 0 : 1)
                        .thenComparing(Ticket::getReceivedAt)
                        .thenComparingLong(Ticket::getId))
                .toList();
    }

    public Ticket changeStatus(long id, TicketStatus newStatus, Long technicianId, String resolution) {
        if (newStatus == null) {
            throw new InvalidRequestException("status is required");
        }
        if (newStatus == TicketStatus.IN_PROGRESS && technicianId == null) {
            throw new InvalidRequestException("technicianId is required for IN_PROGRESS");
        }
        if (newStatus == TicketStatus.READY && (resolution == null || resolution.isBlank())) {
            throw new InvalidRequestException("resolution is required for READY");
        }

        Ticket ticket = find(id);
        switch (newStatus) {
            case RECEIVED -> ticket.requireTransitionTo(TicketStatus.RECEIVED);
            case IN_PROGRESS -> assignTechnician(id, ticket, technicianId);
            case READY -> completeRepair(ticket, resolution);
            case ISSUED -> issue(ticket);
        }
        return find(id);
    }

    private void assignTechnician(long id, Ticket ticket, long technicianId) {
        ticket.requireTransitionTo(TicketStatus.IN_PROGRESS);
        technicianRepository.findById(technicianId)
                .orElseThrow(() -> new TechnicianNotFoundException(technicianId));
        if (!ticketRepository.assignTechnician(id, technicianId)) {
            throw new InvalidTransitionException(
                    "Ticket " + id + " was already assigned to another technician");
        }
    }

    private void completeRepair(Ticket ticket, String resolution) {
        ticket.requireTransitionTo(TicketStatus.READY);
        ticket.completeRepair(resolution);
        ticketRepository.save(ticket);
    }

    private void issue(Ticket ticket) {
        ticket.requireTransitionTo(TicketStatus.ISSUED);
        ticket.issue();
        ticketRepository.save(ticket);
    }
}
