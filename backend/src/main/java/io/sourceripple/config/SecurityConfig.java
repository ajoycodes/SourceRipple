package io.sourceripple.config;

import io.sourceripple.controller.SpaController;
import io.sourceripple.security.ApiKeyAuthenticationFilter;
import io.sourceripple.security.CsrfCookieFilter;
import io.sourceripple.security.DatabaseUserDetailsService;
import io.sourceripple.security.JsonAccessDeniedHandler;
import io.sourceripple.security.JsonAuthenticationEntryPoint;
import io.sourceripple.service.apikey.ApiKeyService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    private static final String TICK_TOKEN_HEADER = "X-SR-Tick-Token";

    // The only third-party origin is the GitHub API, for the star count on the landing page.
    private static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self' https://api.github.com; "
            + "frame-ancestors 'none'";

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    AuthenticationManager authenticationManager(
            DatabaseUserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        // Account status is checked only after the password matches, so a wrong password never reveals it.
        provider.setPreAuthenticationChecks(user -> {});
        provider.setPostAuthenticationChecks(SecurityConfig::checkAccountStatus);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    // The filter chains are checked in order. The first four each guard one path or caller, the last one guards the rest.

    // Prometheus is scraped with HTTP Basic. Its own user list keeps the scrape login out of the app.
    @Bean
    @Order(1)
    SecurityFilterChain metricsSecurityFilterChain(HttpSecurity http, SourceRippleProperties properties)
            throws Exception {
        PasswordEncoder encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        List<UserDetails> users = new ArrayList<>();

        SourceRippleProperties.Metrics metrics = properties.metrics();
        if (metrics != null && StringUtils.hasText(metrics.username()) && StringUtils.hasText(metrics.password())) {
            users.add(User.withUsername(metrics.username())
                    .password(encoder.encode(metrics.password()))
                    .roles("METRICS")
                    .build());
        }

        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(new InMemoryUserDetailsManager(users));
        provider.setPasswordEncoder(encoder);

        return http.securityMatcher("/actuator/prometheus")
                .authenticationManager(new ProviderManager(provider))
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("METRICS"))
                .httpBasic(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .build();
    }

    // The external cron calls the tick endpoint with a shared token header instead of a login.
    @Bean
    @Order(2)
    SecurityFilterChain tickSecurityFilterChain(
            HttpSecurity http,
            SourceRippleProperties properties,
            JsonAuthenticationEntryPoint authenticationEntryPoint)
            throws Exception {
        String secret = properties.tickToken();
        byte[] expected = secret == null || secret.isBlank() ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);

        return http.securityMatcher("/internal/scheduler/tick")
                .authorizeHttpRequests(auth -> auth.anyRequest().access((principal, context) ->
                        new AuthorizationDecision(hasTickToken(context.getRequest(), expected))))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(authenticationEntryPoint))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(cache -> cache.disable())
                .build();
    }

    // The demo webhook receiver is open, it checks the webhook signature itself.
    @Bean
    @Order(3)
    SecurityFilterChain demoReceiverSecurityFilterChain(HttpSecurity http) throws Exception {
        return http.securityMatcher("/demo/receiver")
                .authorizeHttpRequests(rules -> rules.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }

    // AI agents and scripts send a project API key as a Bearer token, to /mcp or to the read-only REST paths.
    // There is no session and no CSRF. Every other path, and every write, is denied before a controller runs.
    @Bean
    @Order(4)
    SecurityFilterChain apiKeySecurityFilterChain(
            HttpSecurity http,
            ApiKeyService keys,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            JsonAccessDeniedHandler accessDeniedHandler)
            throws Exception {
        return http.securityMatcher(SecurityConfig::usesApiKey)
                .addFilterBefore(new ApiKeyAuthenticationFilter(keys), AuthorizationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR, DispatcherType.ASYNC)
                        .permitAll()
                        .requestMatchers("/mcp", "/mcp/**")
                        .authenticated()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/projects/*",
                                "/api/v1/projects/*/watches",
                                "/api/v1/projects/*/dependencies",
                                "/api/v1/projects/*/changes",
                                "/api/v1/projects/*/impacts",
                                "/api/v1/watches/**",
                                "/api/v1/dependencies/**",
                                "/api/v1/changes/**",
                                "/api/v1/impacts/**")
                        .authenticated()
                        .anyRequest()
                        .denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(cache -> cache.disable())
                .build();
    }

    // Everything else uses the login session and CSRF protection.
    @Bean
    @Order(5)
    SecurityFilterChain applicationSecurityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            JsonAccessDeniedHandler accessDeniedHandler)
            throws Exception {
        return http.authorizeHttpRequests(SecurityConfig::urlRules)
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .cors(cors -> cors.disable())
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        .deleteCookies("SESSION"))
                .requestCache(cache -> cache.disable())
                .build();
    }

    private static void urlRules(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        RequestMatcher spaPage = request -> HttpMethod.GET.matches(request.getMethod())
                && SpaController.isSpaPage(request.getRequestURI().substring(request.getContextPath().length()));

        auth.dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login")
                .permitAll()
                .requestMatchers("/api/v1/public/**")
                .permitAll()
                .requestMatchers("/api/v1/admin/**")
                .hasRole("ADMIN")
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                .permitAll()
                .requestMatchers(
                        HttpMethod.GET,
                        "/index.html",
                        "/assets/**",
                        "/favicon.svg",
                        "/robots.txt",
                        "/sitemap.xml",
                        "/og.png")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/demo/vendor/**")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/public/**")
                .permitAll()
                .requestMatchers(spaPage)
                .permitAll()
                .anyRequest()
                .authenticated();
    }

    private static boolean usesApiKey(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return (header != null && header.startsWith(ApiKeyAuthenticationFilter.BEARER + "sr_"))
                || path.equals("/mcp")
                || path.startsWith("/mcp/");
    }

    private static boolean hasTickToken(HttpServletRequest request, byte[] expected) {
        var values = request.getHeaders(TICK_TOKEN_HEADER);
        if (expected.length == 0 || !values.hasMoreElements()) {
            return false;
        }

        byte[] supplied = values.nextElement().getBytes(StandardCharsets.UTF_8);
        // Exactly one header is allowed, and the compare takes the same time for any wrong token.
        return !values.hasMoreElements() && MessageDigest.isEqual(expected, supplied);
    }

    private static void checkAccountStatus(UserDetails user) {
        if (!user.isAccountNonLocked()) {
            throw new LockedException("The account is locked.");
        }
        if (!user.isEnabled()) {
            throw new DisabledException("The account is disabled.");
        }
        if (!user.isAccountNonExpired()) {
            throw new AccountExpiredException("The account has expired.");
        }
        if (!user.isCredentialsNonExpired()) {
            throw new CredentialsExpiredException("The credentials have expired.");
        }
    }
}
