package com.dvicheck.backend.service;

import com.dvicheck.backend.model.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Who gets which features (Day 41).
 *
 * app.monetization.enabled=false (v1.0, free app): every feature is open to everyone, the
 * monthly scan cap applies to EVERYONE (paid/bonus users included), and nothing mentions Pro.
 * app.monetization.enabled=true: the original Days 31-38 behaviour (Pro unlocks features
 * and skips the scan cap).
 *
 * Feature gates call {@link #hasFullAccess(User)}. The PRO RULE itself (User.isProAt and its
 * three query copies) is unchanged — this only decides whether being Pro matters.
 */
@Component
public class AccessPolicy {

    private final boolean monetizationEnabled;

    public AccessPolicy(@Value("${app.monetization.enabled:true}") boolean monetizationEnabled) {
        this.monetizationEnabled = monetizationEnabled;
    }

    public boolean monetizationEnabled() {
        return monetizationEnabled;
    }

    /** True when the user may use every feature (all users while monetization is off). */
    public boolean hasFullAccess(User user) {
        return !monetizationEnabled || user.isPro();
    }

    /** Pro users skip the monthly scan cap only while monetization is on. */
    public boolean skipsScanCap(User user) {
        return monetizationEnabled && user.isPro();
    }
}
