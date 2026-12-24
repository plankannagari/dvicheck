package com.dvicheck.backend.service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Day 40: access and refresh tokens are not interchangeable. */
class JwtServiceTest {

    private static final String SECRET = "test-only-jwt-secret-0123456789-0123456789-0123456789";
    private final JwtService jwt = new JwtService(SECRET, 3_600_000L, 2_592_000_000L);
    private final UUID user = UUID.randomUUID();

    @Test
    void accessToken_authenticates_butIsNotARefreshToken() {
        String access = jwt.generateToken(user);
        assertThat(jwt.isValidAccessToken(access)).isTrue();
        assertThat(jwt.userIdFromRefreshToken(access)).isEmpty();
    }

    @Test
    void refreshToken_refreshes_butDoesNotAuthenticate() {
        String refresh = jwt.generateRefreshToken(user);
        assertThat(jwt.userIdFromRefreshToken(refresh)).contains(user);
        assertThat(jwt.isValidAccessToken(refresh)).isFalse();
    }

    @Test
    void legacyTokenWithoutTypClaim_isRejectedForBoth() {
        String legacy = Jwts.builder().subject(user.toString())
                .issuedAt(new Date()).expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
        assertThat(jwt.isValidAccessToken(legacy)).isFalse();
        assertThat(jwt.userIdFromRefreshToken(legacy)).isEmpty();
    }

    @Test
    void expiredRefreshToken_isRejected() {
        JwtService shortLived = new JwtService(SECRET, 3_600_000L, -1_000L);
        assertThat(shortLived.userIdFromRefreshToken(shortLived.generateRefreshToken(user))).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherKey_isRejected() {
        JwtService other = new JwtService("another-test-secret-0123456789-0123456789-0123", 3_600_000L, 2_592_000_000L);
        assertThat(jwt.isValidAccessToken(other.generateToken(user))).isFalse();
        assertThat(jwt.userIdFromRefreshToken(other.generateRefreshToken(user))).isEmpty();
    }

    @Test
    void garbageAndBlank_areRejected() {
        for (String t : new String[]{null, "", "   ", "not.a.jwt"}) {
            assertThat(jwt.isValidAccessToken(t)).isFalse();
            assertThat(jwt.userIdFromRefreshToken(t)).isEmpty();
        }
    }
}
