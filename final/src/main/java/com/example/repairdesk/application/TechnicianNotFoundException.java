package com.example.repairdesk.application;

public class TechnicianNotFoundException extends RuntimeException {

    public TechnicianNotFoundException(long id) {
        super("Technician " + id + " not found");
    }
}
