package com.dvicheck.backend.util;

import java.util.regex.Pattern;

/**
 * Log-safe exception descriptions (Day 39). Production logs must never contain phone
 * numbers, OTP codes, JWTs, push tokens, API keys or receipt text — but exception
 * MESSAGES often do:
 *   - Spring RestClient I/O errors include the full request URL, i.e. "?key=<API key>"
 *   - Jackson parse errors quote the input (AI output = receipt items)
 *   - JDBC/constraint errors quote the offending row values
 *   - request-body parse errors quote what the client sent (phone, OTP)
 *
 * Use {@link #scrubbed(Throwable)} where the stack trace is wanted:
 *   log.warn("Vision API call failed", LogSafe.scrubbed(e));
 * or {@link #describe(Throwable)} for a one-line reason.
 */
public final class LogSafe {

    private LogSafe() {}

    private static final int MAX_MESSAGE = 300;

    // Exception types whose messages carry payload data: log the type only
    private static final String[] PAYLOAD_TYPES = {
        "com.fasterxml.jackson.core.JsonProcessingException",
        "org.springframework.http.converter.HttpMessageNotReadableException",
        "org.springframework.dao.DataAccessException",
        "java.sql.SQLException",
        "java.lang.NumberFormatException",
        "java.time.format.DateTimeParseException",
    };

    private static final Pattern URL_KEY = Pattern.compile("([?&](?:key|api_key|apikey|token)=)[^&\"'\\s]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern BEARER = Pattern.compile("(Bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final Pattern EXPO_TOKEN = Pattern.compile("Expo(?:nent)?PushToken\\[[^\\]]*]");
    private static final Pattern GOOGLE_KEY = Pattern.compile("AIza[0-9A-Za-z_-]{20,}");
    private static final Pattern ANTHROPIC_KEY = Pattern.compile("sk-ant-[0-9A-Za-z_-]{10,}");
    private static final Pattern PHONE = Pattern.compile("\\+?\\d{6,15}(\\d{4})");

    /** "ExceptionType: redacted message" — or just the type when the message carries payload. */
    public static String describe(Throwable t) {
        if (t == null) return "null";
        String type = t.getClass().getName();
        if (isPayloadType(t) || t.getMessage() == null) return type;
        String message = redact(t.getMessage());
        if (message.length() > MAX_MESSAGE) message = message.substring(0, MAX_MESSAGE) + "…";
        return type + ": " + message;
    }

    /**
     * A copy of the exception (and its cause chain) carrying only describe()'d messages but
     * the ORIGINAL stack traces — so logs keep the "where" without the payload.
     */
    public static Throwable scrubbed(Throwable t) {
        return scrub(t, 0);
    }

    /** Last 4 digits of a phone number, e.g. "****4567". */
    public static String last4(String phone) {
        if (phone == null || phone.length() < 4) return "****";
        return "****" + phone.substring(phone.length() - 4);
    }

    static String redact(String s) {
        String out = URL_KEY.matcher(s).replaceAll("$1***");
        out = BEARER.matcher(out).replaceAll("$1***");
        out = JWT.matcher(out).replaceAll("***jwt***");
        out = EXPO_TOKEN.matcher(out).replaceAll("ExponentPushToken[***]");
        out = GOOGLE_KEY.matcher(out).replaceAll("***key***");
        out = ANTHROPIC_KEY.matcher(out).replaceAll("***key***");
        out = PHONE.matcher(out).replaceAll("****$1");
        return out;
    }

    private static boolean isPayloadType(Throwable t) {
        for (Class<?> c = t.getClass(); c != null; c = c.getSuperclass()) {
            for (String name : PAYLOAD_TYPES) {
                if (c.getName().equals(name)) return true;
            }
        }
        return false;
    }

    private static Throwable scrub(Throwable t, int depth) {
        if (t == null || depth > 8) return null;
        ScrubbedException copy = new ScrubbedException(describe(t), scrub(t.getCause(), depth + 1));
        copy.setStackTrace(t.getStackTrace());
        return copy;
    }

    /** Carrier for a scrubbed message + the original stack trace. */
    static final class ScrubbedException extends RuntimeException {
        ScrubbedException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
