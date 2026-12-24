package com.dvicheck.backend.util;

import com.fasterxml.jackson.core.JsonParseException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.client.ResourceAccessException;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LogSafeTest {

    private static final String KEY = "AIzaSyFAKE_but_shaped_like_a_real_key_123";

    @Test
    void restClientUrlKey_isRedacted() {
        var e = new ResourceAccessException("I/O error on POST request for \"https://vision.googleapis.com/v1/images:annotate?key="
            + KEY + "\": Read timed out", new IOException("Read timed out"));
        String d = LogSafe.describe(e);
        assertFalse(d.contains(KEY), d);
        assertTrue(d.contains("key=***"), d);
        assertTrue(d.contains("Read timed out"), "the useful part of the message stays: " + d);
    }

    @Test
    void tokensKeysAndPhones_areRedacted() {
        String d = LogSafe.describe(new IllegalStateException(
            "push to ExponentPushToken[abcDEF123] for +15084149098 with Bearer eyJhbGciOi.eyJzdWIiOiIx.c2lnbmF0dXJl sk-ant-api03-SECRETSECRET"));
        assertFalse(d.contains("abcDEF123"), d);
        assertFalse(d.contains("508414"), d);
        assertTrue(d.contains("9098"), "last 4 digits kept: " + d);
        assertFalse(d.contains("eyJhbGciOi"), d);
        assertFalse(d.contains("SECRETSECRET"), d);
    }

    @Test
    void payloadCarryingTypes_logTypeOnly() {
        assertEquals(JsonParseException.class.getName(),
            LogSafe.describe(new JsonParseException(null, "Unrecognized token 'MILK 2L 4.99'")));
        assertEquals(DataIntegrityViolationException.class.getName(),
            LogSafe.describe(new DataIntegrityViolationException("Key (normalised_name)=(organic eggs) already exists")));
        assertEquals(NumberFormatException.class.getName(),
            LogSafe.describe(new NumberFormatException("For input string: \"12.3x\"")));
    }

    @Test
    void scrubbed_keepsStackTraceAndCauseChain_dropsPayload() {
        var cause = new JsonParseException(null, "Unrecognized token 'BREAD'");
        var top = new RuntimeException("wrapper ?key=" + KEY, cause);

        Throwable s = LogSafe.scrubbed(top);

        assertArrayEquals(top.getStackTrace(), s.getStackTrace());
        assertFalse(s.getMessage().contains(KEY));
        assertNotNull(s.getCause());
        assertEquals(JsonParseException.class.getName(), s.getCause().getMessage());
        assertArrayEquals(cause.getStackTrace(), s.getCause().getStackTrace());
    }

    @Test
    void last4() {
        assertEquals("****9098", LogSafe.last4("+15084149098"));
        assertEquals("****", LogSafe.last4("12"));
        assertEquals("****", LogSafe.last4(null));
    }
}
