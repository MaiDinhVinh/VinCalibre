package com.vincalibre.vincalibre.repository;

import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import java.sql.Date;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class UserAccountRepository {

    private static final RowMapper<UserAccount> ROW_MAPPER = (rs, rowNum) -> {
        Date membershipDate = rs.getDate("membership_date");
        return new UserAccount(
                rs.getInt("account_id"),
                rs.getString("full_name"),
                rs.getString("email"),
                rs.getString("password_hash"),
                Role.valueOf(rs.getString("role")),
                AccountStatus.valueOf(rs.getString("account_status")),
                membershipDate != null ? membershipDate.toLocalDate() : null
        );
    };

    private final NamedParameterJdbcTemplate jdbc;

    public UserAccountRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserAccount> findById(Integer accountId) {
        String sql = """
                SELECT account_id, full_name, email, password_hash, role, account_status, membership_date
                  FROM user_account
                 WHERE account_id = :accountId
                """;
        List<UserAccount> list = jdbc.query(sql, new MapSqlParameterSource("accountId", accountId), ROW_MAPPER);
        return list.stream().findFirst();
    }

    public Optional<UserAccount> findByEmail(String email) {
        String sql = """
                SELECT account_id, full_name, email, password_hash, role, account_status, membership_date
                  FROM user_account
                 WHERE LOWER(email) = LOWER(:email)
                """;
        List<UserAccount> list = jdbc.query(sql, new MapSqlParameterSource("email", email), ROW_MAPPER);
        return list.stream().findFirst();
    }

    public boolean existsByEmail(String email) {
        String sql = "SELECT COUNT(*) FROM user_account WHERE LOWER(email) = LOWER(:email)";
        Integer count = jdbc.queryForObject(sql, new MapSqlParameterSource("email", email), Integer.class);
        return count != null && count > 0;
    }

    public boolean existsByEmailAndIdNot(String email, Integer accountId) {
        String sql = "SELECT COUNT(*) FROM user_account WHERE LOWER(email) = LOWER(:email) AND account_id <> :accountId";
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("email", email)
                .addValue("accountId", accountId);
        Integer count = jdbc.queryForObject(sql, params, Integer.class);
        return count != null && count > 0;
    }

    public UserAccount insert(UserAccount account) {
        String sql = """
                INSERT INTO user_account (full_name, email, password_hash, role, account_status, membership_date)
                VALUES (:fullName, :email, :passwordHash, :role, :accountStatus, COALESCE(:membershipDate, CURRENT_DATE))
                """;
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("fullName", account.getFullName())
                .addValue("email", account.getEmail())
                .addValue("passwordHash", account.getPasswordHash())
                .addValue("role", account.getRole().name())
                .addValue("accountStatus", account.getAccountStatus().name())
                .addValue("membershipDate", account.getMembershipDate() != null ? Date.valueOf(account.getMembershipDate()) : null);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"account_id"});
        Number key = keyHolder.getKey();
        if (key != null) {
            return findById(key.intValue()).orElseThrow();
        }
        throw new IllegalStateException("Failed to retrieve generated account_id");
    }

    public int updateProfile(Integer accountId, String fullName, String email) {
        String sql = """
                UPDATE user_account
                   SET full_name = :fullName,
                       email = :email
                 WHERE account_id = :accountId
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("fullName", fullName)
                .addValue("email", email)
                .addValue("accountId", accountId));
    }

    public int updateStaff(Integer accountId, String fullName, String email, Role role) {
        String sql = """
                UPDATE user_account
                   SET full_name = :fullName,
                       email = :email,
                       role = :role
                 WHERE account_id = :accountId
                """;
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("fullName", fullName)
                .addValue("email", email)
                .addValue("role", role.name())
                .addValue("accountId", accountId));
    }

    public int updateStatus(Integer accountId, AccountStatus status) {
        String sql = "UPDATE user_account SET account_status = :status WHERE account_id = :accountId";
        return jdbc.update(sql, new MapSqlParameterSource()
                .addValue("status", status.name())
                .addValue("accountId", accountId));
    }

    public List<UserAccount> search(Role role, AccountStatus status, String query, int limit, int offset) {
        StringBuilder sql = new StringBuilder("""
                SELECT account_id, full_name, email, password_hash, role, account_status, membership_date
                  FROM user_account
                 WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendSearchFilters(sql, params, role, status, query);
        sql.append(" ORDER BY full_name ASC, account_id ASC LIMIT :limit OFFSET :offset");
        params.addValue("limit", limit).addValue("offset", offset);
        return jdbc.query(sql.toString(), params, ROW_MAPPER);
    }

    public long count(Role role, AccountStatus status, String query) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM user_account WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendSearchFilters(sql, params, role, status, query);
        Long total = jdbc.queryForObject(sql.toString(), params, Long.class);
        return total != null ? total : 0L;
    }

    private void appendSearchFilters(StringBuilder sql, MapSqlParameterSource params,
                                     Role role, AccountStatus status, String query) {
        if (role != null) {
            sql.append(" AND role = :role");
            params.addValue("role", role.name());
        }
        if (status != null) {
            sql.append(" AND account_status = :status");
            params.addValue("status", status.name());
        }
        if (query != null && !query.isBlank()) {
            sql.append(" AND (full_name LIKE :q OR email LIKE :q)");
            params.addValue("q", "%" + query.trim() + "%");
        }
    }
}
