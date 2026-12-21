package com.vincalibre.vincalibre.controller;

import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.report.BorrowingStatResponse;
import com.vincalibre.vincalibre.dto.report.DashboardSummaryResponse;
import com.vincalibre.vincalibre.dto.report.PopularBookResponse;
import com.vincalibre.vincalibre.dto.report.ReservationStatResponse;
import com.vincalibre.vincalibre.service.ReportService;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/summary")
    public DashboardSummaryResponse summary() {
        return reportService.getDashboardSummary();
    }

    @GetMapping("/popular-books")
    public List<PopularBookResponse> popular(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "10") int limit) {
        return reportService.getPopularBooks(from, to, limit);
    }

    @GetMapping("/borrowing-stats")
    public List<BorrowingStatResponse> borrowing(
            @RequestParam(defaultValue = "MONTHLY") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getBorrowingStats(granularity, from, to);
    }

    @GetMapping("/reservations")
    public ReservationStatResponse reservations(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "10") int limit) {
        return reportService.getReservationStats(from, to, limit);
    }

    @GetMapping("/overdue")
    public List<LoanResponse> overdue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getOverdueLoans(from, to);
    }

    @GetMapping("/{type}/export")
    public ResponseEntity<byte[]> export(
            @PathVariable String type,
            @RequestParam(defaultValue = "MONTHLY") String granularity,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "50") int limit) {
        String csv = reportService.exportCsv(type, granularity, from, to, limit);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + type + ".csv\"")
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
