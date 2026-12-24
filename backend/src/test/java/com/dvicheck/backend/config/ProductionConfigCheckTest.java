package com.dvicheck.backend.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductionConfigCheckTest {

    private static Map<String, String> complete() {
        Map<String, String> p = new HashMap<>();
        p.put("spring.datasource.url", "jdbc:postgresql://db.internal:5432/railway");
        p.put("spring.datasource.username", "postgres");
        p.put("spring.datasource.password", "s3cr3t-db-password");
        p.put("dvicheck.jwt.secret", "a-very-long-random-production-secret-0123456789");
        p.put("dvicheck.google.vision.api-key", "real-vision-key");
        p.put("app.google.gemini.api-key", "real-gemini-key");
        p.put("app.revenuecat.webhook-secret", "real-webhook-secret");
        p.put("dvicheck.supabase.url", "https://project.supabase.co");
        p.put("dvicheck.supabase.anon-key", "real-anon-key");
        p.put("app.ai.use-gemini-analyser", "true");
        return p;
    }

    @Test
    void completeConfig_noProblems() {
        assertEquals(List.of(), ProductionConfigCheck.check(complete()::get));
    }

    @Test
    void blankSecret_namesTheEnvVar() {
        Map<String, String> p = complete();
        p.put("app.revenuecat.webhook-secret", "  ");
        p.remove("dvicheck.google.vision.api-key");

        List<String> problems = ProductionConfigCheck.check(p::get);

        assertTrue(problems.contains("REVENUECAT_WEBHOOK_SECRET is not set"), problems.toString());
        assertTrue(problems.contains("GOOGLE_VISION_API_KEY is not set"), problems.toString());
    }

    @Test
    void shortOrDevJwtSecret_rejected() {
        Map<String, String> p = complete();
        p.put("dvicheck.jwt.secret", "too-short");
        assertTrue(ProductionConfigCheck.check(p::get).contains("JWT_SECRET must be at least 32 bytes"));

        p.put("dvicheck.jwt.secret", "dev-only-jwt-secret-change-me-please-32-bytes-min");
        assertTrue(ProductionConfigCheck.check(p::get).contains("JWT_SECRET looks like a dev/test placeholder"));
    }

    @Test
    void localhostDatabase_rejected() {
        Map<String, String> p = complete();
        p.put("spring.datasource.url", "jdbc:postgresql://localhost:5432/dvicheck_dev");
        assertTrue(ProductionConfigCheck.check(p::get).contains("database URL points at localhost (PGHOST)"));
    }

    @Test
    void anthropicKey_onlyRequiredWhenClaudeAnalyserIsOn() {
        Map<String, String> p = complete();
        assertEquals(List.of(), ProductionConfigCheck.check(p::get)); // gemini analyser, no Claude key: fine

        p.put("app.ai.use-gemini-analyser", "false");
        assertTrue(ProductionConfigCheck.check(p::get).get(0).startsWith("ANTHROPIC_API_KEY is not set"));
    }

    @Test
    void localhostDatabase_allowedOnlyWithExplicitOptIn() {
        Map<String, String> p = complete();
        p.put("spring.datasource.url", "jdbc:postgresql://localhost:5432/dvicheck_dev");
        p.put(ProductionConfigCheck.ALLOW_LOCAL_DB, "true");
        assertEquals(List.of(), ProductionConfigCheck.check(p::get));
    }
}
