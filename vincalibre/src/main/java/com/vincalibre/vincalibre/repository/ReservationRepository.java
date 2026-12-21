package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.dto.reservation.ReservationResponse;
import com.vincalibre.vincalibre.model.Reservation;
import com.vincalibre.vincalibre.model.enums.ReservationStatus;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ReservationRepository {

    private static final RowMapper<Reservation> ENTITY_MAPPER = (rs, rowNum) -> {
        Timestamp createdTs = rs.getTimestamp("created_at");
        Timestamp fulfilledTs = rs.getTimestamp("fulfilled_at");
        return new Reservation(
                rs.getInt("reservation_id"),
                rs.getInt("book_id"),
                rs.getInt("member_id"),
                createdTs != null ? createdTs.toLocalDateTime() : null,
                ReservationStatus.valueOf(rs.getString("status")),
                fulfilledTs != null ? fulfilledTs.toLocalDateTime() : null
        );
    };

    private static final RowMapper<ReservationResponse> RESPONSE_MAPPER = (rs, rowNum) -> {
        Timestamp createdTs = rs.getTimestamp("created_at");
        Timestamp fulfilledTs = rs.getTimestamp("fulfilled_at");
        int pos = rs.getInt("queue_position");
        Integer queuePosition = rs.wasNull() ? null : pos;
        return new ReservationResponse(
                rs.getInt("reservation_id"),
                rs.getInt("book_id"),
                rs.getString("book_title"),
                rs.getInt("member_id"),
                rs.getString("member_name"),
                rs.getString("member_email"),
                createdTs != null ? createdTs.toLocalDateTime() : null,
                ReservationStatus.valueOf(rs.getString("status")),
                fulfilledTs != null ? fulfilledTs.toLocalDateTime() : null,
                queuePosition
        );
    };

    private final NamedParameterJdbcTemplate jdbc;

    public ReservationRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Reservation> findEntityById(Integer reservationId) {
        String sql = """
                SELECT reservation_id, book_id, member_id, created_at, status, fulfilled_at
                  FROM reservation
                 WHERE reservation_id = :reservationId
                """;
        return jdbc.query(sql, new MapSqlParameterSource("reservationId", reservationId), ENTITY_MAPPER)
                .stream().findFirst();
    }

    public Optional<ReservationResponse> findDetailById(Integer reservationId) {
        String sql = """
                SELECT r.reservation_id, r.book_id, b.title AS book_title,
                       r.member_id, m.full_name AS member_name, m.email AS member_email,
                       r.created_at, r.status, r.fulfilled_at,
                       CASE WHEN r.status = 'PENDING' THEN (
                           SELECT COUNT(*) + 1
                             FROM reservation r2
                            WHERE r2.book_id = r.book_id
                              AND r2.status = 'PENDING'
                              AND (r2.created_at < r.created_at
                                   OR (r2.created_at = r.created_at AND r2.reservation_id < r.reservation_id))
                       ) ELSE NULL END AS queue_position
                  FROM reservation r
                  JOIN book b ON b.book_id = r.book_id
                  JOIN user_account m ON m.account_id = r.member_id
                 WHERE r.reservation_id = :reservationId
                """;
        return jdbc.query(sql, new MapSqlParameterSource("reservationId", reservationId), RESPONSE_MAPPER)
                .stream().findFirst();
    }

    public List<ReservationResponse> search(Integer bookId, Integer memberId, ReservationStatus status,
                                            int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.reservation_id, r.book_id, b.title AS book_title,
                       r.member_id, m.full_name AS member_name, m.email AS member_email,
                       r.created_at, r.status, r.fulfilled_at,
                       CASE WHEN r.status = 'PENDING' THEN (
                           SELECT COUNT(*) + 1
                             FROM reservation r2
                            WHERE r2.book_id = r.book_id
                              AND r2.status = 'PENDING'
                              AND (r2.created_at < r.created_at
                                   OR (r2.created_at = r.created_at AND r2.reservation_id < r.reservation_id))
                       ) ELSE NULL END AS queue_position
                  FROM reservation r
                  JOIN book b ON b.book_id = r.book_id
                  JOIN user_account m ON m.account_id = r.member_id
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, bookId, memberId, status);
        sql.append(" ORDER BY r.created_at ASC, r.reservation_id ASC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, RESPONSE_MAPPER);
    }

    public long count(Integer bookId, Integer memberId, ReservationStatus status) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM reservation r WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, bookId, memberId, status);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    public boolean existsPendingByBookAndMember(Integer bookId, Integer memberId) {
        String sql = """
                SELECT COUNT(*) FROM reservation
                 WHERE book_id = :bookId AND member_id = :memberId AND status = 'PENDING'
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("bookId", bookId)
                .addValue("memberId", memberId), Integer.class);
        return count != null && count > 0;
    }

    public boolean existsPendingForBookByOtherMember(Integer bookId, Integer excludeMemberId) {
        String sql = """
                SELECT COUNT(*) FROM reservation
                 WHERE book_id = :bookId
                   AND status = 'PENDING'
                   AND member_id <> :excludeMemberId
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("bookId", bookId)
                .addValue("excludeMemberId", excludeMemberId), Integer.class);
        return count != null && count > 0;
    }

    public Integer insertPending(Integer bookId, Integer memberId) {
        String sql = "INSERT INTO reservation (book_id, member_id, status) VALUES (:bookId, :memberId, 'PENDING')";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, new MapSqlParameterSource()
                .addValue("bookId", bookId)
                .addValue("memberId", memberId), keyHolder, new String[]{"reservation_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return key.intValue();
        }
        throw new IllegalStateException("Failed to retrieve generated reservation_id");
    }

    public int cancelPending(Integer reservationId) {
        String sql = """
                UPDATE reservation
                   SET status = 'CANCELLED'
                 WHERE reservation_id = :reservationId
                   AND status = 'PENDING'
                """;
        return jdbc.update(sql, new MapSqlParameterSource("reservationId", reservationId));
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params,
                               Integer bookId, Integer memberId, ReservationStatus status) {
        if (bookId != null) {
            sql.append(" AND r.book_id = :bookId");
            params.addValue("bookId", bookId);
        }
        if (memberId != null) {
            sql.append(" AND r.member_id = :memberId");
            params.addValue("memberId", memberId);
        }
        if (status != null) {
            sql.append(" AND r.status = :status");
            params.addValue("status", status.name());
        }
    }
}
