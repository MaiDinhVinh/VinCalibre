package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.model.Author;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class AuthorRepository {

    private static final RowMapper<Author> ROW_MAPPER = (rs, rowNum) -> new Author(
            rs.getInt("author_id"),
            rs.getString("author_name")
    );

    private final NamedParameterJdbcTemplate jdbc;

    public AuthorRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Author> search(String query, int limit, int offset) {
        StringBuilder sql = new StringBuilder("SELECT author_id, author_name FROM author WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (query != null && !query.isBlank()) {
            sql.append(" AND author_name LIKE :q");
            params.addValue("q", "%" + query.trim() + "%");
        }
        sql.append(" ORDER BY author_name ASC, author_id ASC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, ROW_MAPPER);
    }

    public long count(String query) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM author WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (query != null && !query.isBlank()) {
            sql.append(" AND author_name LIKE :q");
            params.addValue("q", "%" + query.trim() + "%");
        }
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    public Optional<Author> findById(Integer authorId) {
        String sql = "SELECT author_id, author_name FROM author WHERE author_id = :authorId";
        return jdbc.query(sql, new MapSqlParameterSource("authorId", authorId), ROW_MAPPER)
                .stream().findFirst();
    }

    public List<Author> findByBookId(Integer bookId) {
        String sql = """
                SELECT a.author_id, a.author_name
                  FROM author a
                  JOIN book_author ba ON ba.author_id = a.author_id
                 WHERE ba.book_id = :bookId
                 ORDER BY a.author_name ASC
                """;
        return jdbc.query(sql, new MapSqlParameterSource("bookId", bookId), ROW_MAPPER);
    }

    public long countByIds(Collection<Integer> authorIds) {
        if (authorIds == null || authorIds.isEmpty()) {
            return 0L;
        }
        String sql = "SELECT COUNT(*) FROM author WHERE author_id IN (:ids)";
        Long count = jdbc.queryForObject(sql, new MapSqlParameterSource("ids", authorIds), Long.class);
        return count != null ? count : 0L;
    }

    public List<Author> findByBookIds(Collection<Integer> bookIds) {
        if (bookIds == null || bookIds.isEmpty()) {
            return Collections.emptyList();
        }
        String sql = """
                SELECT a.author_id, a.author_name
                  FROM author a
                  JOIN book_author ba ON ba.author_id = a.author_id
                 WHERE ba.book_id IN (:bookIds)
                 ORDER BY a.author_name ASC
                """;
        return jdbc.query(sql, new MapSqlParameterSource("bookIds", bookIds), ROW_MAPPER);
    }

    public boolean isReferencedByBooks(Integer authorId) {
        String sql = "SELECT COUNT(*) FROM book_author WHERE author_id = :authorId";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("authorId", authorId), Integer.class);
        return count != null && count > 0;
    }

    public Author insert(String authorName) {
        String sql = "INSERT INTO author (author_name) VALUES (:authorName)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, new MapSqlParameterSource("authorName", authorName), keyHolder, new String[]{"author_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return new Author(key.intValue(), authorName);
        }
        throw new IllegalStateException("Failed to retrieve generated author_id");
    }

    public int update(Integer authorId, String authorName) {
        String sql = "UPDATE author SET author_name = :authorName WHERE author_id = :authorId";
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("authorName", authorName)
                .addValue("authorId", authorId));
    }

    public int deleteById(Integer authorId) {
        String sql = "DELETE FROM author WHERE author_id = :authorId";
        return jdbc.update(sql, new MapSqlParameterSource("authorId", authorId));
    }
}
