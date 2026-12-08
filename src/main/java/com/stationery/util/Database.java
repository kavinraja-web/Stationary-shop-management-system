package com.stationery.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Central JDBC connectivity manager for MySQL 8.4.
 * Reads credentials from environment variables first, then from config/db.properties.
 * No public credentials are hardcoded in Java source code.
 */
public final class Database {

    private static final String DEFAULT_CONFIG_PATH = "config/db.properties";
    private static final String DEFAULT_PARAMS = "useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    private Database() {}

    public record DbConfig(String host, String port, String database, String username, String password, String params,
                           String fullUrl, String source) {}

    public static DbConfig loadConfig() {
        Properties fileProps = loadFileProperties();

        String envUrl = trimToNull(System.getenv("DB_URL"));
        String host = firstNonBlank(System.getenv("DB_HOST"), fileProps.getProperty("db.host"), "localhost");
        String port = firstNonBlank(System.getenv("DB_PORT"), fileProps.getProperty("db.port"), "3306");
        String dbName = firstNonBlank(System.getenv("DB_NAME"), fileProps.getProperty("db.name"), "stationery_shop");
        String user = firstNonBlank(System.getenv("DB_USER"), fileProps.getProperty("db.user"), "");
        String pass = firstNonNull(System.getenv("DB_PASSWORD"), fileProps.getProperty("db.password"), "");
        String params = firstNonBlank(System.getenv("DB_PARAMS"), fileProps.getProperty("db.params"), DEFAULT_PARAMS);

        String url = envUrl != null
                ? envUrl
                : String.format("jdbc:mysql://%s:%s/%s?%s", host, port, dbName, params);

        String source = envUrl != null || trimToNull(System.getenv("DB_USER")) != null
                ? "Environment Variables"
                : (Files.exists(getConfigFilePath()) ? getConfigFilePath().toString() : "Not Configured");

        return new DbConfig(host, port, dbName, user, pass, params, url, source);
    }

    /**
     * Opens a new JDBC connection using configured environment variables or config/db.properties.
     */
    public static Connection getConnection() throws SQLException {
        DbConfig cfg = loadConfig();
        if (cfg.username().isBlank()) {
            throw new SQLException(
                    "Database credentials are not configured. Set DB_USER/DB_PASSWORD environment variables "
                    + "or configure config/db.properties in Settings.");
        }
        return DriverManager.getConnection(cfg.fullUrl(), cfg.username(), cfg.password());
    }

    /**
     * Verifies whether MySQL is reachable with current settings.
     */
    public static boolean testConnection() throws SQLException {
        try (Connection conn = getConnection()) {
            return conn != null && conn.isValid(3);
        }
    }

    /**
     * Verifies a candidate configuration before saving it to config/db.properties.
     */
    public static boolean testConnection(String host, String port, String dbName, String user, String password)
            throws SQLException {
        String url = String.format("jdbc:mysql://%s:%s/%s?%s", host.trim(), port.trim(), dbName.trim(), DEFAULT_PARAMS);
        try (Connection conn = DriverManager.getConnection(url, user.trim(), password == null ? "" : password)) {
            return conn != null && conn.isValid(3);
        }
    }

    /**
     * Saves local database settings to config/db.properties (gitignored).
     */
    public static void saveProperties(String host, String port, String dbName, String user, String password)
            throws IOException {
        Path path = getConfigFilePath();
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        Properties props = new Properties();
        props.setProperty("db.host", host.trim());
        props.setProperty("db.port", port.trim());
        props.setProperty("db.name", dbName.trim());
        props.setProperty("db.user", user.trim());
        props.setProperty("db.password", password == null ? "" : password);
        props.setProperty("db.params", DEFAULT_PARAMS);

        try (OutputStream out = Files.newOutputStream(path)) {
            props.store(out, "Local MySQL Database Configuration (Do not commit credentials)");
        }
    }

    public static Path getConfigFilePath() {
        String custom = trimToNull(System.getProperty("app.db.config"));
        if (custom != null) {
            return Paths.get(custom);
        }
        return Paths.get(DEFAULT_CONFIG_PATH);
    }

    private static Properties loadFileProperties() {
        Properties props = new Properties();
        Path path = getConfigFilePath();
        if (Files.exists(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            } catch (IOException ignored) {
                // Handled gracefully when getConnection validates missing config
            }
        }
        return props;
    }

    private static String firstNonBlank(String a, String b, String fallback) {
        if (a != null && !a.isBlank()) return a.trim();
        if (b != null && !b.isBlank()) return b.trim();
        return fallback;
    }

    private static String firstNonNull(String a, String b, String fallback) {
        if (a != null) return a;
        if (b != null) return b;
        return fallback;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
