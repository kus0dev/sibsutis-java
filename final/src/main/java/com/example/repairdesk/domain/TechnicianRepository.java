package com.example.repairdesk.domain;

import java.util.Optional;

public interface TechnicianRepository {

    void save(Technician technician);

    Optional<Technician> findById(long id);
}
