package com.vincalibre.vincalibre.service;

import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.report.BorrowingStatResponse;
import com.vincalibre.vincalibre.dto.report.DashboardSummaryResponse;
import com.vincalibre.vincalibre.dto.report.PopularBookResponse;
import com.vincalibre.vincalibre.dto.report.ReservationStatResponse;
import com.vincalibre.vincalibre.repository.ReportRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ReportService {

    private final ReportRepository reportRepository;

    public ReportService(ReportRepository reportRepository) {
        this.reportRepository = reportRepository;
    }

    public DashboardSummaryResponse getDashboardSummary() {
        return reportRepository.getDashboardSummary();
    }

    public List<PopularBookResponse> getPopularBooks(LocalDate fromDate, LocalDate toDate, int limit) {
        validateDateRange(fromDate, toDate);
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        return reportRepository.getPopularBooks(fromDate, toDate, safeLimit);
    }

    public List<BorrowingStatResponse> getBorrowingStats(String granularity, LocalDate fromDate, LocalDate toDate) {
        validateDateRange(fromDate, toDate);
        String resolved = (granularity == null || granularity.isBlank()) ? "MONTHLY" : granularity.trim().toUpperCase();
        return reportRepository.getBorrowingStats(resolved, fromDate, toDate);
    }

    public ReservationStatResponse getReservationStats(LocalDate fromDate, LocalDate toDate, int topLimit) {
        validateDateRange(fromDate, toDate);
        int safeLimit = Math.min(Math.max(topLimit, 1), 100);
        return reportRepository.getReservationStats(fromDate, toDate, safeLimit);
    }

    public List<LoanResponse> getOverdueLoans(LocalDate fromDueDate, LocalDate toDueDate) {
        validateDateRange(fromDueDate, toDueDate);
        return reportRepository.getOverdueLoans(fromDueDate, toDueDate);
    }

    public String exportCsv(String reportType, String granularity, LocalDate fromDate, LocalDate toDate, int limit) {
        if (reportType == null || reportType.isBlank()) {
            throw new IllegalArgumentException("Report type is required.");
        }
        return switch (reportType.trim().toLowerCase()) {
            case "popular-books" -> buildPopularBooksCsv(getPopularBooks(fromDate, toDate, limit));
            case "borrowing-stats" -> buildBorrowingStatsCsv(getBorrowingStats(granularity, fromDate, toDate));
            case "overdue" -> buildOverdueCsv(getOverdueLoans(fromDate, toDate));
            case "reservations" -> buildReservationsCsv(getReservationStats(fromDate, toDate, limit));
            default -> throw new IllegalArgumentException(
                    "Unsupported report type: " + reportType + ". Use popular-books, borrowing-stats, overdue, or reservations.");
        };
    }

    private String buildPopularBooksCsv(List<PopularBookResponse> rows) {
        StringBuilder sb = new StringBuilder("rank,book_id,title,isbn,category,total_loans,available_copies\n");
        for (PopularBookResponse r : rows) {
            sb.append(r.popularityRank()).append(',')
                    .append(r.bookId()).append(',')
                    .append(csv(r.title())).append(',')
                    .append(csv(r.isbn())).append(',')
                    .append(csv(r.categoryName())).append(',')
                    .append(r.totalLoans()).append(',')
                    .append(r.availableCopies()).append('\n');
        }
        return sb.toString();
    }

    private String buildBorrowingStatsCsv(List<BorrowingStatResponse> rows) {
        StringBuilder sb = new StringBuilder("period,total_checkouts,total_returns,late_returns\n");
        for (BorrowingStatResponse r : rows) {
            sb.append(csv(r.period())).append(',')
                    .append(r.totalCheckouts()).append(',')
                    .append(r.totalReturns()).append(',')
                    .append(r.lateReturns()).append('\n');
        }
        return sb.toString();
    }

    private String buildOverdueCsv(List<LoanResponse> rows) {
        StringBuilder sb = new StringBuilder("loan_id,inventory_code,book_title,member_name,member_email,checkout_date,due_date,days_overdue\n");
        for (LoanResponse r : rows) {
            sb.append(r.loanId()).append(',')
                    .append(csv(r.inventoryCode())).append(',')
                    .append(csv(r.bookTitle())).append(',')
                    .append(csv(r.memberName())).append(',')
                    .append(csv(r.memberEmail())).append(',')
                    .append(r.checkoutDate() != null ? r.checkoutDate() : "").append(',')
                    .append(r.dueDate() != null ? r.dueDate() : "").append(',')
                    .append(r.daysOverdue()).append('\n');
        }
        return sb.toString();
    }

    private String buildReservationsCsv(ReservationStatResponse stats) {
        StringBuilder sb = new StringBuilder("rank,book_id,title,reservation_count,pending_count\n");
        for (ReservationStatResponse.TopReservedBook b : stats.topReservedBooks()) {
            sb.append(b.rank()).append(',')
                    .append(b.bookId()).append(',')
                    .append(csv(b.title())).append(',')
                    .append(b.reservationCount()).append(',')
                    .append(b.pendingCount()).append('\n');
        }
        return sb.toString();
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("'from' date must not be after 'to' date.");
        }
    }

    private String csv(String value) {
        if (value == null) {
            return "";
        }
        String escaped = value.replace("\"", "\"\"");
        if (escaped.contains(",") || escaped.contains("\"") || escaped.contains("\n") || escaped.contains("\r")) {
            return "\"" + escaped + "\"";
        }
        return escaped;
    }
}
