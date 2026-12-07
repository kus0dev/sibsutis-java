package com.example.repairdesk.domain;

import java.util.List;
import java.util.Optional;

public interface TicketRepository {

    long nextId();

    Ticket save(Ticket ticket);

    Optional<Ticket> findById(long id);

    List<Ticket> findAll();

    boolean assignTechnician(long ticketId, long technicianId);
}
