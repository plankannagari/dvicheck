package com.dvicheck.backend.exception;

import com.dvicheck.backend.dto.ApiErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Day 40: malformed JSON is a 400 that never echoes the input. */
class GlobalExceptionHandlerTest {

    @Test
    void unreadableBody_is400_withoutEchoingInput() {
        var ex = new HttpMessageNotReadableException(
                "JSON parse error: Unexpected end-of-input near \"+15550001111\"", mock(HttpInputMessage.class));
        ResponseEntity<ApiErrorResponse> res = new GlobalExceptionHandler().handleUnreadableBody(ex);

        assertThat(res.getStatusCode().value()).isEqualTo(400);
        assertThat(res.getBody().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(res.getBody().message()).doesNotContain("1555").doesNotContain("JSON parse");
    }
}
