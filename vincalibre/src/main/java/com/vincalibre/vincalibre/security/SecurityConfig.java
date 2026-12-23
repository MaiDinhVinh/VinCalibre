package com.vincalibre.vincalibre.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(RestAuthenticationEntryPoint authenticationEntryPoint,
                          RestAccessDeniedHandler accessDeniedHandler) {
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /**
     * REST API chain. Every dashboard section loads its data from these endpoints, so the role
     * rules below are what actually protects the Member, Librarian and Admin sections.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(fixation -> fixation.migrateSession()))
                .securityContext(ctx -> ctx.securityContextRepository(securityContextRepository()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(auth -> auth
                        // Public authentication endpoints
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/api/auth/logout", "/api/auth/me").authenticated()

                        // Admin-only endpoints (staff accounts & audit logs)
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")

                        // Analytics & reporting (staff only)
                        .requestMatchers("/api/reports/**").hasAnyRole("ADMIN", "LIBRARIAN")

                        // Book reservation queue is staff-only (must precede general GET /api/books/**)
                        .requestMatchers(HttpMethod.GET, "/api/books/*/reservations").hasAnyRole("ADMIN", "LIBRARIAN")

                        // Catalog read access (all authenticated users); write access (staff only)
                        .requestMatchers(HttpMethod.GET, "/api/books/**", "/api/authors/**", "/api/categories/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/books/**", "/api/authors/**", "/api/categories/**").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.PUT, "/api/books/**", "/api/authors/**", "/api/categories/**").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.DELETE, "/api/books/**", "/api/authors/**", "/api/categories/**").hasAnyRole("ADMIN", "LIBRARIAN")

                        // Physical copies (staff only; book-scoped copies covered by GET /api/books/**)
                        .requestMatchers("/api/copies/**").hasAnyRole("ADMIN", "LIBRARIAN")

                        // Members: self-read allowed via ownership check in service; list/write staff only
                        .requestMatchers(HttpMethod.GET, "/api/members").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.POST, "/api/members/**").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.PUT, "/api/members/**").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.PATCH, "/api/members/**").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.GET, "/api/members/**").authenticated()

                        // Loans
                        .requestMatchers(HttpMethod.GET, "/api/loans/my").hasRole("MEMBER")
                        .requestMatchers(HttpMethod.POST, "/api/loans/checkout").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.POST, "/api/loans/*/return").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.POST, "/api/loans/*/renew").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/loans", "/api/loans/overdue").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.GET, "/api/loans/*").authenticated()

                        // Reservations
                        .requestMatchers(HttpMethod.GET, "/api/reservations/my").hasRole("MEMBER")
                        .requestMatchers(HttpMethod.GET, "/api/reservations").hasAnyRole("ADMIN", "LIBRARIAN")
                        .requestMatchers(HttpMethod.POST, "/api/reservations/**").authenticated()

                        // Any other API endpoint requires authentication
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()
                )
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable());

        return http.build();
    }

    /**
     * Web page chain (everything that is not /api/**). Pages require a signed-in session and send
     * anonymous visitors to /login instead of returning JSON. Which dashboard sections a page
     * contains is decided on the server from the account role (see PageController).
     */
    @Bean
    @Order(2)
    public SecurityFilterChain pageSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityContext(ctx -> ctx.securityContextRepository(securityContextRepository()))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/error", "/favicon.ico", "/css/**", "/js/**").permitAll()
                        // management pages: staff only
                        .requestMatchers("/copies", "/circulation", "/members").hasAnyRole("LIBRARIAN", "ADMIN")
                        // administration pages: administrators only
                        .requestMatchers("/staff", "/audit-log").hasRole("ADMIN")
                        // /dashboard, /catalog and /reservations: any signed-in role
                        .anyRequest().authenticated())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable());

        return http.build();
    }
}
