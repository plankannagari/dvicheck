package com.dvicheck.backend.service;

import com.dvicheck.backend.exception.DvicheckException;
import com.dvicheck.backend.util.LogSafe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class SupabaseAuthClient {

    private final RestClient restClient;

    public SupabaseAuthClient(
            @Value("${dvicheck.supabase.url}") String supabaseUrl,
            @Value("${dvicheck.supabase.anon-key}") String anonKey
    ) {
        this.restClient = RestClient.builder()
                .baseUrl(supabaseUrl + "/auth/v1")
                .defaultHeader("apikey", anonKey)
                .defaultHeader("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public void sendOtp(String phone) {
        try {
            restClient.post()
                    .uri("/otp")
                    .body(Map.of("phone", phone))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            logFailure("send-otp", e);
            throw DvicheckException.badRequest("Failed to send OTP");
        }
    }

    public void verifyOtp(String phone, String otp) {
        try {
            restClient.post()
                    .uri("/verify")
                    .body(Map.of("type", "sms", "phone", phone, "token", otp))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            logFailure("verify-otp", e);
            throw DvicheckException.badRequest("Invalid or expired OTP");
        }
    }

    // Day 40: Supabase failures were invisible (every one became the same 400, nothing logged).
    // Log Supabase's HTTP status and its machine-readable error_code ONLY — never the phone, the
    // OTP or the raw body/message, which can echo the request.
    private static final Pattern ERROR_CODE = Pattern.compile("\"error_code\"\\s*:\\s*\"([a-z0-9_]{1,64})\"");

    private void logFailure(String op, RestClientException e) {
        if (e instanceof RestClientResponseException r) {
            log.warn("Supabase {} rejected: status={} error_code={}",
                    op, r.getStatusCode().value(), errorCode(r.getResponseBodyAsString()));
        } else {
            log.warn("Supabase {} failed: {}", op, LogSafe.describe(e));
        }
    }

    /** The error_code field of a Supabase auth error body, or "unknown". Package-private for tests. */
    static String errorCode(String body) {
        if (body == null) return "unknown";
        Matcher m = ERROR_CODE.matcher(body);
        return m.find() ? m.group(1) : "unknown";
    }
}
