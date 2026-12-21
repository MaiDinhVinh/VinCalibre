package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.dto.copy.BookCopyResponse;
import com.vincalibre.vincalibre.model.BookCopy;
import com.vincalibre.vincalibre.model.enums.CopyStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class BookCopyRepository {

    private static final RowMapper<BookCopyResponse> RESPONSE_MAPPER = (rs, rowNum) -> {
        CopyStatus status = CopyStatus.valueOf(rs.getString("copy_status"));
        boolean onLoan = rs.getBoolean("on_loan");
        return new BookCopyResponse(
                rs.getInt("copy_id"),
                rs.getInt("book_id"),
                rs.getString("book_title"),
                rs.getString("inventory_code"),
                rs.getString("shelf_location"),
                status,
                onLoan,
                BookCopyResponse.deriveAvailability(status, onLoan)
        );
    };

    private final NamedParameterJdbcTemplate jdbc;

    public BookCopyRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<BookCopyResponse> findDetailById(Integer copyId) {
        String sql = """
                SELECT bc.copy_id, bc.book_id, b.title AS book_title,
                       bc.inventory_code, bc.shelf_location, bc.copy_status,
                       (ol.loan_id IS NOT NULL) AS on_loan
                  FROM book_copy bc
                  JOIN book b ON b.book_id = bc.book_id
                  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
                 WHERE bc.copy_id = :copyId
                """;
        return jdbc.query(sql, new MapSqlParameterSource("copyId", copyId), RESPONSE_MAPPER)
                .stream().findFirst();
    }

    public List<BookCopyResponse> findByBookId(Integer bookId) {
        String sql = """
                SELECT bc.copy_id, bc.book_id, b.title AS book_title,
                       bc.inventory_code, bc.shelf_location, bc.copy_status,
                       (ol.loan_id IS NOT NULL) AS on_loan
                  FROM book_copy bc
                  JOIN book b ON b.book_id = bc.book_id
                  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
                 WHERE bc.book_id = :bookId
                 ORDER BY bc.inventory_code ASC
                """;
        return jdbc.query(sql, new MapSqlParameterSource("bookId", bookId), RESPONSE_MAPPER);
    }

    public List<BookCopyResponse> search(Integer bookId, String inventoryCode, CopyStatus status,
                                         Boolean availableOnly, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT bc.copy_id, bc.book_id, b.title AS book_title,
                       bc.inventory_code, bc.shelf_location, bc.copy_status,
                       (ol.loan_id IS NOT NULL) AS on_loan
                  FROM book_copy bc
                  JOIN book b ON b.book_id = bc.book_id
                  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, bookId, inventoryCode, status, availableOnly);
        sql.append(" ORDER BY bc.inventory_code ASC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, RESPONSE_MAPPER);
    }

    public long count(Integer bookId, String inventoryCode, CopyStatus status, Boolean availableOnly) {
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*)
                  FROM book_copy bc
                  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, bookId, inventoryCode, status, availableOnly);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    public boolean existsByInventoryCode(String inventoryCode) {
        String sql = "SELECT COUNT(*) FROM book_copy WHERE inventory_code = :code";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("code", inventoryCode), Integer.class);
        return count != null && count > 0;
    }

    public boolean existsByInventoryCodeAndIdNot(String inventoryCode, Integer copyId) {
        String sql = "SELECT COUNT(*) FROM book_copy WHERE inventory_code = :code AND copy_id <> :copyId";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("code", inventoryCode)
                .addValue("copyId", copyId), Integer.class);
        return count != null && count > 0;
    }

    public boolean hasActiveLoan(Integer copyId) {
        String sql = "SELECT COUNT(*) FROM loan WHERE copy_id = :copyId AND return_date IS NULL";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("copyId", copyId), Integer.class);
        return count != null && count > 0;
    }

    public int countAvailableByBookId(Integer bookId) {
        String sql = """
                SELECT COUNT(*)
                  FROM book_copy bc
                  LEFT JOIN loan ol ON ol.copy_id = bc.copy_id AND ol.return_date IS NULL
                 WHERE bc.book_id = :bookId
                   AND bc.copy_status = 'IN_SERVICE'
                   AND ol.loan_id IS NULL
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("bookId", bookId), Integer.class);
        return count != null ? count : 0;
    }

    public Integer insert(BookCopy copy) {
        String sql = """
                INSERT INTO book_copy (book_id, inventory_code, shelf_location, copy_status)
                VALUES (:bookId, :inventoryCode, :shelfLocation, :copyStatus)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("bookId", copy.getBookId())
                .addValue("inventoryCode", copy.getInventoryCode())
                .addValue("shelfLocation", copy.getShelfLocation())
                .addValue("copyStatus", copy.getCopyStatus().name());
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"copy_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return key.intValue();
        }
        throw new IllegalStateException("Failed to retrieve generated copy_id");
    }

    public int updateDetails(Integer copyId, String inventoryCode, String shelfLocation) {
        String sql = """
                UPDATE book_copy
                   SET inventory_code = :inventoryCode,
                       shelf_location = :shelfLocation
                 WHERE copy_id = :copyId
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("inventoryCode", inventoryCode)
                .addValue("shelfLocation", shelfLocation)
                .addValue("copyId", copyId));
    }

    public int updateStatus(Integer copyId, CopyStatus status) {
        String sql = "UPDATE book_copy SET copy_status = :status WHERE copy_id = :copyId";
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("status", status.name())
                .addValue("copyId", copyId));
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params,
                               Integer bookId, String inventoryCode, CopyStatus status, Boolean availableOnly) {
        if (bookId != null) {
            sql.append(" AND bc.book_id = :bookId");
            params.addValue("bookId", bookId);
        }
        if (inventoryCode != null && !inventoryCode.isBlank()) {
            sql.append(" AND bc.inventory_code LIKE :code");
            params.addValue("code", "%" + inventoryCode.trim() + "%");
        }
        if (status != null) {
            sql.append(" AND bc.copy_status = :status");
            params.addValue("status", status.name());
        }
        if (Boolean.TRUE.equals(availableOnly)) {
            sql.append(" AND bc.copy_status = 'IN_SERVICE' AND ol.loan_id IS NULL");
        }
    }
}
