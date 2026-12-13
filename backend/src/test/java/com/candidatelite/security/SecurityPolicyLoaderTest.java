package com.candidatelite.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.candidatelite.entity.Role;

class SecurityPolicyLoaderTest {

    private static SecurityPolicyRegistry load(String xml) throws Exception {
        return SecurityPolicyLoader.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void parsesRulesAndMatchesByMethodAndPath() throws Exception {
        SecurityPolicyRegistry r = load("""
                <security><endpoints>
                  <endpoint path="/api/health" method="GET" access="public"/>
                  <endpoint path="/api/items/{id}" method="delete" access="tenant" roles=" admin "/>
                </endpoints></security>
                """);
        EndpointRule rule = assertInstanceOf(SecurityPolicyRegistry.Match.Found.class,
                r.match("DELETE", "/api/items/7")).rule();
        assertEquals(AccessLevel.TENANT, rule.access());
        assertEquals(Set.of(Role.ADMIN), rule.roles(), "trimmed and case-insensitive");
        assertTrue(rule.allows(Role.ADMIN));
        assertTrue(!rule.allows(Role.RECRUITER));
    }

    @Test
    void unknownPathIsNotFoundAndWrongMethodIsNotAllowed() throws Exception {
        SecurityPolicyRegistry r = load("""
                <security><endpoints><endpoint path="/api/health" method="GET" access="public"/></endpoints></security>
                """);
        assertInstanceOf(SecurityPolicyRegistry.Match.NotFound.class, r.match("GET", "/api/other"));
        assertInstanceOf(SecurityPolicyRegistry.Match.MethodNotAllowed.class, r.match("POST", "/api/health"));
    }

    @Test
    void rolesWithoutTenantAccessAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> load("""
                <security><endpoints><endpoint path="/api/x" method="GET" access="authenticated" roles="ADMIN"/></endpoints></security>
                """));
    }

    @Test
    void duplicateRulesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> load("""
                <security><endpoints>
                  <endpoint path="/api/x" method="GET" access="public"/>
                  <endpoint path="/api/x" method="GET" access="tenant"/>
                </endpoints></security>
                """));
    }

    @Test
    void unknownRoleOrAccessIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> load("""
                <security><endpoints><endpoint path="/api/x" method="GET" access="tenant" roles="OWNER"/></endpoints></security>
                """));
        assertThrows(IllegalArgumentException.class, () -> load("""
                <security><endpoints><endpoint path="/api/x" method="GET" access="everyone"/></endpoints></security>
                """));
    }

    @Test
    void doctypeIsRejectedToPreventXxe() {
        assertThrows(Exception.class, () -> load("""
                <?xml version="1.0"?>
                <!DOCTYPE security [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <security><endpoints><endpoint path="/api/x" method="GET" access="&xxe;"/></endpoints></security>
                """));
    }

    @Test
    void bundledSecurityXmlLoads() {
        SecurityPolicyRegistry r = SecurityPolicyLoader.loadFromClasspath("security.xml");
        assertEquals(AccessLevel.PUBLIC, r.find("POST", "/api/auth/login").orElseThrow().access());
        assertEquals(AccessLevel.AUTHENTICATED, r.find("GET", "/api/auth/me").orElseThrow().access());
        assertEquals(Set.of(Role.ADMIN), r.find("GET", "/api/audit-logs").orElseThrow().roles());
    }
}
