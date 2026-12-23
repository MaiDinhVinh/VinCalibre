package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.config.DatabaseSetup;
import com.vincalibre.vincalibre.config.DatabaseSetupException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** Uses its own database and MySQL accounts, all named vc_setup_test*, and removes them afterwards. */
@EnabledIfEnvironmentVariable(named = "TEST_DB_ENABLED", matches = "true")
class DatabaseSetupIntegrationTest {

    private static final String DB = "vc_setup_test";
    // Characters that would break a statement if the password were pasted into the SQL.
    private static final String APP_PASSWORD = "p'w\\x;--1";

    private final String url = env("TEST_DB_URL", "jdbc:mysql://localhost:3306/vincalibre_test")
            .replaceFirst("^(jdbc:mysql://[^/]+/)[^?]*", "$1" + DB)
            .replace("createDatabaseIfNotExist=true", "createDatabaseIfNotExist=false");
    private final String root = env("TEST_DB_USERNAME", "root");
    private final String rootPassword = env("TEST_DB_PASSWORD", "");

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }

    private void setUpDatabase(String rootPw) {
        new DatabaseSetup(new DatabaseSetup.Settings(url, root, rootPw,
                new DatabaseSetup.Account(DB + "_app", APP_PASSWORD),
                new DatabaseSetup.Account(DB + "_admin", "admin-pw"),
                new DatabaseSetup.Account(DB + "_report", "report-pw"))).run();
    }

    private Connection asRoot() throws SQLException {
        return DriverManager.getConnection(url.replace("/" + DB, "/"), root, rootPassword);
    }

    private void exec(String... statements) throws SQLException {
        try (Connection c = asRoot(); Statement s = c.createStatement()) {
            for (String sql : statements) {
                s.execute(sql);
            }
        }
    }

    private static int count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private int count(String sql) throws SQLException {
        try (Connection c = asRoot()) {
            return count(c, sql);
        }
    }

    @BeforeEach
    @AfterEach
    void removeEverything() throws SQLException {
        exec("DROP DATABASE IF EXISTS " + DB);
        for (String account : List.of("_app", "_admin", "_report")) {
            try (Connection c = asRoot(); Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery("SELECT host FROM mysql.user WHERE user = '" + DB + account + "'")) {
                while (rs.next()) {
                    exec("DROP USER '" + DB + account + "'@'" + rs.getString(1) + "'");
                }
            }
        }
        exec("DROP ROLE IF EXISTS '" + DB + "_dba', '" + DB + "_runtime', '" + DB + "_reader'");
    }

    @Test
    void buildsAMissingDatabaseThatTheRestrictedAccountCanUse() throws SQLException {
        setUpDatabase(rootPassword);
        try (Connection app = DriverManager.getConnection(url, DB + "_app", APP_PASSWORD); Statement s = app.createStatement()) {
            assertEquals(115, count(app, "SELECT COUNT(*) FROM v_catalog_availability"));
            s.execute("SET @app_user_id = 2");
            int copy = count(app, "SELECT MIN(c.copy_id) FROM book_copy c JOIN v_catalog_availability v USING (book_id) "
                    + "LEFT JOIN loan l ON l.open_copy_id = c.copy_id "
                    + "WHERE c.copy_status = 'IN_SERVICE' AND l.loan_id IS NULL AND v.is_active AND v.pending_reservations = 0");
            s.execute("CALL sp_checkout_book(" + copy + ", 6, 2, @loan)");
            assertTrue(count(app, "SELECT @loan") > 0);
            assertThrows(SQLException.class, () -> s.execute("DROP TABLE audit_log"));
        }
    }

    @Test
    void secondStartKeepsExistingData() throws SQLException {
        setUpDatabase(rootPassword);
        exec("DELETE FROM " + DB + ".audit_log",
                "UPDATE " + DB + ".book SET title = 'Edited by a user' WHERE book_id = 1");
        setUpDatabase(rootPassword);
        assertEquals(1, count("SELECT COUNT(*) FROM " + DB + ".book WHERE title = 'Edited by a user'"));
        assertEquals(0, count("SELECT COUNT(*) FROM " + DB + ".audit_log"));
    }

    @Test
    void repairsAnOlderDatabaseWithoutLosingRows() throws SQLException {
        setUpDatabase(rootPassword);
        exec("UPDATE " + DB + ".book SET title = 'Edited by a user' WHERE book_id = 1",
                "ALTER TABLE " + DB + ".user_account DROP COLUMN phone_encrypted",
                "DROP PROCEDURE " + DB + ".sp_checkout_book",
                "DROP VIEW " + DB + ".v_overdue_loans");
        setUpDatabase(rootPassword);
        assertEquals(1, count("SELECT COUNT(*) FROM " + DB + ".book WHERE title = 'Edited by a user'"));
        assertEquals(0, count("SELECT COUNT(phone_encrypted) FROM " + DB + ".user_account"));
        assertTrue(count("SELECT COUNT(*) FROM " + DB + ".v_overdue_loans") >= 0);
        assertEquals(2, count("SELECT COUNT(*) FROM information_schema.routines WHERE routine_schema = '" + DB + "'"));
    }

    @Test
    void refusesADatabaseThatHasDataButMissesTables() throws SQLException {
        exec("CREATE DATABASE " + DB, "CREATE TABLE " + DB + ".my_notes (note TEXT)",
                "INSERT INTO " + DB + ".my_notes VALUES ('keep me')");
        DatabaseSetupException e = assertThrows(DatabaseSetupException.class, () -> setUpDatabase(rootPassword));
        assertTrue(e.getMessage().contains("tables are missing"), e.getMessage());
        assertEquals(1, count("SELECT COUNT(*) FROM " + DB + ".my_notes"));
    }

    @Test
    void wrongRootPasswordIsExplainedButDoesNotStopAWorkingApp() {
        DatabaseSetupException e = assertThrows(DatabaseSetupException.class, () -> setUpDatabase("wrong-password"));
        assertTrue(e.getAction().contains("MYSQL_ROOT_PASSWORD"), e.getAction());
        setUpDatabase(rootPassword);
        setUpDatabase("wrong-password");
    }
}
