package com.example.repairdesk.infrastructure.report;

import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.config.ReportProperties;
import com.example.repairdesk.domain.TicketStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

@Component
public class CsvWorkloadReportExporter {

    private static final String FILE_NAME = "workload.csv";
    private static final String TEMP_FILE_NAME = "workload.csv.tmp";

    private final Path directory;

    public CsvWorkloadReportExporter(ReportProperties properties) {
        if (properties.directory() == null) {
            throw new IllegalArgumentException("repair.report.directory is required");
        }
        this.directory = properties.directory();
    }

    public String export(WorkloadReport report) {
        String csv = toCsv(report);
        Path target = directory.resolve(FILE_NAME);
        Path temp = directory.resolve(TEMP_FILE_NAME);

        try {
            Files.createDirectories(directory);
            Files.writeString(temp, csv, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);

            try {
                Files.move(temp, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                throw new ReportExportException(
                        "Atomic publish is not supported for " + target, e);
            }
        } catch (IOException e) {
            throw new ReportExportException(
                    "Could not publish workload report to " + target, e);
        }
        return csv;
    }

    private String toCsv(WorkloadReport report) {
        StringBuilder csv = new StringBuilder("status,count\n");
        for (TicketStatus status : TicketStatus.values()) {
            csv.append(status.name())
                    .append(',')
                    .append(report.byStatus().getOrDefault(status, 0L))
                    .append('\n');
        }
        csv.append("OVERDUE,").append(report.overdueCount()).append('\n');
        return csv.toString();
    }
}
