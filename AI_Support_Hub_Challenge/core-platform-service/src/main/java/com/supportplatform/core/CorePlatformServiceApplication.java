package com.supportplatform.core;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

@SpringBootApplication
@EnableScheduling
@EnableAsync
@Slf4j
public class CorePlatformServiceApplication {

    static {
        ensurePostgresDatabaseExists("core_platform_db");
    }

    public static void main(String[] args) {
        SpringApplication.run(CorePlatformServiceApplication.class, args);
    }

    private static void ensurePostgresDatabaseExists(String dbName) {
        String host = System.getenv().getOrDefault("POSTGRES_HOST", "localhost");
        String port = System.getenv().getOrDefault("POSTGRES_PORT", "5432");
        String user = System.getenv().getOrDefault("POSTGRES_USER", "postgres");
        String password = System.getenv().getOrDefault("POSTGRES_PASSWORD", "root");
        String adminUrl = "jdbc:postgresql://" + host + ":" + port + "/postgres";

        try (Connection conn = DriverManager.getConnection(adminUrl, user, password);
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute("CREATE DATABASE " + dbName);
                        log.info("Created PostgreSQL database: {}", dbName);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Could not auto-verify database '{}' via {}: {}", dbName, adminUrl, e.getMessage());
        }
    }
}
