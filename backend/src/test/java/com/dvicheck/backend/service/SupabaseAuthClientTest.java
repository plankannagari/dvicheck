package com.dvicheck.backend.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Day 40: only Supabase's error_code is logged — never the body or message. */
class SupabaseAuthClientTest {

    @Test
    void extractsErrorCode() {
        assertThat(SupabaseAuthClient.errorCode(
                "{\"code\":422,\"error_code\":\"phone_provider_disabled\",\"msg\":\"Unsupported phone provider\"}"))
                .isEqualTo("phone_provider_disabled");
    }

    @Test
    void unknownWhenMissingOrUnsafe() {
        assertThat(SupabaseAuthClient.errorCode(null)).isEqualTo("unknown");
        assertThat(SupabaseAuthClient.errorCode("<html>bad gateway</html>")).isEqualTo("unknown");
        // a value that isn't a plain code (could carry input) is not echoed
        assertThat(SupabaseAuthClient.errorCode("{\"error_code\":\"+15550001111 bad\"}")).isEqualTo("unknown");
    }
}
