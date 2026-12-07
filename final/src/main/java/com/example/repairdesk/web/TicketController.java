package com.example.repairdesk.web;

import com.example.repairdesk.application.TicketService;
import com.example.repairdesk.domain.Priority;
import com.example.repairdesk.domain.Ticket;
import com.example.repairdesk.domain.TicketStatus;
import com.example.repairdesk.web.dto.CreateTicketRequest;
import com.example.repairdesk.web.dto.StatusChangeRequest;
import com.example.repairdesk.web.dto.TicketResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/tickets")
public class TicketController {

    private final TicketService ticketService;
    private final TicketMapper ticketMapper;

    public TicketController(TicketService ticketService, TicketMapper ticketMapper) {
        this.ticketService = ticketService;
        this.ticketMapper = ticketMapper;
    }

    @PostMapping
    public ResponseEntity<TicketResponse> create(@Valid @RequestBody CreateTicketRequest request) {
        Ticket ticket = ticketService.create(
                request.deviceName(), request.issueDescription(), request.priority());
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(ticket.getId())
                .toUri();
        return ResponseEntity.created(location).body(ticketMapper.toResponse(ticket));
    }

    @GetMapping("/{id}")
    public TicketResponse find(@PathVariable long id) {
        return ticketMapper.toResponse(ticketService.find(id));
    }

    @GetMapping
    public List<TicketResponse> search(@RequestParam(required = false) TicketStatus status,
                                       @RequestParam(required = false) Priority priority) {
        return ticketService.search(status, priority).stream()
                .map(ticketMapper::toResponse)
                .toList();
    }

    @PatchMapping("/{id}/status")
    public TicketResponse changeStatus(@PathVariable long id,
                                       @Valid @RequestBody StatusChangeRequest request) {
        Ticket ticket = ticketService.changeStatus(
                id, request.status(), request.technicianId(), request.resolution());
        return ticketMapper.toResponse(ticket);
    }
}
