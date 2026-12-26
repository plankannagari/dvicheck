package com.dvicheck.backend.service;

import com.dvicheck.backend.exception.DvicheckException;
import com.dvicheck.backend.model.User;
import com.dvicheck.backend.repository.BillRepository;
import com.dvicheck.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Monthly scan cap (Day 32, reworked Day 41 for monetization on/off). */
@ExtendWith(MockitoExtension.class)
class SubscriptionServiceScanCapTest {

    @Mock UserRepository userRepository;
    @Mock BillRepository billRepository;

    private final UUID userId = UUID.randomUUID();

    private SubscriptionService service(boolean monetizationEnabled) {
        SubscriptionService s = new SubscriptionService(userRepository, billRepository, new AccessPolicy(monetizationEnabled));
        ReflectionTestUtils.setField(s, "freeScanLimit", 30);
        return s;
    }

    private User user(boolean paid) {
        return User.builder().id(userId)
            .subscriptionExpiresAt(paid ? Instant.now().plus(30, ChronoUnit.DAYS) : null)
            .build();
    }

    private void scansThisMonth(long n) {
        when(billRepository.countBillsCreatedSince(eq(userId), any(Instant.class))).thenReturn(n);
    }

    @Test
    void off_underTheCap_allowed() {
        scansThisMonth(29);
        assertDoesNotThrow(() -> service(false).assertCanScan(user(false)));
    }

    @Test
    void off_atTheCap_scanLimitReached_withResetDate_andNoMentionOfPro() {
        scansThisMonth(30);

        DvicheckException ex = assertThrows(DvicheckException.class,
            () -> service(false).assertCanScan(user(false)));

        assertThat(ex.getErrorCode()).isEqualTo("SCAN_LIMIT_REACHED");
        assertThat(ex.getMessage()).startsWith("You've used your 30 scans this month. They reset on ");
        assertThat(ex.getMessage()).doesNotContainIgnoringCase("pro").doesNotContainIgnoringCase("upgrade");
    }

    @Test
    void off_paidUser_isCappedToo() {
        scansThisMonth(30);

        DvicheckException ex = assertThrows(DvicheckException.class,
            () -> service(false).assertCanScan(user(true)));

        assertThat(ex.getErrorCode()).isEqualTo("SCAN_LIMIT_REACHED");
    }

    @Test
    void on_freeUserAtTheCap_proRequired() {
        scansThisMonth(30);

        DvicheckException ex = assertThrows(DvicheckException.class,
            () -> service(true).assertCanScan(user(false)));

        assertThat(ex.getErrorCode()).isEqualTo("PRO_REQUIRED");
    }

    @Test
    void on_paidUser_skipsTheCap_withoutCounting() {
        assertDoesNotThrow(() -> service(true).assertCanScan(user(true)));
        verifyNoInteractions(billRepository);
    }
}
