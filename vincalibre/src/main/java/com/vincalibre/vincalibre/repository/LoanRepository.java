package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.config.AuditContextHelper;
import com.vincalibre.vincalibre.dto.loan.LoanResponse;
import com.vincalibre.vincalibre.model.Loan;
import java.sql.CallableStatement;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LoanRepository {

    public record ReturnProcResult(boolean hasPendingReservation, Integer nextMemberId) {
    }

    private static final RowMapper<LoanResponse> RESPONSE_MAPPER = (rs, rowNum) -> {
        Timestamp checkoutTs = rs.getTimestamp("checkout_date");
        Date dueSql = rs.getDate("due_date");
        Timestamp returnTs = rs.getTimestamp("return_date");
        LocalDate dueDate = dueSql != null ? dueSql.toLocalDate() : null;
        boolean overdue = returnTs == null && dueDate != null && dueDate.isBefore(LocalDate.now());
        long daysOverdue = overdue ? ChronoUnit.DAYS.between(dueDate, LocalDate.now()) : 0L;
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
                returnTs != null ? returnTs.toLocalDateTime() : null,
                rs.getShort("renewal_count"),
                overdue,
                daysOverdue
        );
    };

    private static final RowMapper<Loan> ENTITY_MAPPER = (rs, rowNum) -> {
        Timestamp checkoutTs = rs.getTimestamp("checkout_date");
        Date dueSql = rs.getDate("due_date");
        Timestamp returnTs = rs.getTimestamp("return_date");
        return new Loan(
                rs.getInt("loan_id"),
                rs.getInt("copy_id"),
                rs.getInt("member_id"),
                rs.getInt("issued_by"),
                checkoutTs != null ? checkoutTs.toLocalDateTime() : null,
                dueSql != null ? dueSql.toLocalDate() : null,
                returnTs != null ? returnTs.toLocalDateTime() : null,
                rs.getShort("renewal_count")
        );
    };

    private final NamedParameterJdbcTemplate jdbc;
    private final AuditContextHelper auditContextHelper;

    public LoanRepository(NamedParameterJdbcTemplate jdbc, AuditContextHelper auditContextHelper) {
        this.jdbc = jdbc;
        this.auditContextHelper = auditContextHelper;
    }

    public Integer callCheckoutProcedure(Integer copyId, Integer memberId, Integer issuedBy) {
        return auditContextHelper.executeWithActor(issuedBy, conn -> {
            try (CallableStatement cs = conn.prepareCall("{CALL sp_checkout_book(?, ?, ?, ?)}")) {
                cs.setInt(1, copyId);
                cs.setInt(2, memberId);
                cs.setInt(3, issuedBy);
                cs.registerOutParameter(4, Types.INTEGER);
                cs.execute();
                int loanId = cs.getInt(4);
                return cs.wasNull() ? null : loanId;
            }
        });
    }

    public ReturnProcResult callReturnProcedure(Integer loanId, Integer actorId) {
        return auditContextHelper.executeWithActor(actorId, conn -> {
            try (CallableStatement cs = conn.prepareCall("{CALL sp_return_book(?, ?, ?)}")) {
                cs.setInt(1, loanId);
                cs.registerOutParameter(2, Types.BOOLEAN);
                cs.registerOutParameter(3, Types.INTEGER);
                cs.execute();
                boolean hasPending = cs.getBoolean(2);
                int nextMember = cs.getInt(3);
                Integer nextMemberId = cs.wasNull() ? null : nextMember;
                return new ReturnProcResult(hasPending, nextMemberId);
            }
        });
    }

    public Optional<Loan> findEntityByIdForUpdate(Integer loanId) {
        String sql = """
                SELECT loan_id, copy_id, member_id, issued_by, checkout_date, due_date, return_date, renewal_count
                  FROM loan
                 WHERE loan_id = :loanId
                   FOR UPDATE
                """;
        return jdbc.query(sql, new MapSqlParameterSource("loanId", loanId), ENTITY_MAPPER)
                .stream().findFirst();
    }

    public Optional<LoanResponse> findDetailById(Integer loanId) {
        String sql = """
                SELECT l.loan_id, l.copy_id, bc.inventory_code, b.book_id, b.title AS book_title,
                       l.member_id, m.full_name AS member_name, m.email AS member_email,
                       l.issued_by, s.full_name AS issued_by_name,
                       l.checkout_date, l.due_date, l.return_date, l.renewal_count
                  FROM loan l
                  JOIN book_copy bc ON bc.copy_id = l.copy_id
                  JOIN book b ON b.book_id = bc.book_id
                  JOIN user_account m ON m.account_id = l.member_id
                  JOIN user_account s ON s.account_id = l.issued_by
                 WHERE l.loan_id = :loanId
                """;
        return jdbc.query(sql, new MapSqlParameterSource("loanId", loanId), RESPONSE_MAPPER)
                .stream().findFirst();
    }

    public List<LoanResponse> search(String status, Integer memberId, Integer copyId, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT l.loan_id, l.copy_id, bc.inventory_code, b.book_id, b.title AS book_title,
                       l.member_id, m.full_name AS member_name, m.email AS member_email,
                       l.issued_by, s.full_name AS issued_by_name,
                       l.checkout_date, l.due_date, l.return_date, l.renewal_count
                  FROM loan l
                  JOIN book_copy bc ON bc.copy_id = l.copy_id
                  JOIN book b ON b.book_id = bc.book_id
                  JOIN user_account m ON m.account_id = l.member_id
                  JOIN user_account s ON s.account_id = l.issued_by
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, status, memberId, copyId);
        sql.append(" ORDER BY l.checkout_date DESC, l.loan_id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, RESPONSE_MAPPER);
    }

    public long count(String status, Integer memberId, Integer copyId) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM loan l WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, status, memberId, copyId);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    public List<LoanResponse> findOverdueFromView(int limit, int offset) {
        String sql = """
                SELECT v.loan_id, v.copy_id, v.inventory_code, v.book_id, v.book_title,
                       v.member_id, v.member_name, v.member_email,
                       v.issued_by, s.full_name AS issued_by_name,
                       v.checkout_date, v.due_date, NULL AS return_date, v.renewal_count
                  FROM v_overdue_loans v
                  JOIN user_account s ON s.account_id = v.issued_by
                 ORDER BY v.due_date ASC, v.loan_id ASC
                 LIMIT :limit OFFSET :offset
                """;
        return jdbc.query(sql, new MapSqlParameterSource()
                .addValue("limit", limit)
                .addValue("offset", offset), RESPONSE_MAPPER);
    }

    public long countOverdueFromView() {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM v_overdue_loans", new MapSqlParameterSource(), Long.class);
        return total != null ? total : 0L;
    }

    public int countActiveByMember(Integer memberId) {
        String sql = "SELECT COUNT(*) FROM loan WHERE member_id = :memberId AND return_date IS NULL";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("memberId", memberId), Integer.class);
        return count != null ? count : 0;
    }

    public int countOverdueByMember(Integer memberId) {
        String sql = """
                SELECT COUNT(*) FROM loan
                 WHERE member_id = :memberId
                   AND return_date IS NULL
                   AND due_date < CURRENT_DATE
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("memberId", memberId), Integer.class);
        return count != null ? count : 0;
    }

    public boolean memberHasActiveLoanForBook(Integer memberId, Integer bookId) {
        String sql = """
                SELECT COUNT(*)
                  FROM loan l
                  JOIN book_copy bc ON bc.copy_id = l.copy_id
                 WHERE l.member_id = :memberId
                   AND bc.book_id = :bookId
                   AND l.return_date IS NULL
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("memberId", memberId)
                .addValue("bookId", bookId), Integer.class);
        return count != null && count > 0;
    }

    public Integer findBookIdByCopyId(Integer copyId) {
        String sql = "SELECT book_id FROM book_copy WHERE copy_id = :copyId";
        return jdbc.queryForObject(sql, new MapSqlParameterSource("copyId", copyId), Integer.class);
    }

    public int renewLoan(Integer loanId, LocalDate newDueDate) {
        String sql = """
                UPDATE loan
                   SET due_date = :newDueDate,
                       renewal_count = renewal_count + 1
                 WHERE loan_id = :loanId
                   AND return_date IS NULL
                   AND renewal_count = 0
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("newDueDate", Date.valueOf(newDueDate))
                .addValue("loanId", loanId));
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params,
                               String status, Integer memberId, Integer copyId) {
        if (memberId != null) {
            sql.append(" AND l.member_id = :memberId");
            params.addValue("memberId", memberId);
        }
        if (copyId != null) {
            sql.append(" AND l.copy_id = :copyId");
            params.addValue("copyId", copyId);
        }
        if (status != null && !status.isBlank()) {
            switch (status.trim().toUpperCase()) {
                case "ACTIVE" -> sql.append(" AND l.return_date IS NULL");
                case "RETURNED" -> sql.append(" AND l.return_date IS NOT NULL");
                case "OVERDUE" -> sql.append(" AND l.return_date IS NULL AND l.due_date < CURRENT_DATE");
                default -> throw new IllegalArgumentException("Unsupported loan status filter: " + status);
            }
        }
    }
}
