package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.config.DatabaseAccountsConfig;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.dto.report.BorrowingStatResponse;
import com.vincalibre.vincalibre.dto.report.DashboardSummaryResponse;
import com.vincalibre.vincalibre.dto.report.PopularBookResponse;
import com.vincalibre.vincalibre.dto.report.ReservationStatResponse;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Runs as the read-only MySQL account {@code vincalibre_report}. */
@Repository
public class ReportRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ReportRepository(@Qualifier(DatabaseAccountsConfig.REPORT) NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public DashboardSummaryResponse getDashboardSummary() {
        String sql = """
                SELECT
                    (SELECT COUNT(*) FROM user_account WHERE role = 'MEMBER') AS total_members,
                    (SELECT COUNT(*) FROM user_account WHERE role = 'MEMBER' AND account_status = 'ACTIVE') AS active_members,
                    (SELECT COUNT(*) FROM book) AS total_books,
                    (SELECT COUNT(*) FROM book WHERE is_active = TRUE) AS active_books,
                    (SELECT COUNT(*) FROM book_copy) AS total_copies,
                    (SELECT COALESCE(SUM(available_copies), 0) FROM v_catalog_availability) AS available_copies,
                    (SELECT COUNT(*) FROM loan WHERE return_date IS NULL) AS active_loans,
                    (SELECT COUNT(*) FROM v_overdue_loans) AS overdue_loans,
                    (SELECT COUNT(*) FROM reservation WHERE status = 'PENDING') AS pending_reservations
                """;
        return jdbc.queryForObject(sql, new MapSqlParameterSource(), (rs, rowNum) -> new DashboardSummaryResponse(
                rs.getLong("total_members"),
                rs.getLong("active_members"),
                rs.getLong("total_books"),
                rs.getLong("active_books"),
                rs.getLong("total_copies"),
                rs.getLong("available_copies"),
                rs.getLong("active_loans"),
                rs.getLong("overdue_loans"),
                rs.getLong("pending_reservations")
        ));
    }

    /**
     * Uses MySQL window function {@code DENSE_RANK() OVER (ORDER BY COUNT(l.loan_id) DESC)}
     * combined with {@code v_catalog_availability} to rank popular books.
     */
    public List<PopularBookResponse> getPopularBooks(LocalDate fromDate, LocalDate toDate, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT DENSE_RANK() OVER (ORDER BY COUNT(l.loan_id) DESC) AS popularity_rank,
                       v.book_id,
                       v.title,
                       v.isbn,
                       v.category_name,
                       COUNT(l.loan_id) AS total_loans,
                       v.available_copies
                  FROM v_catalog_availability v
                  JOIN book_copy bc ON bc.book_id = v.book_id
                  JOIN loan l ON l.copy_id = bc.copy_id
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (fromDate != null) {
            sql.append(" AND l.checkout_date >= :fromTs");
            params.addValue("fromTs", Timestamp.valueOf(fromDate.atStartOfDay()));
        }
        if (toDate != null) {
            sql.append(" AND l.checkout_date < :toTs");
            params.addValue("toTs", Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
        }
        sql.append("""
                 GROUP BY v.book_id, v.title, v.isbn, v.category_name, v.available_copies
                 ORDER BY total_loans DESC, v.title ASC
                 LIMIT :limit
                """);
        params.addValue("limit", limit);

        return jdbc.query(sql.toString(), params, (rs, rowNum) -> new PopularBookResponse(
                rs.getInt("popularity_rank"),
                rs.getInt("book_id"),
                rs.getString("title"),
                rs.getString("isbn"),
                rs.getString("category_name"),
                rs.getLong("total_loans"),
                rs.getInt("available_copies")
        ));
    }

    public List<BorrowingStatResponse> getBorrowingStats(String granularity, LocalDate fromDate, LocalDate toDate) {
        String periodExpr = switch (granularity.toUpperCase()) {
            case "DAILY" -> "DATE_FORMAT(l.checkout_date, '%Y-%m-%d')";
            case "ANNUAL", "YEARLY" -> "DATE_FORMAT(l.checkout_date, '%Y')";
            case "MONTHLY" -> "DATE_FORMAT(l.checkout_date, '%Y-%m')";
            default -> throw new IllegalArgumentException("Unsupported granularity: " + granularity + ". Use DAILY, MONTHLY, or ANNUAL.");
        };

        StringBuilder sql = new StringBuilder("SELECT ")
                .append(periodExpr).append(" AS period, ")
                .append("COUNT(*) AS total_checkouts, ")
                .append("SUM(CASE WHEN l.return_date IS NOT NULL THEN 1 ELSE 0 END) AS total_returns, ")
                .append("SUM(CASE WHEN l.return_date IS NOT NULL AND DATE(l.return_date) > l.due_date THEN 1 ELSE 0 END) AS late_returns ")
                .append("FROM loan l WHERE 1 = 1");

        MapSqlParameterSource params = new MapSqlParameterSource();
        if (fromDate != null) {
            sql.append(" AND l.checkout_date >= :fromTs");
            params.addValue("fromTs", Timestamp.valueOf(fromDate.atStartOfDay()));
        }
        if (toDate != null) {
            sql.append(" AND l.checkout_date < :toTs");
            params.addValue("toTs", Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
        }
        sql.append(" GROUP BY period ORDER BY period ASC");

        return jdbc.query(sql.toString(), params, (rs, rowNum) -> new BorrowingStatResponse(
                rs.getString("period"),
                rs.getLong("total_checkouts"),
                rs.getLong("total_returns"),
                rs.getLong("late_returns")
        ));
    }

    public ReservationStatResponse getReservationStats(LocalDate fromDate, LocalDate toDate, int topLimit) {
        StringBuilder summarySql = new StringBuilder("""
                SELECT COUNT(*) AS total_res,
                       COALESCE(SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_cnt,
                       COALESCE(SUM(CASE WHEN status = 'FULFILLED' THEN 1 ELSE 0 END), 0) AS fulfilled_cnt,
                       COALESCE(SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancelled_cnt
                  FROM reservation
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (fromDate != null) {
            summarySql.append(" AND created_at >= :fromTs");
            params.addValue("fromTs", Timestamp.valueOf(fromDate.atStartOfDay()));
        }
        if (toDate != null) {
            summarySql.append(" AND created_at < :toTs");
            params.addValue("toTs", Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
        }

        long[] counts = jdbc.queryForObject(summarySql.toString(), params, (rs, rowNum) -> new long[]{
                rs.getLong("total_res"),
                rs.getLong("pending_cnt"),
                rs.getLong("fulfilled_cnt"),
                rs.getLong("cancelled_cnt")
        });
        long total = counts != null ? counts[0] : 0L;
        long pending = counts != null ? counts[1] : 0L;
        long fulfilled = counts != null ? counts[2] : 0L;
        long cancelled = counts != null ? counts[3] : 0L;
        long closed = fulfilled + cancelled;
        double rate = closed == 0 ? 0.0 : Math.round((fulfilled * 10000.0) / closed) / 100.0;

        StringBuilder topSql = new StringBuilder("""
                SELECT DENSE_RANK() OVER (ORDER BY COUNT(r.reservation_id) DESC) AS rnk,
                       b.book_id,
                       b.title,
                       COUNT(r.reservation_id) AS res_count,
                       SUM(CASE WHEN r.status = 'PENDING' THEN 1 ELSE 0 END) AS pending_count
                  FROM reservation r
                  JOIN book b ON b.book_id = r.book_id
                 WHERE 1 = 1
                """);
        if (fromDate != null) {
            topSql.append(" AND r.created_at >= :fromTs");
        }
        if (toDate != null) {
            topSql.append(" AND r.created_at < :toTs");
        }
        topSql.append(" GROUP BY b.book_id, b.title ORDER BY res_count DESC, b.title ASC LIMIT :topLimit");
        params.addValue("topLimit", topLimit);

        List<ReservationStatResponse.TopReservedBook> topBooks = jdbc.query(topSql.toString(), params,
                (rs, rowNum) -> new ReservationStatResponse.TopReservedBook(
                        rs.getInt("rnk"),
                        rs.getInt("book_id"),
                        rs.getString("title"),
                        rs.getLong("res_count"),
                        rs.getLong("pending_count")
                ));

        return new ReservationStatResponse(total, pending, fulfilled, cancelled, rate, topBooks);
    }

    public List<LoanResponse> getOverdueLoans(LocalDate fromDueDate, LocalDate toDueDate) {
        StringBuilder sql = new StringBuilder("""
                SELECT v.loan_id, v.copy_id, v.inventory_code, v.book_id, v.book_title,
                       v.member_id, v.member_name, v.member_email,
                       v.issued_by, s.full_name AS issued_by_name,
                       v.checkout_date, v.due_date, v.renewal_count
                  FROM v_overdue_loans v
                  JOIN user_account s ON s.account_id = v.issued_by
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (fromDueDate != null) {
            sql.append(" AND v.due_date >= :fromDue");
            params.addValue("fromDue", Date.valueOf(fromDueDate));
        }
        if (toDueDate != null) {
            sql.append(" AND v.due_date <= :toDue");
            params.addValue("toDue", Date.valueOf(toDueDate));
        }
        sql.append(" ORDER BY v.due_date ASC, v.loan_id ASC");

        return jdbc.query(sql.toString(), params, (rs, rowNum) -> {
            Timestamp checkoutTs = rs.getTimestamp("checkout_date");
            LocalDate dueDate = rs.getDate("due_date").toLocalDate();
            long daysOverdue = ChronoUnit.DAYS.between(dueDate, LocalDate.now());
            return new LoanResponse(
                    rs.getInt("loan_id"),
                    rs.getInt("copy_id"),
                    rs.getString("inventory_code"),
                    rs.getInt("book_id"),
                    rs.getString("book_title"),
                    rs.getInt("member_id"),
                    rs.getString("member_name"),
                    rs.getString("member_email"),
                    rs.getInt("issued_by"),
                    rs.getString("issued_by_name"),
                    checkoutTs != null ? checkoutTs.toLocalDateTime() : null,
                    dueDate,
                    null,
                    rs.getShort("renewal_count"),
                    true,
                    Math.max(daysOverdue, 0L)
            );
        });
    }
}
