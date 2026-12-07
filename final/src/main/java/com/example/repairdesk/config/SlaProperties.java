package com.example.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "repair.sla")
public class SlaProperties {

    private Duration normal;
    private Duration urgent;

    public Duration getNormal() {
        return normal;
    }

    public void setNormal(Duration normal) {
        this.normal = normal;
    }

    public Duration getUrgent() {
        return urgent;
    }

    public void setUrgent(Duration urgent) {
        this.urgent = urgent;
    }
}
