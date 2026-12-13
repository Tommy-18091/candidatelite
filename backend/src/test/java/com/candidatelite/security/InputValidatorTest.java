package com.candidatelite.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.candidatelite.entity.Role;
import com.candidatelite.exception.ApiException;

class InputValidatorTest {

    @Test
    void collectsAllFieldErrorsIntoOne400() {
        InputValidator v = new InputValidator();
        v.username("username", "a");
        v.email("email", "not-an-email");
        v.newPassword("password", "short", null);
        ApiException e = assertThrows(ApiException.class, v::throwIfInvalid);
        assertEquals(400, e.status());
        assertEquals(3, e.fieldErrors().size());
    }

    @Test
    void normalisesValues() {
        InputValidator v = new InputValidator();
        assertEquals("alice@example.com", v.email("email", "  Alice@Example.COM "));
        assertEquals("bob", v.username("username", " bob "));
        assertEquals(Role.RECRUITER, v.enumValue("role", "recruiter", Role.class));
        v.throwIfInvalid();
    }

    @Test
    void passwordRules() {
        InputValidator v = new InputValidator();
        assertNull(v.newPassword("p1", "alice123", "ALICE123"));          // same as username
        assertNull(v.newPassword("p2", "é".repeat(40), null));             // 80 bytes > 72
        assertEquals("long-enough-1", v.newPassword("p3", "long-enough-1", "alice"));
    }

    @Test
    void rejectsControlCharactersAndBadUuid() {
        InputValidator v = new InputValidator();
        assertNull(v.text("name", "line\nbreak", 1, 100));
        assertNull(v.uuid("id", "not-a-uuid"));
        assertThrows(ApiException.class, v::throwIfInvalid);
    }

    @Test
    void candidateFieldsAreNormalised() {
        InputValidator v = new InputValidator();
        assertEquals(java.util.List.of("java", "spring boot", "c#"),
                v.skills("skills", java.util.List.of(" Java ", "JAVA", "Spring Boot", "", "c#")));
        assertEquals("+91 98765-43210", v.optionalPhone("phone", " +91 98765-43210 "));
        assertNull(v.optionalPhone("phone", "  "));
        assertNull(v.optionalText("location", "", 100));
        assertEquals("line one\nline two", v.optionalMultilineText("notes", "line one\nline two\n", 2000));
        assertEquals(Integer.valueOf(7), v.optionalIntRange("minExp", "7", 0, 60));
        assertEquals("O'Neil-Smith", v.personName("lastName", "O'Neil-Smith"));
        assertEquals(2, v.uuids("jobIds", java.util.List.of(
                "6f1c9c6e-1d43-4b8e-9b44-2a0e2f6c1a11", "6f1c9c6e-1d43-4b8e-9b44-2a0e2f6c1a11",
                "0b7e3a52-8f2d-4c55-9a1e-77d4e1f0c222")).size());
        v.throwIfInvalid(); // nothing above is an error
    }

    @Test
    void invalidCandidateFieldsAreReportedPerField() {
        InputValidator v = new InputValidator();
        v.skills("skills", java.util.List.of("ok", "<script>"));
        v.optionalPhone("phone", "call me");
        v.intRange("yearsOfExperience", 61, 0, 60);
        v.optionalIntRange("minExp", "two", 0, 60);
        v.personName("firstName", "R2-D2");
        v.uuids("jobIds", java.util.List.of("nope"));
        v.optionalMultilineText("notes", "bell\u0007", 2000);
        ApiException e = assertThrows(ApiException.class, v::throwIfInvalid);
        assertEquals(java.util.Set.of("skills", "phone", "yearsOfExperience", "minExp", "firstName", "jobIds", "notes"),
                e.fieldErrors().keySet());
    }
}
