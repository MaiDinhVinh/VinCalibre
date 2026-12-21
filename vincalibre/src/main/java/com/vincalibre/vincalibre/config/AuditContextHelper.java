package com.vincalibre.vincalibre.config;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Safely binds and clears the MySQL session variable {@code @app_user_id} on the
 * active JDBC connection so database audit triggers attribute actions to the
 * authenticated application user even when connections are pooled by HikariCP.
 */
@Component
public class AuditContextHelper {

    private final JdbcTemplate jdbcTemplate;

    public AuditContextHelper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Sets {@code @app_user_id} on the current transactional connection.
     * Call inside a {@code @Transactional} method and clear in a {@code finally} block.
     */
    public void setActor(Integer actorId) {
        jdbcTemplate.update("SET @app_user_id = ?", ps -> {
            if (actorId == null) {
                ps.setNull(1, Types.INTEGER);
            } else {
                ps.setInt(1, actorId);
            }
        });
    }

    public void clearActor() {
        jdbcTemplate.execute("SET @app_user_id = NULL");
    }

    /**
     * Executes a callback on a single borrowed JDBC connection with {@code @app_user_id}
     * bound before execution and guaranteed cleared afterward. Ideal for stored procedures
     * that manage their own InnoDB transaction.
     */
    public <T> T executeWithActor(Integer actorId, ConnectionCallback<T> action) {
        return jdbcTemplate.execute((Connection conn) -> {
            setSessionActor(conn, actorId);
            try {
                return action.doInConnection(conn);
            } finally {
                clearSessionActorSafe(conn);
            }
        });
    }

    private void setSessionActor(Connection conn, Integer actorId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SET @app_user_id = ?")) {
            if (actorId == null) {
                ps.setNull(1, Types.INTEGER);
            } else {
                ps.setInt(1, actorId);
            }
            ps.execute();
        }
    }

    private void clearSessionActorSafe(Connection conn) {
        try (PreparedStatement ps = conn.prepareStatement("SET @app_user_id = NULL")) {
            ps.execute();
        } catch (SQLException ignored) {
            // Connection may already be closed or broken; HikariCP will discard it.
        }
    }
}
