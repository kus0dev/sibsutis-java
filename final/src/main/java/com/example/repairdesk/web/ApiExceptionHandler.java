package com.example.repairdesk.web;

import com.example.repairdesk.application.InvalidRequestException;
import com.example.repairdesk.application.TechnicianNotFoundException;
import com.example.repairdesk.application.TicketNotFoundException;
import com.example.repairdesk.domain.InvalidTransitionException;
import com.example.repairdesk.infrastructure.report.ReportExportException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(TicketNotFoundException.class)
    public ResponseEntity<ProblemDetail> ticketNotFound(TicketNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND",
                "Ticket not found", exception.getMessage());
    }

    @ExceptionHandler(TechnicianNotFoundException.class)
    public ResponseEntity<ProblemDetail> technicianNotFound(TechnicianNotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, "TECHNICIAN_NOT_FOUND",
                "Technician not found", exception.getMessage());
    }

    @ExceptionHandler(InvalidTransitionException.class)
    public ResponseEntity<ProblemDetail> invalidTransition(InvalidTransitionException exception) {
        return problem(HttpStatus.CONFLICT, "INVALID_TRANSITION",
                "Invalid transition", exception.getMessage());
    }

    @ExceptionHandler({InvalidRequestException.class, IllegalArgumentException.class})
    public ResponseEntity<ProblemDetail> invalidRequest(RuntimeException exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", exception.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> invalidBody(MethodArgumentNotValidException exception) {
        String detail = exception.getBindingResult().getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", detail.isBlank() ? "Request validation failed" : detail);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ProblemDetail> unreadableRequest(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "Invalid request", "Invalid JSON or unknown status/priority value");
    }

    @ExceptionHandler(ReportExportException.class)
    public ResponseEntity<ProblemDetail> reportExport(ReportExportException exception) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "REPORT_EXPORT_FAILED",
                "Report export failed", exception.getMessage());
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String code,
                                                  String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
