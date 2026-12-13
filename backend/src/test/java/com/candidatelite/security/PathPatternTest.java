package com.candidatelite.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PathPatternTest {

    @Test
    void literalPathMatchesExactly() {
        PathPattern p = new PathPattern("/api/auth/login");
        assertTrue(p.matches("/api/auth/login"));
        assertFalse(p.matches("/api/auth/login/"));
        assertFalse(p.matches("/api/auth/loginx"));
        assertFalse(p.matches("/api/auth"));
    }

    @Test
    void variableMatchesExactlyOneSegment() {
        PathPattern p = new PathPattern("/api/candidates/{id}");
        assertTrue(p.matches("/api/candidates/42"));
        assertFalse(p.matches("/api/candidates"));
        assertFalse(p.matches("/api/candidates/42/notes"));
    }

    @Test
    void regexCharactersInLiteralsAreNotSpecial() {
        PathPattern p = new PathPattern("/api/a.b");
        assertTrue(p.matches("/api/a.b"));
        assertFalse(p.matches("/api/aXb"));
    }

    @Test
    void rejectsMalformedPatterns() {
        assertThrows(IllegalArgumentException.class, () -> new PathPattern("api/no-leading-slash"));
        assertThrows(IllegalArgumentException.class, () -> new PathPattern("/api/*"));
        assertThrows(IllegalArgumentException.class, () -> new PathPattern(null));
    }
}
