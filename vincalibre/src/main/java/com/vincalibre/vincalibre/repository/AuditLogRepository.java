package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.dto.audit.AuditLogResponse;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AuditLogRepository {

    private static final RowMapper<AuditLogResponse> ROW_MAPPER = (rs, rowNum) -> {
        int actorVal = rs.getInt("actor_id");
        Integer actorId = rs.wasNull() ? null : actorVal;
        Timestamp ts = rs.getTimestamp("created_at");
        return new AuditLogResponse(
                rs.getLong("audit_id"),
                actorId,
                rs.getString("actor_name"),
                rs.getString("actor_email"),
                rs.getString("action"),
                rs.getString("entity_name"),
                rs.getInt("record_id"),
                rs.getString("change_details"),
                ts != null ? ts.toLocalDateTime() : null
        );
    };

    private final NamedParameterJdbcTemplate jdbc;

    public AuditLogRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Integer actorId, String action, String entityName, Integer recordId, String changeDetailsJson) {
        String sql = """
                INSERT INTO audit_log (actor_id, action, entity_name, record_id, change_details)
                VALUES (:actorId, :action, :entityName, :recordId, CAST(:changeDetails AS JSON))
                """;
        jdbc.update(sql, new MapSqlParameterSource()
                .addValue("actorId", actorId)
                .addValue("action", action)
                .addValue("entityName", entityName)
                .addValue("recordId", recordId)
                .addValue("changeDetails", changeDetailsJson));
    }

    public List<AuditLogResponse> search(Integer actorId, String action, String entityName, Integer recordId,
                                         LocalDate fromDate, LocalDate toDate, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT al.audit_id, al.actor_id, ua.full_name AS actor_name, ua.email AS actor_email,
                       al.action, al.entity_name, al.record_id, al.change_details, al.created_at
                  FROM audit_log al
                  LEFT JOIN user_account ua ON ua.account_id = al.actor_id
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, actorId, action, entityName, recordId, fromDate, toDate);
        sql.append(" ORDER BY al.created_at DESC, al.audit_id DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, ROW_MAPPER);
    }

    public long count(Integer actorId, String action, String entityName, Integer recordId,
                      LocalDate fromDate, LocalDate toDate) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM audit_log al WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, actorId, action, entityName, recordId, fromDate, toDate);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params,
                               Integer actorId, String action, String entityName, Integer recordId,
                               LocalDate fromDate, LocalDate toDate) {
        if (actorId != null) {
            sql.append(" AND al.actor_id = :actorId");
            params.addValue("actorId", actorId);
        }
        if (action != null && !action.isBlank()) {
            sql.append(" AND al.action = :action");
            params.addValue("action", action.trim().toUpperCase());
        }
        if (entityName != null && !entityName.isBlank()) {
            sql.append(" AND al.entity_name = :entityName");
            params.addValue("entityName", entityName.trim().toLowerCase());
        }
        if (recordId != null) {
            sql.append(" AND al.record_id = :recordId");
            params.addValue("recordId", recordId);
        }
        if (fromDate != null) {
            sql.append(" AND al.created_at >= :fromTs");
            params.addValue("fromTs", Timestamp.valueOf(fromDate.atStartOfDay()));
        }
        if (toDate != null) {
            sql.append(" AND al.created_at < :toTs");
            params.addValue("toTs", Timestamp.valueOf(toDate.plusDays(1).atStartOfDay()));
        }
    }
}
