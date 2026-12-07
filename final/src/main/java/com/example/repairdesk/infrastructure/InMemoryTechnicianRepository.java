package com.example.repairdesk.infrastructure;

import com.example.repairdesk.domain.Technician;
import com.example.repairdesk.domain.TechnicianRepository;
import org.springframework.stereotype.Repository;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class InMemoryTechnicianRepository implements TechnicianRepository {

    private final Map<Long, Technician> technicians = new ConcurrentHashMap<>();

    @Override
    public void save(Technician technician) {
        technicians.put(technician.id(), technician);
    }

    @Override
    public Optional<Technician> findById(long id) {
        return Optional.ofNullable(technicians.get(id));
    }
}
