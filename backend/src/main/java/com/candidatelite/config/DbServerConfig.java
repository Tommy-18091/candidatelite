package com.candidatelite.config;

/** Where and as whom to connect. {@link #toString()} never includes the password. */
public record DbServerConfig(String host, int port, String username, String password) {

    public String jdbcUrl(String database) {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }

    @Override
    public String toString() {
        return "DbServerConfig[host=" + host + ", port=" + port + ", username=" + username + "]";
    }
}
