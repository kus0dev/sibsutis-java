package com.example.repairdesk.infrastructure.report;

import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.config.ReportProperties;
import com.example.repairdesk.domain.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvWorkloadReportExporterTest {

    @TempDir
    Path directory;

    @Test
    void exportsUtf8CsvAndPublishesIt() throws Exception {
        CsvWorkloadReportExporter exporter = new CsvWorkloadReportExporter(new ReportProperties(directory));
        WorkloadReport report = new WorkloadReport(Map.of(
                TicketStatus.RECEIVED, 1L,
                TicketStatus.IN_PROGRESS, 0L,
                TicketStatus.READY, 2L,
                TicketStatus.ISSUED, 0L), 2L);

        String csv = exporter.export(report);

        Path published = directory.resolve("workload.csv");
        assertThat(Files.readString(published, StandardCharsets.UTF_8)).isEqualTo(csv);
        assertThat(csv).startsWith("status,count\n");
        assertThat(csv).contains("RECEIVED,1\n", "READY,2\n", "OVERDUE,2\n");
        assertThat(directory.resolve("workload.csv.tmp")).doesNotExist();
    }

    @Test
    void failedUpdateKeepsPreviouslyPublishedReport() throws Exception {
        Path published = directory.resolve("workload.csv");
        Files.writeString(published, "previous report", StandardCharsets.UTF_8);

        // A directory at the temporary path makes the new write fail before publishing.
        Files.createDirectory(directory.resolve("workload.csv.tmp"));

        CsvWorkloadReportExporter exporter = new CsvWorkloadReportExporter(new ReportProperties(directory));
        WorkloadReport report = new WorkloadReport(Map.of(
                TicketStatus.RECEIVED, 0L,
                TicketStatus.IN_PROGRESS, 0L,
                TicketStatus.READY, 0L,
                TicketStatus.ISSUED, 0L), 0L);

        assertThatThrownBy(() -> exporter.export(report))
                .isInstanceOf(ReportExportException.class);

        assertThat(Files.readString(published, StandardCharsets.UTF_8)).isEqualTo("previous report");
    }
}
