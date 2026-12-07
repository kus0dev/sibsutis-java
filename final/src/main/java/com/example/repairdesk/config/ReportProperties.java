package com.example.repairdesk.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;

@ConfigurationProperties(prefix = "repair.report")
public record ReportProperties(Path directory) {
}
