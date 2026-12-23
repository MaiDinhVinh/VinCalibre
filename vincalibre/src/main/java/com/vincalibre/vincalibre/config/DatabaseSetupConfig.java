package com.vincalibre.vincalibre.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Runs {@link DatabaseSetup} during startup, before the web server accepts requests. */
@Configuration
@ConditionalOnProperty("vincalibre.db-setup.enabled")
public class DatabaseSetupConfig {

    @Bean
    InitializingBean databaseSetup(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username}") String appUsername,
            @Value("${spring.datasource.password}") String appPassword,
            @Value("${vincalibre.db-setup.root-username}") String rootUsername,
            @Value("${vincalibre.db-setup.root-password}") String rootPassword,
            @Value("${vincalibre.datasource.admin.username}") String adminUsername,
            @Value("${vincalibre.datasource.admin.password}") String adminPassword,
            @Value("${vincalibre.datasource.report.username}") String reportUsername,
            @Value("${vincalibre.datasource.report.password}") String reportPassword) {
        return () -> new DatabaseSetup(new DatabaseSetup.Settings(url, rootUsername, rootPassword,
                new DatabaseSetup.Account(appUsername, appPassword),
                new DatabaseSetup.Account(adminUsername, adminPassword),
                new DatabaseSetup.Account(reportUsername, reportPassword))).run();
    }
}
