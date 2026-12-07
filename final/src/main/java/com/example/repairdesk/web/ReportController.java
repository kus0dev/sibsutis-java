package com.example.repairdesk.web;

import com.example.repairdesk.application.ReportService;
import com.example.repairdesk.application.WorkloadReport;
import com.example.repairdesk.infrastructure.report.CsvWorkloadReportExporter;
import com.example.repairdesk.web.dto.WorkloadReportResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/reports")
public class ReportController {

    private final ReportService reportService;
    private final CsvWorkloadReportExporter reportExporter;

    public ReportController(ReportService reportService,
                            CsvWorkloadReportExporter reportExporter) {
        this.reportService = reportService;
        this.reportExporter = reportExporter;
    }

    @GetMapping("/workload")
    public WorkloadReportResponse workload() {
        WorkloadReport report = reportService.getWorkload();
        return new WorkloadReportResponse(report.byStatus(), report.overdueCount());
    }

    @PostMapping(value = "/workload/export", produces = "text/csv")
    public ResponseEntity<String> exportWorkload() {
        String csv = reportExporter.export(reportService.getWorkload());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"workload.csv\"")
                .body(csv);
    }
}
