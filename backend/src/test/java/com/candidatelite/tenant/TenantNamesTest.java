package com.candidatelite.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class TenantNamesTest {

    @Test
    void schemaNameIsDbPlusOrganizationIdWithoutHyphens() {
        UUID id = UUID.fromString("32c3180d-aead-4871-ae18-a6adb1736fa1");
        assertEquals("db32c3180daead4871ae18a6adb1736fa1", TenantNames.schemaName(id));
        assertEquals(34, TenantNames.schemaName(id).length());
        assertEquals(TenantNames.schemaName(id), TenantNames.requireValidSchemaName(TenantNames.schemaName(id)));
    }

    @Test
    void differentOrganizationsNeverShareASchema() {
        assertNotEquals(TenantNames.schemaName(UUID.randomUUID()), TenantNames.schemaName(UUID.randomUUID()));
    }

    @Test
    void onlyValidSchemaNamesAreAccepted() {
        assertEquals("\"db32c3180daead4871ae18a6adb1736fa1\"", TenantNames.quoted("db32c3180daead4871ae18a6adb1736fa1"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.requireValidSchemaName("public"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.requireValidSchemaName("org_acme"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.requireValidSchemaName("db32C3180DAEAD4871AE18A6ADB1736FA1"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.requireValidSchemaName("db123"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.quoted("db\"; DROP SCHEMA public; --"));
        assertThrows(IllegalArgumentException.class, () -> TenantNames.schemaName(null));
    }
}
