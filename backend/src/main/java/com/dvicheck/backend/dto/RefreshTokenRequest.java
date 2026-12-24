package com.dvicheck.backend.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/auth/refresh body (Day 40). */
public record RefreshTokenRequest(@NotBlank String refreshToken) {}
