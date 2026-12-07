package com.example.repairdesk.domain;

import java.time.Duration;

public record RepairSla(Duration normal, Duration urgent) {

    public RepairSla {
        requirePositive("normal", normal);
        requirePositive("urgent", urgent);
        if (urgent.compareTo(normal) >= 0) {
            throw new IllegalArgumentException("repair.sla.urgent must be less than repair.sla.normal");
        }
    }

    public Duration forPriority(Priority priority) {
        return priority == Priority.URGENT ? urgent : normal;
    }

    private static void requirePositive(String name, Duration value) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("repair.sla." + name + " must be positive");
        }
    }
}
