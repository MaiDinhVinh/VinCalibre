package com.vincalibre.vincalibre.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vincalibre.vincalibre.config.DatabaseAccountsConfig;
import com.vincalibre.vincalibre.dto.member.AccountStatusUpdateRequest;
import com.vincalibre.vincalibre.dto.member.MemberCreateRequest;
import com.vincalibre.vincalibre.dto.member.StaffCreateRequest;
import com.vincalibre.vincalibre.dto.member.StaffUpdateRequest;
import com.vincalibre.vincalibre.model.enums.AccountStatus;
import com.vincalibre.vincalibre.model.enums.Role;
import com.vincalibre.vincalibre.repository.UserAccountRepository;
import com.vincalibre.vincalibre.service.AuditService;
import com.vincalibre.vincalibre.service.MemberService;
import com.vincalibre.vincalibre.service.ReportService;
import com.vincalibre.vincalibre.service.StaffAdminService;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Starts the application the way it really runs: DatabaseSetup builds a database, then the app signs in with
 * the three restricted accounts. Everything is named vc_accounts_test* and removed afterwards.
 */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
@EnabledIfEnvironmentVariable(named = "TEST_DB_ENABLED", matches = "true")
class ThreeAccountsIntegrationTest {

    private static final String DB = "vc_accounts_test";
    private static final int ADMIN_ID = 1;

    @Autowired private JdbcTemplate app;
    @Autowired @Qualifier(DatabaseAccountsConfig.ADMIN) private NamedParameterJdbcTemplate admin;
    @Autowired @Qualifier(DatabaseAccountsConfig.REPORT) private NamedParameterJdbcTemplate report;
    @Autowired private ReportService reports;
    @Autowired private StaffAdminService staff;
    @Autowired private MemberService members;
    @Autowired private UserAccountRepository accounts;
    @Autowired @Qualifier(DatabaseAccountsConfig.ADMIN) private AuditService auditLog;

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }

    private static String url() {
        return env("TEST_DB_URL", "jdbc:mysql://localhost:3306/vincalibre_test")
                .replaceFirst("^(jdbc:mysql://[^/]+/)[^?]*", "$1" + DB)
                .replace("createDatabaseIfNotExist=true", "createDatabaseIfNotExist=false");
    }

    @DynamicPropertySource
    static void useRestrictedAccounts(DynamicPropertyRegistry registry) {
        registry.add("vincalibre.db-setup.enabled", () -> true);
        registry.add("vincalibre.db-setup.root-username", () -> env("TEST_DB_USERNAME", "root"));
        registry.add("vincalibre.db-setup.root-password", () -> env("TEST_DB_PASSWORD", ""));
        registry.add("spring.datasource.url", ThreeAccountsIntegrationTest::url);
        registry.add("spring.datasource.username", () -> DB + "_app");
        registry.add("spring.datasource.password", () -> "app-pw");
        registry.add("vincalibre.datasource.admin.username", () -> DB + "_admin");
        registry.add("vincalibre.datasource.admin.password", () -> "admin-pw");
        registry.add("vincalibre.datasource.report.username", () -> DB + "_report");
        registry.add("vincalibre.datasource.report.password", () -> "report-pw");
    }

    @AfterAll
    static void removeEverything() throws SQLException {
        try (Connection c = DriverManager.getConnection(url().replace("/" + DB, "/"),
                env("TEST_DB_USERNAME", "root"), env("TEST_DB_PASSWORD", "")); Statement s = c.createStatement()) {
            List<String> users = new ArrayList<>();
            try (ResultSet rs = s.executeQuery("SELECT user, host FROM mysql.user WHERE user IN ('"
                    + DB + "_app', '" + DB + "_admin', '" + DB + "_report')")) {
                while (rs.next()) {
                    users.add("'" + rs.getString(1) + "'@'" + rs.getString(2) + "'");
                }
            }
            for (String user : users) {
                s.execute("DROP USER " + user);
            }
            s.execute("DROP ROLE IF EXISTS '" + DB + "_dba', '" + DB + "_runtime', '" + DB + "_reader'");
            s.execute("DROP DATABASE IF EXISTS " + DB);
        }
    }

    private static void assertDenied(Runnable action) {
        DataAccessException e = assertThrows(DataAccessException.class, action::run);
        String message = e.getMostSpecificCause().getMessage();
        assertTrue(message.contains("denied"), message);
    }

    @Test
    void eachJobSignsInWithItsOwnAccount() {
        String sql = "SELECT SUBSTRING_INDEX(CURRENT_USER(), '@', 1)";
        assertEquals(DB + "_app", app.queryForObject(sql, String.class));
        assertEquals(DB + "_admin", admin.getJdbcTemplate().queryForObject(sql, String.class));
        assertEquals(DB + "_report", report.getJdbcTemplate().queryForObject(sql, String.class));
    }

    @Test
    void reportAccountRunsEveryReportButCannotSeePrivateColumnsOrWrite() {
        assertTrue(reports.getDashboardSummary().totalMembers() > 0);
        assertFalse(reports.getPopularBooks(null, null, 10).isEmpty());
        assertFalse(reports.getBorrowingStats("MONTHLY", null, null).isEmpty());
        assertTrue(reports.getReservationStats(null, null, 10).totalReservations() > 0);
        assertFalse(reports.getOverdueLoans(null, null).isEmpty());

        JdbcTemplate jdbc = report.getJdbcTemplate();
        assertDenied(() -> jdbc.queryForList("SELECT password_hash FROM user_account"));
        assertDenied(() -> jdbc.queryForList("SELECT phone_encrypted FROM user_account"));
        assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE book SET title = 'x' WHERE book_id = 1"));
    }

    @Test
    void adminAccountManagesStaffAndReadsTheAuditLog() {
        int id = staff.createStaff(new StaffCreateRequest("New Librarian", "new.librarian@test.local", "Secret#123",
                Role.LIBRARIAN), ADMIN_ID).accountId();
        staff.updateStaff(id, new StaffUpdateRequest("New Admin", "new.librarian@test.local", Role.ADMIN), ADMIN_ID);
        staff.updateStatus(id, new AccountStatusUpdateRequest(AccountStatus.SUSPENDED, "test"), ADMIN_ID);
        assertEquals(3, auditLog.search(ADMIN_ID, null, "user_account", id, null, null, 0, 10).totalElements());
    }

    @Test
    void failedAuditRowUndoesTheStaffChange() {
        // Actor 999999 does not exist, so the audit row breaks its foreign key after the account was inserted.
        assertThrows(DataAccessException.class, () -> staff.createStaff(new StaffCreateRequest("Rolled Back",
                "rolled.back@test.local", "Secret#123", Role.LIBRARIAN), 999999));
        assertFalse(accounts.existsByEmail("rolled.back@test.local"));
    }

    @Test
    void appAccountManagesMembersButCannotPromoteThemOrReadTheAuditLog() {
        int id = members.register(new MemberCreateRequest("New Member", "new.member@test.local", "Secret#123",
                "0901234567"), 2).accountId();
        assertDenied(() -> app.update("UPDATE user_account SET role = 'ADMIN' WHERE account_id = ?", id));
        assertDenied(() -> app.queryForList("SELECT * FROM audit_log LIMIT 1"));
        assertDenied(() -> app.update("DELETE FROM loan WHERE loan_id = 1"));
    }
}
