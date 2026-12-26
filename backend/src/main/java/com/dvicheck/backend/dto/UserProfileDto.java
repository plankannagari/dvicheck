package com.dvicheck.backend.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record UserProfileDto(
        UUID id,
        String phone,
        Integer householdSize,
        String currency,
        Boolean notificationsEnabled,
        Instant createdAt,
        BigDecimal budgetAmount,
        Boolean onboardingCompleted,
        // Day 41: true = may use every feature (always true while monetization is off)
        Boolean isPro,
        // false = the app hides paywall/upgrade UI and does not start RevenueCat
        Boolean monetizationEnabled,
        // false = the app hides invite/referral UI (app.referral.enabled)
        Boolean referralsEnabled
) {}
