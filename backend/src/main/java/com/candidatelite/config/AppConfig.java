package com.candidatelite.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runtime configuration, loaded once at startup from a properties file that lives
 * outside the WAR and outside version control (it holds database credentials).
 *
 * <p>Lookup order: system property {@code candidatelite.config}, environment variable
 * {@code CANDIDATELITE_CONFIG}, then {@code ${catalina.base}/conf/candidatelite.properties}.
 */
public final class AppConfig {

    private static final Logger LOG = LoggerFactory.getLogger(AppConfig.class);

    private final Properties properties;
    private final Path source;

    private AppConfig(Properties properties, Path source) {
        this.properties = properties;
        this.source = source;
    }

    public static AppConfig load() {
        Path path = resolvePath();
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        } catch (IOException e) {
            LOG.error("Cannot read configuration file {}", path, e);
            throw new IllegalStateException("Cannot read configuration file " + path, e);
        }
        LOG.info("Configuration loaded from {}", path);
        return new AppConfig(props, path);
    }

    /** For tests. */
    public static AppConfig of(Properties properties) {
        return new AppConfig(properties, null);
    }

    private static Path resolvePath() {
        String explicit = System.getProperty("candidatelite.config");
        if (isBlank(explicit)) {
            explicit = System.getenv("CANDIDATELITE_CONFIG");
        }
        if (!isBlank(explicit)) {
            return Path.of(explicit);
        }
        String catalinaBase = System.getProperty("catalina.base");
        if (isBlank(catalinaBase)) {
            throw new IllegalStateException(
                    "No configuration: set -Dcandidatelite.config or CANDIDATELITE_CONFIG");
        }
        return Path.of(catalinaBase, "conf", "candidatelite.properties");
    }

    public String required(String key) {
        String value = properties.getProperty(key);
        if (isBlank(value)) {
            throw new IllegalStateException("Missing configuration key: " + key);
        }
        return value.trim();
    }

    public String get(String key, String defaultValue) {
        String value = properties.getProperty(key);
        return isBlank(value) ? defaultValue : value.trim();
    }

    public int getInt(String key, int defaultValue) {
        String value = properties.getProperty(key);
        return isBlank(value) ? defaultValue : Integer.parseInt(value.trim());
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String value = properties.getProperty(key);
        return isBlank(value) ? defaultValue : Boolean.parseBoolean(value.trim());
    }

    /**
     * Connection settings for a database server, selected by the reference stored in
     * {@code tenant_database_registry.connection_config_ref} (the registry never holds credentials).
     */
    public DbServerConfig dbServer(String ref) {
        if (ref == null || !ref.matches("[a-z0-9_]{1,50}")) {
            throw new IllegalArgumentException("Invalid connection config reference");
        }
        String prefix = "db.server." + ref + ".";
        return new DbServerConfig(
                required(prefix + "host"),
                getInt(prefix + "port", 5432),
                required(prefix + "username"),
                required(prefix + "password"));
    }

    public Path source() {
        return source;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
