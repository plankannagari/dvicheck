package com.dvicheck.backend.exception;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerStatusTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private int status(String code) {
        return handler.handleDvicheckException(new DvicheckException(code, "msg")).getStatusCode().value();
    }

    @Test
    void scanLimitReached_is429_andProRequiredStays402() {
        // Day 41: every new errorCode needs its own case, or it silently falls through to 400
        assertThat(status("SCAN_LIMIT_REACHED")).isEqualTo(429);
        assertThat(status("PRO_REQUIRED")).isEqualTo(402);
        assertThat(status("SOMETHING_NEW")).isEqualTo(400);
    }
}
