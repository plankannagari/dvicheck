package com.dvicheck.backend.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Fail fast in production when a required secret is missing or obviously not real (Day 39).
 *
 * application.yml has NO defaults for secrets, so an unset env var already stops startup with
 * Spring's "Could not resolve placeholder 'JWT_SECRET'" error. This adds the cases that
 * error can't catch: a variable that is SET but blank, a JWT secret shorter than HS256 needs,
 * and dev/test placeholder values. The message names every offending env var at once.
 *
 * Production = an active "prod"/"production" profile — the same rule as DevModeSafetyCheck.
 */
@Slf4j
@Component
public class ProductionConfigCheck {

    static final int MIN_JWT_SECRET_BYTES = 32;

    // Local smoke test only: lets a prod-profile run use a localhost database. Read straight
    // from the environment; never set it on Railway (it would only mask a wrong PGHOST).
    static final String ALLOW_LOCAL_DB = "PROD_CHECK_ALLOW_LOCAL_DB";

    // property -> env var that feeds it (application-prod.yml / application.yml)
    static final Map<String, String> ALWAYS_REQUIRED = Map.of(
        "spring.datasource.url", "PGHOST/PGPORT/PGDATABASE",
        "spring.datasource.username", "PGUSER",
        "spring.datasource.password", "PGPASSWORD",
        "dvicheck.jwt.secret", "JWT_SECRET",
        "dvicheck.google.vision.api-key", "GOOGLE_VISION_API_KEY",
        "app.google.gemini.api-key", "GEMINI_API_KEY",
        "app.revenuecat.webhook-secret", "REVENUECAT_WEBHOOK_SECRET",
        // Real phone OTP: prod always runs with dev-mode=false (DevModeSafetyCheck)
        "dvicheck.supabase.url", "SUPABASE_URL",
        "dvicheck.supabase.anon-key", "SUPABASE_ANON_KEY"
    );

    private final Environment environment;

    public ProductionConfigCheck(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void verify() {
        if (!DevModeSafetyCheck.isProduction(environment.getActiveProfiles())) return;
        List<String> problems = check(environment::getProperty);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Production configuration is incomplete: " + String.join("; ", problems));
        }
        log.info("Production configuration check passed");
    }

    /** Returns one message per problem, each naming the env var. Empty = OK. */
    static List<String> check(Function<String, String> property) {
        List<String> problems = new ArrayList<>();
        ALWAYS_REQUIRED.entrySet().stream()
            .sorted(Map.Entry.comparingByValue())
            .forEach(e -> {
                String value = property.apply(e.getKey());
                if (value == null || value.isBlank()) {
                    problems.add(e.getValue() + " is not set");
                } else if (looksLikePlaceholder(value)) {
                    problems.add(e.getValue() + " looks like a dev/test placeholder");
                }
            });

        // Claude is only called when the Gemini analyser is switched off
        if ("false".equalsIgnoreCase(property.apply("app.ai.use-gemini-analyser"))) {
            String key = property.apply("app.anthropic.api-key");
            if (key == null || key.isBlank() || looksLikePlaceholder(key)) {
                problems.add("ANTHROPIC_API_KEY is not set (required while app.ai.use-gemini-analyser=false)");
            }
        }

        String jwt = property.apply("dvicheck.jwt.secret");
        if (jwt != null && !jwt.isBlank() && jwt.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_SECRET_BYTES) {
            problems.add("JWT_SECRET must be at least " + MIN_JWT_SECRET_BYTES + " bytes");
        }

        String db = property.apply("spring.datasource.url");
        if (db != null && (db.contains("localhost") || db.contains("127.0.0.1"))) {
            if ("true".equalsIgnoreCase(property.apply(ALLOW_LOCAL_DB))) {
                log.warn("Production profile is using a LOCAL database ({}=true) - local smoke test only", ALLOW_LOCAL_DB);
            } else {
                problems.add("database URL points at localhost (PGHOST)");
            }
        }
        return problems;
    }

    private static boolean looksLikePlaceholder(String value) {
        String v = value.toLowerCase();
        return Arrays.asList("placeholder", "placeholder-key", "changeme", "change-me").contains(v)
            || v.startsWith("dev-only") || v.startsWith("test-only");
    }
}
