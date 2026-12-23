package com.vincalibre.vincalibre.config;

import com.vincalibre.vincalibre.repository.AuditLogRepository;
import com.vincalibre.vincalibre.repository.UserAccountRepository;
import com.vincalibre.vincalibre.service.AuditService;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The application signs in to MySQL with three accounts, each limited by its role in {@code privileges.sql}:
 *
 * <ul>
 *   <li>{@code vincalibre_app}: login, catalog, members, circulation. Spring Boot creates this connection pool
 *       from {@code spring.datasource.*}, and it is used wherever nothing else is asked for.</li>
 *   <li>{@code vincalibre_report}: read-only, used by the reports ({@code @Qualifier("report")}).</li>
 *   <li>{@code vincalibre_admin}: staff accounts and the audit log ({@code @Qualifier("admin")}).</li>
 * </ul>
 *
 * <p>{@code defaultCandidate = false} means a bean is only injected where its qualifier is written, so code can
 * never use the admin account by accident.
 */
@Configuration
public class DatabaseAccountsConfig {

    public static final String ADMIN = "admin";
    public static final String REPORT = "report";
    public static final String ADMIN_TRANSACTIONS = "adminTransactionManager";

    @Bean(defaultCandidate = false)
    @Qualifier(REPORT)
    HikariDataSource reportDataSource(@Value("${spring.datasource.url}") String url,
                                      @Value("${vincalibre.datasource.report.username}") String username,
                                      @Value("${vincalibre.datasource.report.password}") String password) {
        HikariDataSource pool = pool("report-pool", url, username, password);
        pool.setReadOnly(true);
        return pool;
    }

    @Bean(defaultCandidate = false)
    @Qualifier(REPORT)
    NamedParameterJdbcTemplate reportJdbc(@Qualifier(REPORT) DataSource dataSource) {
        return new NamedParameterJdbcTemplate(dataSource);
    }

    @Bean(defaultCandidate = false)
    @Qualifier(ADMIN)
    HikariDataSource adminDataSource(@Value("${spring.datasource.url}") String url,
                                     @Value("${vincalibre.datasource.admin.username}") String username,
                                     @Value("${vincalibre.datasource.admin.password}") String password) {
        return pool("admin-pool", url, username, password);
    }

    @Bean(defaultCandidate = false)
    @Qualifier(ADMIN)
    NamedParameterJdbcTemplate adminJdbc(@Qualifier(ADMIN) DataSource dataSource) {
        return new NamedParameterJdbcTemplate(dataSource);
    }

    /** A staff change and its audit row are saved together, so both must use this one transaction manager. */
    @Bean(name = ADMIN_TRANSACTIONS, defaultCandidate = false)
    @Qualifier(ADMIN)
    PlatformTransactionManager adminTransactionManager(@Qualifier(ADMIN) DataSource dataSource) {
        return new JdbcTransactionManager(dataSource);
    }

    @Bean(defaultCandidate = false)
    @Qualifier(ADMIN)
    UserAccountRepository adminUserAccountRepository(@Qualifier(ADMIN) NamedParameterJdbcTemplate jdbc) {
        return new UserAccountRepository(jdbc);
    }

    @Bean(defaultCandidate = false)
    @Qualifier(ADMIN)
    AuditService adminAuditService(@Qualifier(ADMIN) NamedParameterJdbcTemplate jdbc) {
        return new AuditService(new AuditLogRepository(jdbc));
    }

    /** Small pools: few people use these pages. They connect on first use, after the database setup has run. */
    private static HikariDataSource pool(String name, String url, String username, String password) {
        HikariDataSource pool = new HikariDataSource();
        pool.setPoolName(name);
        pool.setJdbcUrl(url);
        pool.setUsername(username);
        pool.setPassword(password);
        pool.setMaximumPoolSize(3);
        pool.setMinimumIdle(0);
        return pool;
    }
}
