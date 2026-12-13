package com.candidatelite.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class UserLockoutTest {

    @Test
    void locksAfterMaxConsecutiveFailuresAndUnlocksAfterExpiry() {
        User u = new User("bob", "bob@x.test", "Bob", "hash");
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        Instant until = now.plus(Duration.ofMinutes(15));
        for (int i = 0; i < 4; i++) {
            u.recordFailedLogin(5, until);
        }
        assertFalse(u.isTemporarilyLocked(now));
        u.recordFailedLogin(5, until);
        assertTrue(u.isTemporarilyLocked(now));
        assertEquals(0, u.getFailedLoginAttempts());
        assertFalse(u.isTemporarilyLocked(until.plusSeconds(1)));
    }

    @Test
    void successResetsCounters() {
        User u = new User("bob", "bob@x.test", "Bob", "hash");
        Instant now = Instant.now();
        u.recordFailedLogin(5, now.plusSeconds(60));
        u.recordSuccessfulLogin(now);
        assertEquals(0, u.getFailedLoginAttempts());
        assertEquals(now, u.getLastLoginAt());
    }
}
