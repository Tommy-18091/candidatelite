package com.candidatelite.tenant;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Tenant schema names: {@code "db" + organization id} without hyphens,
 * e.g. {@code db32c3180daead4871ae18a6adb1736fa1} (decision D-098).
 *
 * <p>The name depends only on the server-generated organization id, never on user input, so two
 * organizations may share a display name. Identifiers cannot be bound as SQL parameters, so every
 * schema name used in SQL must still pass {@link #requireValidSchemaName(String)}.
 */
public final class TenantNames {

    public static final String SCHEMA_PREFIX = "db";
    private static final Pattern SCHEMA_NAME = Pattern.compile("^db[0-9a-f]{32}$");

    private TenantNames() {
    }

    public static String schemaName(UUID organizationId) {
        if (organizationId == null) {
            throw new IllegalArgumentException("Organization id is required");
        }
        return SCHEMA_PREFIX + organizationId.toString().replace("-", "").toLowerCase(Locale.ROOT);
    }

    public static String requireValidSchemaName(String name) {
        if (name == null || !SCHEMA_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid tenant schema name");
        }
        return name;
    }

    /** Quoted identifier for SQL; only valid names (which cannot contain quotes) are accepted. */
    public static String quoted(String schemaName) {
        return '"' + requireValidSchemaName(schemaName) + '"';
    }
}
