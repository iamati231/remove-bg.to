package io.removebackground.api.config;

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
    public DataSource dataSource() throws IOException {
        Path dir = Path.of(storagePath);
        Files.createDirectories(dir);
        String url = "jdbc:sqlite:" + dir.toAbsolutePath() + "/apikeys.db";
        log.info("SQLite database: {}", url);
        return DataSourceBuilder.create()
                .url(url)
                .driverClassName("org.sqlite.JDBC")
                .build();
    }
}
