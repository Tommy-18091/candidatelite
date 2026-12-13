package com.candidatelite.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Builds HikariCP pools. Pools are created at startup or provisioning, never per request. */
public final class DataSourceFactory {

    private DataSourceFactory() {
    }

    public static HikariDataSource create(DbServerConfig server, String database, String poolName,
                                          int maxPoolSize, int minIdle) {
        return create(server, database, poolName, maxPoolSize, minIdle, null);
    }

    /**
     * @param schema the search_path every connection starts with and is reset to when it is
     *               returned to the pool (null = the database default, i.e. public)
     */
    public static HikariDataSource create(DbServerConfig server, String database, String poolName,
                                          int maxPoolSize, int minIdle, String schema) {
        HikariConfig cfg = new HikariConfig();
        cfg.setPoolName(poolName);
        // Explicit: Tomcat does not auto-register JDBC drivers packaged inside a webapp
        cfg.setDriverClassName("org.postgresql.Driver");
        cfg.setJdbcUrl(server.jdbcUrl(database));
        cfg.setUsername(server.username());
        cfg.setPassword(server.password());
        cfg.setMaximumPoolSize(maxPoolSize);
        cfg.setMinimumIdle(minIdle);
        cfg.setIdleTimeout(300_000);       // 5 min: idle tenant pools shrink to minIdle
        cfg.setConnectionTimeout(5_000);   // fail fast instead of hanging a request
        cfg.setMaxLifetime(1_800_000);
        cfg.setAutoCommit(false);          // Hibernate manages transactions
        if (schema != null) {
            cfg.setSchema(schema);
        }
        cfg.addDataSourceProperty("ApplicationName", "candidatelite");
        return new HikariDataSource(cfg);
    }
}
