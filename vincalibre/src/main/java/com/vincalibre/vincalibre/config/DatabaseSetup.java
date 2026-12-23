package com.vincalibre.vincalibre.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Prepares the MySQL database when the application starts, by running the scripts in
 * {@code resources/db} in this order:
 *
 * <ol>
 *   <li>{@code schema.sql} and {@code seed.sql}: only if the database is missing or every table is empty</li>
 *   <li>{@code upgrade_phone.sql}: only if the phone column is missing</li>
 *   <li>{@code objects.sql}: always; it only replaces views, procedures and triggers</li>
 *   <li>{@code privileges.sql}: always, after objects.sql, because replacing a procedure drops its grants</li>
 * </ol>
 *
 * <p>Safety: {@code schema.sql} starts with DROP DATABASE, so it is never run once any table holds a row.
 * A database with rows but missing tables is left alone and startup stops with an explanation.
 *
 * <p>This class connects with the MySQL administrator account. The application itself keeps using the
 * three restricted accounts described in {@link DatabaseAccountsConfig}, whose passwords are set here.
 */
public class DatabaseSetup {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSetup.class);

    private static final String SCRIPT_DB = "vincalibre";
    private static final Set<String> TABLES = Set.of("user_account", "category", "author", "book", "book_author",
            "book_copy", "loan", "reservation", "audit_log");
    private static final Pattern JDBC_URL = Pattern.compile("^(jdbc:mysql://[^/]+/)([A-Za-z0-9_]+)(\\?.*)?$");

    private final Settings settings;
    private final String serverUrl;
    private final String database;

    /** A MySQL account the application signs in with. */
    public record Account(String username, String password) {
    }

    /** The root login is used only here; the application runs with the other three accounts. */
    public record Settings(String url, String rootUsername, String rootPassword,
                           Account app, Account admin, Account report) {
    }

    public DatabaseSetup(Settings settings) {
        this.settings = settings;
        Matcher m = JDBC_URL.matcher(settings.url());
        if (!m.matches()) {
            throw new DatabaseSetupException("The database URL is not in the form jdbc:mysql://host:port/database.",
                    "Fix DB_URL, or remove it to use the default.", null);
        }
        this.database = m.group(2);
        this.serverUrl = m.group(1) + (m.group(3) == null ? "" : m.group(3));
    }

    public void run() {
        try (Connection c = connectAsRoot()) {
            if (c == null) {
                return;
            }
            // Two copies of the app starting together must not both build the database.
            if (!"1".equals(queryOne(c, "SELECT GET_LOCK('vincalibre_setup', 60)"))) {
                throw new SQLException("Another application is still setting up the database");
            }
            try {
                setUp(c);
            } finally {
                queryOne(c, "SELECT RELEASE_LOCK('vincalibre_setup')");
            }
        } catch (SQLException | IOException | org.springframework.dao.DataAccessException e) {
            throw new DatabaseSetupException("Setting up the database '" + database + "' failed: " + rootMessage(e),
                    "Fix the problem above and start the application again. Finished steps are not repeated on your data.", e);
        }
    }

    private Connection connectAsRoot() {
        try {
            return DriverManager.getConnection(serverUrl, settings.rootUsername(), settings.rootPassword());
        } catch (SQLException e) {
            if (allAccountsWork()) {
                log.warn("Database setup skipped: could not sign in to MySQL as '{}' ({}). The database is already "
                        + "usable, so the application continues.", settings.rootUsername(), e.getMessage());
                return null;
            }
            boolean denied = "28000".equals(e.getSQLState());
            throw new DatabaseSetupException(denied
                    ? "MySQL refused the password for '" + settings.rootUsername() + "'."
                    : "Could not connect to MySQL: " + rootMessage(e),
                    denied
                    ? "Set MYSQL_ROOT_PASSWORD in src/main/resources/application-local.properties "
                            + "(copy application-local.properties.example if the file does not exist)."
                    : "Check that MySQL is installed and running, and that DB_URL points to it.", e);
        }
    }

    private boolean allAccountsWork() {
        return canRun(settings.app(), "SELECT phone_encrypted FROM user_account LIMIT 1",
                        "SELECT book_id FROM v_catalog_availability LIMIT 1")
                && canRun(settings.admin(), "SELECT audit_id FROM audit_log LIMIT 1")
                && canRun(settings.report(), "SELECT loan_id FROM v_overdue_loans LIMIT 1",
                        "SELECT full_name FROM user_account LIMIT 1");
    }

    private boolean canRun(Account account, String... queries) {
        try (Connection c = DriverManager.getConnection(settings.url(), account.username(), account.password())) {
            for (String sql : queries) {
                queryOne(c, sql);
            }
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    private void setUp(Connection c) throws SQLException, IOException {
        Set<String> missing = new TreeSet<>(TABLES);
        missing.removeAll(existingTables(c));
        boolean hasData = hasData(c);

        if (!hasData) {
            log.info("Database '{}' is missing or empty: creating tables and loading the demo data", database);
            runScript(c, "schema.sql");
            runScript(c, "seed.sql");
        } else if (!missing.isEmpty()) {
            throw new DatabaseSetupException("The database '" + database + "' contains data but these tables are missing: "
                    + String.join(", ", missing) + ". Nothing was changed.",
                    "Restore a backup, or drop the database yourself if you do not need its data, then start again.", null);
        } else {
            log.info("Database '{}' already contains data: keeping it", database);
        }

        c.setCatalog(database);
        if ("0".equals(queryOne(c, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ? "
                + "AND table_name = 'user_account' AND column_name = 'phone_encrypted'", database))) {
            runScript(c, "upgrade_phone.sql");
        }
        runScript(c, "objects.sql");
        setUpAccounts(c);
        log.info("Database '{}' is ready", database);
    }

    private void setUpAccounts(Connection c) throws SQLException, IOException {
        runScript(c, "privileges.sql");
        String host = clientHost(c);
        setConfiguredPassword(c, host, database + "_app", settings.app(), "DB_PASSWORD");
        setConfiguredPassword(c, host, database + "_admin", settings.admin(), "DB_ADMIN_PASSWORD");
        setConfiguredPassword(c, host, database + "_report", settings.report(), "DB_REPORT_PASSWORD");
    }

    private void setConfiguredPassword(Connection c, String host, String name, Account account, String property)
            throws SQLException {
        // Only our own accounts: if someone configures root here, root's password must never change.
        if (!name.equals(account.username())) {
            return;
        }
        if (account.password().isBlank()) {
            throw new DatabaseSetupException("No password is configured for the MySQL account '" + name + "'.",
                    "Set " + property + " in src/main/resources/application-local.properties "
                            + "(any password you choose; the account is created with it).", null);
        }
        setPassword(c, name, host, account.password());
    }

    private void setPassword(Connection c, String account, String host, String password) throws SQLException {
        // The driver fills in the placeholders with correct quoting before sending the statement.
        try (PreparedStatement ps = c.prepareStatement("ALTER USER ?@? IDENTIFIED BY ?")) {
            ps.setString(1, account);
            ps.setString(2, host);
            ps.setString(3, password);
            ps.execute();
        }
    }

    /** "localhost" normally; an address when MySQL runs in Docker or does not resolve host names. */
    private String clientHost(Connection c) throws SQLException {
        String user = queryOne(c, "SELECT USER()");
        return user.substring(user.lastIndexOf('@') + 1);
    }

    private Set<String> existingTables(Connection c) throws SQLException {
        Set<String> found = new TreeSet<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT LOWER(table_name) FROM information_schema.tables "
                + "WHERE table_schema = ? AND table_type = 'BASE TABLE'")) {
            ps.setString(1, database);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    found.add(rs.getString(1));
                }
            }
        }
        return found;
    }

    /** Looks at every table in the database, including ones this project does not know about. */
    private boolean hasData(Connection c) throws SQLException {
        for (String table : existingTables(c)) {
            if (queryOne(c, "SELECT 1 FROM `" + database + "`.`" + table.replace("`", "``") + "` LIMIT 1") != null) {
                return true;
            }
        }
        return false;
    }

    private void runScript(Connection c, String file) throws SQLException, IOException {
        log.info("Running db/{}", file);
        String sql = adapt(file, new ClassPathResource("db/" + file).getContentAsString(StandardCharsets.UTF_8), c);
        // DELIMITER is a command of the mysql client, not SQL, so the parts are split here.
        String delimiter = ";";
        StringBuilder part = new StringBuilder();
        for (String line : sql.lines().toList()) {
            if (line.startsWith("DELIMITER ")) {
                execute(c, part.toString(), delimiter);
                part.setLength(0);
                delimiter = line.substring("DELIMITER ".length()).trim();
            } else {
                part.append(line).append('\n');
            }
        }
        execute(c, part.toString(), delimiter);
    }

    private static void execute(Connection c, String sql, String delimiter) {
        boolean onlyComments = sql.lines().allMatch(l -> l.isBlank() || l.startsWith("--"));
        if (!onlyComments) {
            ScriptUtils.executeSqlScript(c, new EncodedResource(new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)),
                    StandardCharsets.UTF_8), false, false, "--", delimiter, "/*", "*/");
        }
    }

    /** Points a script at the configured database, and at the host this computer connects from. */
    private String adapt(String file, String sql, Connection c) throws SQLException {
        if (file.equals("privileges.sql")) {
            String host = clientHost(c);
            if (!host.matches("[A-Za-z0-9_.:%-]+")) {
                throw new SQLException("Unexpected client host: " + host);
            }
            sql = sql.replace("'@'localhost'", "'@'" + host + "'")
                    .replace("'" + SCRIPT_DB + "_", "'" + database + "_")
                    .replace(" " + SCRIPT_DB + ".", " " + database + ".");
            // The placeholders are public, so never use them: each account starts with a random password.
            for (String name : List.of("ADMIN", "APP", "REPORT")) {
                sql = sql.replace("CHANGE_ME_" + name + "_PASSWORD", randomPassword());
            }
            return sql;
        }
        return sql.replaceAll("(?m)^(DROP DATABASE IF EXISTS|CREATE DATABASE|USE) " + SCRIPT_DB + "\\b", "$1 " + database);
    }

    private static String randomPassword() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String queryOne(Connection c, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static String rootMessage(Throwable e) {
        while (e.getCause() != null) {
            e = e.getCause();
        }
        return e.getMessage();
    }
}
