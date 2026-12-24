package com.dvicheck.backend.service;

import com.dvicheck.backend.dto.AuthResponse;
import com.dvicheck.backend.exception.DvicheckException;
import com.dvicheck.backend.model.User;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Day 40: POST /api/auth/refresh. */
class AuthServiceRefreshTest {

    private final JwtService jwt = new JwtService(
            "test-only-jwt-secret-0123456789-0123456789-0123456789", 3_600_000L, 2_592_000_000L);
    private final UserService users = mock(UserService.class);
    private final AuthService auth = new AuthService(users, jwt, mock(SupabaseAuthClient.class));
    private final UUID id = UUID.randomUUID();

    @Test
    void validRefreshToken_returnsNewAccessAndRotatedRefresh() {
        User user = User.builder().id(id).phone("+15550001111").onboardingCompleted(true).build();
        when(users.findOptionalById(id)).thenReturn(Optional.of(user));

        AuthResponse res = auth.refresh(jwt.generateRefreshToken(id));

        assertThat(jwt.isValidAccessToken(res.accessToken())).isTrue();
        assertThat(jwt.userIdFromRefreshToken(res.refreshToken())).contains(id);
        assertThat(res.userId()).isEqualTo(id);
        assertThat(res.onboardingCompleted()).isTrue();
    }

    @Test
    void accessTokenUsedAsRefresh_is401() {
        // user exists, so only the token-type check can reject it
        when(users.findOptionalById(id)).thenReturn(Optional.of(
                User.builder().id(id).phone("+15550001111").onboardingCompleted(true).build()));
        assertUnauthorized(jwt.generateToken(id));
    }

    @Test
    void deletedUser_is401_not404() {
        when(users.findOptionalById(id)).thenReturn(Optional.empty());
        assertUnauthorized(jwt.generateRefreshToken(id));
    }

    @Test
    void garbage_is401() {
        assertUnauthorized("not.a.jwt");
    }

    private void assertUnauthorized(String token) {
        assertThatThrownBy(() -> auth.refresh(token))
                .isInstanceOf(DvicheckException.class)
                .extracting(e -> ((DvicheckException) e).getErrorCode())
                .isEqualTo("UNAUTHORIZED");
    }
}
