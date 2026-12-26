package com.dvicheck.backend.service;

import com.dvicheck.backend.model.User;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class AccessPolicyTest {

    private static User paid() {
        return User.builder().subscriptionExpiresAt(Instant.now().plus(30, ChronoUnit.DAYS)).build();
    }

    private static User bonus() {
        return User.builder().referralProUntil(Instant.now().plus(30, ChronoUnit.DAYS)).build();
    }

    private static User free() {
        return User.builder().build();
    }

    @Test
    void monetizationOff_everyoneHasFullAccess_andNobodySkipsTheScanCap() {
        AccessPolicy off = new AccessPolicy(false);
        for (User u : new User[] {free(), paid(), bonus()}) {
            assertThat(off.hasFullAccess(u)).isTrue();
            assertThat(off.skipsScanCap(u)).isFalse();
        }
        assertThat(off.monetizationEnabled()).isFalse();
    }

    @Test
    void monetizationOn_onlyProHasFullAccess_andSkipsTheScanCap() {
        AccessPolicy on = new AccessPolicy(true);
        assertThat(on.hasFullAccess(free())).isFalse();
        assertThat(on.skipsScanCap(free())).isFalse();
        assertThat(on.hasFullAccess(paid())).isTrue();
        assertThat(on.skipsScanCap(paid())).isTrue();
        assertThat(on.hasFullAccess(bonus())).isTrue();
        assertThat(on.monetizationEnabled()).isTrue();
    }
}
