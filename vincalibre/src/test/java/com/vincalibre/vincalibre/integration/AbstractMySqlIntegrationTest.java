package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.vincalibre.vincalibre.model.UserAccount;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.security.CustomUserDetails;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for tests that talk to a REAL MySQL server.
 *
 * <p>Safety: tests only run when {@code TEST_DB_ENABLED=true} and the JDBC URL targets a database whose
 * name ends in {@code _test}. The schema, seed data and database objects are re-created in that database
 * (the production {@code vincalibre} database is never touched).
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class AbstractMySqlIntegrationTest {

    private static final Path DB_DIR = Path.of("src/main/resources/db");
    private static boolean initialised = false;

    @Autowired protected DataSource dataSource;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Value("${spring.datasource.url}") private String jdbcUrl;

    @BeforeEach
    void prepareDatabase() throws Exception {
        assumeTrue("true".equalsIgnoreCase(System.getenv("TEST_DB_ENABLED")),
                "Set TEST_DB_ENABLED=true to run MySQL integration tests");
        String dbName = jdbcUrl.replaceAll("\\?.*$", "").replaceAll("^.*/", "");
        if (!dbName.endsWith("_test")) {
            throw new IllegalStateException("Refusing to run destructive tests on database '" + dbName + "'");
        }
        synchronized (AbstractMySqlIntegrationTest.class) {
            if (initialised) {
                return;
            }
            try (Connection c = dataSource.getConnection()) {
                runScript(c, rewrite(read("schema.sql"), dbName), ";");
                runScript(c, rewrite(read("seed.sql"), dbName), ";");
                String objects = read("objects.sql");
                int start = objects.indexOf("DELIMITER $$");
                int end = objects.lastIndexOf("DELIMITER ;");
                runScript(c, objects.substring(0, start), ";");
                runScript(c, objects.substring(start + "DELIMITER $$".length(), end), "$$");
            }
            initialised = true;
        }
    }

    private static String read(String file) throws Exception {
        return Files.readString(DB_DIR.resolve(file), StandardCharsets.UTF_8);
    }

    private static String rewrite(String sql, String dbName) {
        return sql.replaceAll("(?m)^(DROP DATABASE IF EXISTS|CREATE DATABASE|USE) vincalibre\\b", "$1 " + dbName);
    }

    private static void runScript(Connection c, String sql, String separator) {
        ScriptUtils.executeSqlScript(c, new EncodedResource(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)), "UTF-8"),
                false, false, "--", separator, "/*", "*/");
    }

    // ----- fixtures (each test creates its own rows, so tests do not depend on seed contents) -----

    protected int createUser(Role role, AccountStatus status) {
        String email = "t" + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
        Number id = new SimpleJdbcInsert(jdbc).withTableName("user_account").usingGeneratedKeyColumns("account_id")
                .executeAndReturnKey(Map.of("full_name", "Test " + role, "email", email,
                        "password_hash", passwordEncoder.encode("Secret#123"),
                        "role", role.name(), "account_status", status.name(),
                        "membership_date", java.sql.Date.valueOf(LocalDate.now())));
        return id.intValue();
    }

    protected int createMember() {
        return createUser(Role.MEMBER, AccountStatus.ACTIVE);
    }

    protected String emailOf(int accountId) {
        return jdbc.queryForObject("SELECT email FROM user_account WHERE account_id = ?", String.class, accountId);
    }

    protected int createBook() {
        Number id = new SimpleJdbcInsert(jdbc).withTableName("book").usingGeneratedKeyColumns("book_id")
                .executeAndReturnKey(Map.of("title", "Test Book " + UUID.randomUUID(), "category_id", 1, "is_active", true));
        return id.intValue();
    }

    protected int createCopy(int bookId) {
        Number id = new SimpleJdbcInsert(jdbc).withTableName("book_copy").usingGeneratedKeyColumns("copy_id")
                .executeAndReturnKey(Map.of("book_id", bookId,
                        "inventory_code", "T-" + UUID.randomUUID().toString().substring(0, 12),
                        "copy_status", "IN_SERVICE"));
        return id.intValue();
    }

    protected CustomUserDetails principal(int accountId, Role role) {
        return new CustomUserDetails(new UserAccount(accountId, "Test", emailOf(accountId), "x", role,
                AccountStatus.ACTIVE, LocalDate.now()));
    }

    /** Librarian account id from seed.sql ("librarian1@vincalibre.test"). */
    protected static final int LIBRARIAN_ID = 2;
}
