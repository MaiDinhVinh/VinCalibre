package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.dto.catalog.AuthorResponse;
import com.vincalibre.vincalibre.dto.catalog.BookDetailResponse;
import com.vincalibre.vincalibre.model.Book;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class BookRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public BookRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Book> findEntityById(Integer bookId) {
        String sql = "SELECT book_id, isbn, title, publication_year, category_id, is_active FROM book WHERE book_id = :bookId";
        List<Book> list = jdbc.query(sql, new MapSqlParameterSource("bookId", bookId), (rs, rowNum) -> {
            short yearVal = rs.getShort("publication_year");
            Short pubYear = rs.wasNull() ? null : yearVal;
            return new Book(
                    rs.getInt("book_id"),
                    rs.getString("isbn"),
                    rs.getString("title"),
                    pubYear,
                    rs.getInt("category_id"),
                    rs.getBoolean("is_active")
            );
        });
        return list.stream().findFirst();
    }

    public Optional<BookDetailResponse> findDetailById(Integer bookId) {
        String sql = """
                SELECT book_id, isbn, title, publication_year, category_id, category_name, is_active,
                       total_copies, in_service_copies, on_loan_copies, available_copies, pending_reservations
                  FROM v_catalog_availability
                 WHERE book_id = :bookId
                """;
        List<BookDetailResponse> rows = jdbc.query(sql, new MapSqlParameterSource("bookId", bookId), (rs, rowNum) -> {
            short yearVal = rs.getShort("publication_year");
            Short pubYear = rs.wasNull() ? null : yearVal;
            return new BookDetailResponse(
                    rs.getInt("book_id"),
                    rs.getString("isbn"),
                    rs.getString("title"),
                    pubYear,
                    rs.getInt("category_id"),
                    rs.getString("category_name"),
                    rs.getBoolean("is_active"),
                    Collections.emptyList(),
                    rs.getInt("total_copies"),
                    rs.getInt("in_service_copies"),
                    rs.getInt("on_loan_copies"),
                    rs.getInt("available_copies"),
                    rs.getInt("pending_reservations")
            );
        });
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        BookDetailResponse base = rows.getFirst();
        Map<Integer, List<AuthorResponse>> authorsMap = loadAuthorsForBooks(List.of(bookId));
        return Optional.of(withAuthors(base, authorsMap.getOrDefault(bookId, Collections.emptyList())));
    }

    public List<BookDetailResponse> search(String query, Integer categoryId, Boolean availableOnly,
                                           boolean includeInactive, String sortBy, String sortDir,
                                           int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT v.book_id, v.isbn, v.title, v.publication_year, v.category_id, v.category_name,
                       v.is_active, v.total_copies, v.in_service_copies, v.on_loan_copies,
                       v.available_copies, v.pending_reservations
                  FROM v_catalog_availability v
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, query, categoryId, availableOnly, includeInactive);

        String orderColumn = switch (sortBy == null ? "title" : sortBy) {
            case "publicationYear" -> "v.publication_year";
            case "availableCopies" -> "v.available_copies";
            case "bookId" -> "v.book_id";
            default -> "v.title";
        };
        String direction = "desc".equalsIgnoreCase(sortDir) ? "DESC" : "ASC";
        sql.append(" ORDER BY ").append(orderColumn).append(' ').append(direction)
                .append(", v.book_id ASC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);

        List<BookDetailResponse> rows = jdbc.query(sql.toString(), params, (rs, rowNum) -> {
            short yearVal = rs.getShort("publication_year");
            Short pubYear = rs.wasNull() ? null : yearVal;
            return new BookDetailResponse(
                    rs.getInt("book_id"),
                    rs.getString("isbn"),
                    rs.getString("title"),
                    pubYear,
                    rs.getInt("category_id"),
                    rs.getString("category_name"),
                    rs.getBoolean("is_active"),
                    Collections.emptyList(),
                    rs.getInt("total_copies"),
                    rs.getInt("in_service_copies"),
                    rs.getInt("on_loan_copies"),
                    rs.getInt("available_copies"),
                    rs.getInt("pending_reservations")
            );
        });

        if (rows.isEmpty()) {
            return rows;
        }
        List<Integer> bookIds = rows.stream().map(BookDetailResponse::bookId).toList();
        Map<Integer, List<AuthorResponse>> authorsMap = loadAuthorsForBooks(bookIds);
        return rows.stream()
                .map(b -> withAuthors(b, authorsMap.getOrDefault(b.bookId(), Collections.emptyList())))
                .toList();
    }

    public long count(String query, Integer categoryId, Boolean availableOnly, boolean includeInactive) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM v_catalog_availability v WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, query, categoryId, availableOnly, includeInactive);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    public boolean existsByIsbn(String isbn) {
        if (isbn == null || isbn.isBlank()) {
            return false;
        }
        String sql = "SELECT COUNT(*) FROM book WHERE isbn = :isbn";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("isbn", isbn), Integer.class);
        return count != null && count > 0;
    }

    public boolean existsByIsbnAndIdNot(String isbn, Integer bookId) {
        if (isbn == null || isbn.isBlank()) {
            return false;
        }
        String sql = "SELECT COUNT(*) FROM book WHERE isbn = :isbn AND book_id <> :bookId";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("isbn", isbn)
                .addValue("bookId", bookId), Integer.class);
        return count != null && count > 0;
    }

    public boolean hasCopiesOrReservations(Integer bookId) {
        String sql = """
                SELECT (SELECT COUNT(*) FROM book_copy WHERE book_id = :bookId)
                     + (SELECT COUNT(*) FROM reservation WHERE book_id = :bookId)
                """;
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("bookId", bookId), Integer.class);
        return count != null && count > 0;
    }

    public Integer insert(Book book) {
        String sql = """
                INSERT INTO book (isbn, title, publication_year, category_id, is_active)
                VALUES (:isbn, :title, :publicationYear, :categoryId, :active)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("isbn", book.getIsbn())
                .addValue("title", book.getTitle())
                .addValue("publicationYear", book.getPublicationYear())
                .addValue("categoryId", book.getCategoryId())
                .addValue("active", book.isActive());
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"book_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return key.intValue();
        }
        throw new IllegalStateException("Failed to retrieve generated book_id");
    }

    public int update(Book book) {
        String sql = """
                UPDATE book
                   SET isbn = :isbn,
                       title = :title,
                       publication_year = :publicationYear,
                       category_id = :categoryId,
                       is_active = :active
                 WHERE book_id = :bookId
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("isbn", book.getIsbn())
                .addValue("title", book.getTitle())
                .addValue("publicationYear", book.getPublicationYear())
                .addValue("categoryId", book.getCategoryId())
                .addValue("active", book.isActive())
                .addValue("bookId", book.getBookId()));
    }

    public void replaceAuthors(Integer bookId, Collection<Integer> authorIds) {
        jdbc.update("DELETE FROM book_author WHERE book_id = :bookId",
                new MapSqlParameterSource("bookId", bookId));
        if (authorIds == null || authorIds.isEmpty()) {
            return;
        }
        String insertSql = "INSERT INTO book_author (book_id, author_id) VALUES (:bookId, :authorId)";
        MapSqlParameterSource[] batch = authorIds.stream().distinct()
                .map(aid -> new MapSqlParameterSource()
                        .addValue("bookId", bookId)
                        .addValue("authorId", aid))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(insertSql, batch);
    }

    public int deleteById(Integer bookId) {
        return jdbc.update("DELETE FROM book WHERE book_id = :bookId",
                new MapSqlParameterSource("bookId", bookId));
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params,
                               String query, Integer categoryId, Boolean availableOnly, boolean includeInactive) {
        if (!includeInactive) {
            sql.append(" AND v.is_active = TRUE");
        }
        if (categoryId != null) {
            sql.append(" AND v.category_id = :categoryId");
            params.addValue("categoryId", categoryId);
        }
        if (Boolean.TRUE.equals(availableOnly)) {
            sql.append(" AND v.available_copies > 0");
        }
        if (query != null && !query.isBlank()) {
            sql.append("""
                     AND (v.title LIKE :q
                          OR v.isbn LIKE :q
                          OR EXISTS (
                              SELECT 1
                                FROM book_author ba
                                JOIN author a ON a.author_id = ba.author_id
                               WHERE ba.book_id = v.book_id
                                 AND a.author_name LIKE :q
                          ))
                    """);
            params.addValue("q", "%" + query.trim() + "%");
        }
    }

    private Map<Integer, List<AuthorResponse>> loadAuthorsForBooks(Collection<Integer> bookIds) {
        String sql = """
                SELECT ba.book_id, a.author_id, a.author_name
                  FROM book_author ba
                  JOIN author a ON a.author_id = ba.author_id
                 WHERE ba.book_id IN (:bookIds)
                 ORDER BY a.author_name ASC
                """;
        Map<Integer, List<AuthorResponse>> map = new HashMap<>();
        jdbc.query(sql, new MapSqlParameterSource("bookIds", bookIds), rs -> {
            int bid = rs.getInt("book_id");
            map.computeIfAbsent(bid, k -> new ArrayList<>())
                    .add(new AuthorResponse(rs.getInt("author_id"), rs.getString("author_name")));
        });
        return map;
    }

    private BookDetailResponse withAuthors(BookDetailResponse base, List<AuthorResponse> authors) {
        return new BookDetailResponse(
                base.bookId(), base.isbn(), base.title(), base.publicationYear(),
                base.categoryId(), base.categoryName(), base.active(), authors,
                base.totalCopies(), base.inServiceCopies(), base.onLoanCopies(),
                base.availableCopies(), base.pendingReservations()
        );
    }
}
