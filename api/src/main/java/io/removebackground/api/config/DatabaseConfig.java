package io.removebackground.api.config;

import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Configures a SQLite DataSource.
 * Creates the storage directory before the DB file is opened.
 */
@Slf4j
@Configuration
public class DatabaseConfig {

    @Value("${app.storage.path:/tmp/rembg-storage}")
    private String storagePath;

    @Bean
    @Primary
    public DataSource dataSource() throws IOException, SQLException {
        Path dir = Path.of(storagePath);
        Files.createDirectories(dir);
        String url = "jdbc:sqlite:" + dir.toAbsolutePath() + "/apikeys.db";
        log.info("SQLite database: {}", url);
        HikariDataSource ds = DataSourceBuilder.create()
                .type(HikariDataSource.class)
                .url(url)
                .driverClassName("org.sqlite.JDBC")
                .build();
        // SQLite takes one writer at a time, so everything queues for this one connection. Keep
        // password hashing, mail and HTTP calls outside transactions, and never ask for a second
        // connection inside one.
        // shortcut: reads queue too; give them a pool of their own if requests start to wait.
        ds.setMaximumPoolSize(1);
        migrate(ds);
        return ds;
    }

    /**
     * Lightweight JDBC migrations that run before Hibernate initialises JPA.
     * Each migration is idempotent: it checks first and only alters if needed.
     */
    private void migrate(DataSource ds) throws SQLException {
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            addColumnIfMissing(stmt, "users", "admin",
                    "ALTER TABLE users ADD COLUMN admin INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(stmt, "users", "last_login_at",
                    "ALTER TABLE users ADD COLUMN last_login_at INTEGER");
            addColumnIfMissing(stmt, "users", "locked",
                    "ALTER TABLE users ADD COLUMN locked INTEGER NOT NULL DEFAULT 0");
            addColumnIfMissing(stmt, "users", "lock_reason",
                    "ALTER TABLE users ADD COLUMN lock_reason TEXT");
            addColumnIfMissing(stmt, "users", "deleted_at",
                    "ALTER TABLE users ADD COLUMN deleted_at INTEGER");
            addColumnIfMissing(stmt, "users", "subscription_cancel_at",
                    "ALTER TABLE users ADD COLUMN subscription_cancel_at INTEGER");
        } catch (SQLException e) {
            // Table doesn't exist yet — Hibernate will create it with the correct schema.
            log.debug("Migration skipped (table not yet created): {}", e.getMessage());
        }
    }

    private void addColumnIfMissing(Statement stmt, String table, String column, String alterSql)
            throws SQLException {
        try {
            stmt.execute("SELECT " + column + " FROM " + table + " LIMIT 0");
            // Column exists — nothing to do.
        } catch (SQLException e) {
            stmt.execute(alterSql);
            log.info("Schema migration applied: added column '{}' to '{}'", column, table);
        }
    }
}
