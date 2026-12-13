package com.candidatelite.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher(4); // low cost: fast tests

    @Test
    void hashesAreSaltedAndVerifiable() {
        String h1 = hasher.hash("Correct-Horse-1");
        String h2 = hasher.hash("Correct-Horse-1");
        assertNotEquals(h1, h2);
        assertTrue(h1.startsWith("$2a$04$"));
        assertTrue(hasher.verify("Correct-Horse-1", h1));
        assertFalse(hasher.verify("correct-horse-1", h1));
    }

    @Test
    void neverAcceptsOverlongOrMissingInput() {
        assertThrows(IllegalArgumentException.class, () -> hasher.hash("x".repeat(73)));
        assertFalse(hasher.verify("x".repeat(73), hasher.hash("x".repeat(72))));
        assertFalse(hasher.verify(null, hasher.hash("whatever1")));
        hasher.verifyAgainstDummy(null); // must not throw
    }
}
