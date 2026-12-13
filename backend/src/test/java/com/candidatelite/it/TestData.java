package com.candidatelite.it;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

/**
 * Unique test data, plus read-only access to the control plane for checking audit rows.
 * Test organizations are named "test_*" so scripts/cleanup-test-tenants.sh can find them
 * (and their db<id> schemas) and remove them.
 */
final class TestData {

    static final String PASSWORD = "Integration-Test-1";

    private TestData() {
    }

    static String suffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    static String orgName(String suffix, String label) {
        return "test_" + suffix + " " + label;
    }

    /** Actions recorded for a user, newest first (control-plane read, test verification only). */
    static List<String> auditActions(UUID userId) throws SQLException, IOException {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT action || ':' || outcome || ':' || coalesce(details->>'reason','') "
                             + "FROM audit_logs WHERE user_id = ? ORDER BY id DESC")) {
            ps.setObject(1, userId);
            List<String> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
            return out;
        }
    }

    static boolean schemaExists(String name) throws SQLException, IOException {
        try (Connection c = connect();
             PreparedStatement ps = c.prepareStatement("SELECT 1 FROM pg_namespace WHERE nspname = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    static Properties config() throws IOException {
        Properties p = new Properties();
        Path path = Path.of(System.getProperty("it.config",
                "../../apache-tomcat-10.1.63/conf/candidatelite.properties"));
        try (InputStream in = Files.newInputStream(path)) {
            p.load(in);
        }
        return p;
    }

    static String jdbcUrl(Properties p) {
        return "jdbc:postgresql://" + p.getProperty("db.server.default.host") + ":"
                + p.getProperty("db.server.default.port", "5432") + "/"
                + p.getProperty("app.database", "candidatelite");
    }

    private static Connection connect() throws SQLException, IOException {
        Properties p = config();
        String url = jdbcUrl(p);
        return DriverManager.getConnection(url, p.getProperty("db.server.default.username"),
                p.getProperty("db.server.default.password"));
    }
}
