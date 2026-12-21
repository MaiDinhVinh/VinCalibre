package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.model.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class CategoryRepository {

    private static final RowMapper<Category> ROW_MAPPER = (rs, rowNum) -> new Category(
            rs.getInt("category_id"),
            rs.getString("name"),
            rs.getString("description")
    );

    private final NamedParameterJdbcTemplate jdbc;

    public CategoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Category> findAll() {
        String sql = "SELECT category_id, name, description FROM category ORDER BY name ASC";
        return jdbc.query(sql, ROW_MAPPER);
    }

    public Optional<Category> findById(Integer categoryId) {
        String sql = "SELECT category_id, name, description FROM category WHERE category_id = :categoryId";
        return jdbc.query(sql, new MapSqlParameterSource("categoryId", categoryId), ROW_MAPPER)
                .stream().findFirst();
    }

    public boolean existsByName(String name) {
        String sql = "SELECT COUNT(*) FROM category WHERE LOWER(name) = LOWER(:name)";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("name", name), Integer.class);
        return count != null && count > 0;
    }

    public boolean existsByNameAndIdNot(String name, Integer categoryId) {
        String sql = "SELECT COUNT(*) FROM category WHERE LOWER(name) = LOWER(:name) AND category_id <> :categoryId";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource()
                .addValue("name", name)
                .addValue("categoryId", categoryId), Integer.class);
        return count != null && count > 0;
    }

    public boolean isReferencedByBooks(Integer categoryId) {
        String sql = "SELECT COUNT(*) FROM book WHERE category_id = :categoryId";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("categoryId", categoryId), Integer.class);
        return count != null && count > 0;
    }

    public Category insert(String name, String description) {
        String sql = "INSERT INTO category (name, description) VALUES (:name, :description)";
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("name", name)
                .addValue("description", description);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"category_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return new Category(key.intValue(), name, description);
        }
        throw new IllegalStateException("Failed to retrieve generated category_id");
    }

    public int update(Integer categoryId, String name, String description) {
        String sql = "UPDATE category SET name = :name, description = :description WHERE category_id = :categoryId";
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("name", name)
                .addValue("description", description)
                .addValue("categoryId", categoryId));
    }

    public int deleteById(Integer categoryId) {
        String sql = "DELETE FROM category WHERE category_id = :categoryId";
        return jdbc.update(sql, new MapSqlParameterSource("categoryId", categoryId));
    }
}
