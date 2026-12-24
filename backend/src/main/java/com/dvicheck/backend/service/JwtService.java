package com.dvicheck.backend.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Service
public class JwtService {

    // Day 39/40: every token says what it is. Only ACCESS tokens authenticate API calls
    // (JwtAuthFilter); only REFRESH tokens are accepted by POST /api/auth/refresh. Tokens
    // minted before this claim existed have no "typ" and are rejected by both.
    static final String TYPE_CLAIM = "typ";
    static final String ACCESS = "access";
    static final String REFRESH = "refresh";

    private final String secret;
    private final long expirationMs;
    private final long refreshExpirationMs;

    public JwtService(
            @Value("${dvicheck.jwt.secret}") String secret,
            @Value("${dvicheck.jwt.expiration-ms}") long expirationMs,
            @Value("${dvicheck.jwt.refresh-expiration-ms}") long refreshExpirationMs
    ) {
        this.secret = secret;
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generateToken(UUID userId) {
        return buildToken(userId, ACCESS, expirationMs);
    }

    public String generateRefreshToken(UUID userId) {
        return buildToken(userId, REFRESH, refreshExpirationMs);
    }

    /** Valid signature, not expired, and typ=access. Used by JwtAuthFilter. */
    public boolean isValidAccessToken(String token) {
        return hasType(token, ACCESS);
    }

    /** The user id from a valid, unexpired REFRESH token; empty for anything else. */
    public Optional<UUID> userIdFromRefreshToken(String token) {
        if (!hasType(token, REFRESH)) return Optional.empty();
        try {
            return Optional.of(extractUserId(token));
        } catch (IllegalArgumentException e) { // subject is not a UUID
            return Optional.empty();
        }
    }

    private boolean hasType(String token, String expected) {
        if (token == null || token.isBlank()) return false;
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return expected.equals(claims.get(TYPE_CLAIM, String.class));
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    public UUID extractUserId(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return UUID.fromString(claims.getSubject());
    }


    private String buildToken(UUID userId, String type, long ttlMs) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim(TYPE_CLAIM, type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusMillis(ttlMs)))
                .signWith(getSigningKey())
                .compact();
    }

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }
}
