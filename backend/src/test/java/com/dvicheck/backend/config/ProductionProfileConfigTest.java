package com.dvicheck.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reads the REAL application-prod.yml / application.yml from the classpath (no Spring context,
 * placeholders left unresolved) and pins the production settings that matter (Day 39).
 * A change that weakens one of them must fail here, not on Railway.
 */
class ProductionProfileConfigTest {

    // The profile Railway activates (SPRING_PROFILES_ACTIVE=prod) — the file name below must match it
    private static final String PROD_PROFILE = "prod";

    private static Properties load(String file) {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource(file));
        Properties p = yaml.getObject();
        assertTrue(p != null && !p.isEmpty(), file + " not found on the classpath");
        return p;
    }

    private static final Properties PROD = load("application-" + PROD_PROFILE + ".yml");
    private static final Properties BASE = load("application.yml");

    @Test
    void prodProfileName_isOneDevModeSafetyCheckTreatsAsProduction() {
        assertTrue(DevModeSafetyCheck.isProduction(new String[] {PROD_PROFILE}));
    }

    @Test
    void devMode_isExplicitlyFalse_andSatisfiesDevModeSafetyCheck() {
        assertEquals("false", PROD.getProperty("app.auth.dev-mode"));
        boolean devMode = Boolean.parseBoolean(PROD.getProperty("app.auth.dev-mode"));
        assertDoesNotThrow(() -> DevModeSafetyCheck.check(devMode, new String[] {PROD_PROFILE}));
    }

    @Test
    void actuator_exposesOnlyHealth_withoutDetails() {
        for (Properties p : List.of(BASE, PROD)) {
            assertEquals("health", p.getProperty("management.endpoints.web.exposure.include"));
            assertEquals("never", p.getProperty("management.endpoint.health.show-details"));
        }
        assertEquals("false", BASE.getProperty("management.endpoints.web.discovery.enabled"));
    }

    @Test
    void flyway_isGuarded_andHibernateOnlyValidates() {
        assertEquals("true", PROD.getProperty("spring.flyway.clean-disabled"));
        assertEquals("false", PROD.getProperty("spring.flyway.baseline-on-migrate"));
        assertEquals("validate", PROD.getProperty("spring.jpa.hibernate.ddl-auto"));
    }

    @Test
    void portAndDatasource_comeFromRailwayVariables() {
        assertEquals("${PORT:8080}", PROD.getProperty("server.port"));
        assertEquals("jdbc:postgresql://${PGHOST}:${PGPORT}/${PGDATABASE}", PROD.getProperty("spring.datasource.url"));
        assertEquals("${PGUSER}", PROD.getProperty("spring.datasource.username"));
        assertEquals("${PGPASSWORD}", PROD.getProperty("spring.datasource.password"));
    }

    @Test
    void secrets_arePlainEnvPlaceholders_withNoDefaults() {
        // "${NAME}" only — a "${NAME:default}" would let a missing secret start silently
        String plainPlaceholder = "\\$\\{[A-Z0-9_]+}";
        List<String> secretKeys = List.of(
            "spring.datasource.url", "spring.datasource.username", "spring.datasource.password",
            "dvicheck.jwt.secret", "dvicheck.supabase.url", "dvicheck.supabase.anon-key",
            "dvicheck.google.vision.api-key", "app.google.gemini.api-key",
            "app.anthropic.api-key", "app.revenuecat.webhook-secret");
        for (String key : secretKeys) {
            String value = BASE.getProperty(key);
            assertTrue(value != null && value.matches(plainPlaceholder),
                key + " in application.yml must be a ${ENV_VAR} placeholder with no default");
        }
    }

    @Test
    void prodFile_containsNoLiteralSecretValues() {
        PROD.stringPropertyNames().stream()
            .filter(k -> k.matches("(?i).*(password|secret|api-key|anon-key|token).*"))
            .forEach(k -> assertTrue(PROD.getProperty(k).startsWith("${"),
                k + " in application-prod.yml must come from an env var"));
    }
}
