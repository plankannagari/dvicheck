package com.dvicheck.backend.config;

import com.dvicheck.backend.dto.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        // CORS: deliberately NOT configured (Day 39). The mobile app is native (no CORS) and the
        // admin page is same-origin, so no origin is ever allowed — never add a wildcard here.
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/send-otp", "/api/auth/verify-otp", "/api/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        // Railway's health check has no token (Day 39). ONLY health: every other
                        // /actuator path is neither exposed (management.endpoints.web.exposure)
                        // nor permitted (falls to anyRequest().authenticated()).
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // Can't require a dvicheck JWT here — RevenueCat's servers don't have one.
                        // The webhook-secret check in WebhookController is what protects this instead.
                        .requestMatchers("/api/webhooks/**").permitAll()
                        // Admin dashboard STATIC SHELL only (Day 38): these files contain no data.
                        // Every data call goes to /api/admin/**, which is NOT listed here and stays
                        // behind the JWT (anyRequest().authenticated()) plus AdminGuard's 404.
                        .requestMatchers(HttpMethod.GET,
                                "/admin", "/admin/", "/admin/index.html", "/admin/admin.js", "/admin/admin.css")
                        .permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write(objectMapper.writeValueAsString(ApiResponse.error("Unauthorized")));
                }))
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * No username/password users exist — auth is OTP + our own JWT (JwtAuthFilter). Declaring
     * this stops Spring Boot from creating its default in-memory "user" and printing a
     * "generated security password" into the (production) log at startup (Day 39).
     */
    @Bean
    public UserDetailsService noPasswordUsers() {
        return username -> {
            throw new UsernameNotFoundException("Password login is not supported");
        };
    }
}
