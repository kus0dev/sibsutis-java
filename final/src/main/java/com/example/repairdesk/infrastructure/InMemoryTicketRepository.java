package com.example.repairdesk.infrastructure;

import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Repository
public class InMemoryTicketRepository implements TicketRepository {

    private final Map<Long, Ticket> tickets = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final Object assignmentLock = new Object();

    @Override
    public long nextId() {
        return sequence.incrementAndGet();
    }

    @Override
    public Ticket save(Ticket ticket) {
        tickets.put(ticket.getId(), ticket);
        return ticket;
    }

    @Override
    public Optional<Ticket> findById(long id) {
        return Optional.ofNullable(tickets.get(id));
    }

    @Override
    public List<Ticket> findAll() {
        return List.copyOf(tickets.values());
    }

    @Override
    public boolean assignTechnician(long ticketId, long technicianId) {
        synchronized (assignmentLock) {
            Ticket ticket = tickets.get(ticketId);
            if (ticket == null) {
                return false;
            }
            try {
                ticket.assignTechnician(technicianId);
                return true;
            } catch (InvalidTransitionException e) {
                return false;
            }
        }
    }
}
