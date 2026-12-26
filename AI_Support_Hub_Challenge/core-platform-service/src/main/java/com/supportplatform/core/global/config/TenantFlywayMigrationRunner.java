package com.supportplatform.core.global.config;

import com.supportplatform.core.global.util.TenantIdentifierValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * Dual-Schema Flyway Migration Runner for core_platform_db:
 * 1. Migrates Control Plane & Billing tables in 'public' schema (classpath:db/migration/public/V*.sql)
 * 2. Migrates Tenant Data Plane tables in 'tenant_<key>' schemas (classpath:db/migration/tenants/V*.sql)
 */
@Component
@org.springframework.core.annotation.Order(1)
@Slf4j
@RequiredArgsConstructor
public class TenantFlywayMigrationRunner implements ApplicationRunner {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        migrateSchema("public", "classpath*:db/migration/public/V*.sql");
        List<String> tenantSchemas = findExistingTenantSchemas();
        for (String tenantSchema : tenantSchemas) {
            migrateSchema(tenantSchema, "classpath*:db/migration/tenants/V*.sql");
        }
    }

    public int provisionAndMigrateTenantSchema(String tenantSchema) {
        TenantIdentifierValidator.assertValidTenantSchemaName(tenantSchema);
        return migrateSchema(tenantSchema, "classpath*:db/migration/tenants/V*.sql");
    }

    public void dropTenantSchemaOnRollback(String tenantSchema) {
        TenantIdentifierValidator.assertValidTenantSchemaName(tenantSchema);
        log.warn("Executing compensating rollback DROP SCHEMA IF EXISTS {} CASCADE in core_platform_db", tenantSchema);
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + tenantSchema + "\" CASCADE");
    }

    public int migrateSchema(String schemaName, String locationPattern) {
        if (!"public".equals(schemaName)) {
            TenantIdentifierValidator.assertValidTenantSchemaName(schemaName);
        }
        try (Connection conn = dataSource.getConnection()) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE SCHEMA IF NOT EXISTS \"" + schemaName + "\"");
                stmt.execute("SET search_path TO \"" + schemaName + "\"");
                stmt.execute("""
                    CREATE TABLE IF NOT EXISTS "%s".flyway_schema_history (
                        installed_rank INT NOT NULL PRIMARY KEY,
                        version VARCHAR(50) NOT NULL UNIQUE,
                        description VARCHAR(200) NOT NULL,
                        script VARCHAR(300) NOT NULL,
                        checksum VARCHAR(64) NOT NULL,
                        installed_on TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        execution_time INT NOT NULL,
                        success BOOLEAN NOT NULL
                    )
                    """.formatted(schemaName));
            }

            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources(locationPattern);
            Arrays.sort(resources, Comparator.comparingInt((Resource r) -> {
                String fn = r.getFilename();
                if (fn == null || !fn.startsWith("V") || !fn.contains("__")) return Integer.MAX_VALUE;
                try {
                    return Integer.parseInt(fn.substring(1, fn.indexOf("__")));
                } catch (NumberFormatException e) {
                    return Integer.MAX_VALUE;
                }
            }).thenComparing(r -> r.getFilename() != null ? r.getFilename() : ""));

            int appliedCount = 0;
            for (Resource resource : resources) {
                String filename = resource.getFilename();
                if (filename == null) {
                    continue;
                }
                String version = filename.split("__")[0].replace("V", "");
                String description = filename.contains("__")
                        ? filename.split("__")[1].replace(".sql", "").replace("_", " ")
                        : filename;

                Integer existing = jdbcTemplate.queryForObject(
                        "SELECT COUNT(1) FROM \"" + schemaName + "\".flyway_schema_history WHERE version = ?",
                        Integer.class, version);
                if (existing != null && existing > 0) {
                    continue;
                }

                long start = System.currentTimeMillis();
                byte[] bytes = resource.getContentAsByteArray();
                String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));

                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("SET search_path TO \"" + schemaName + "\"");
                }
                ScriptUtils.executeSqlScript(conn, resource);
                int durationMs = (int) (System.currentTimeMillis() - start);

                Integer nextRank = jdbcTemplate.queryForObject(
                        "SELECT COALESCE(MAX(installed_rank), 0) + 1 FROM \"" + schemaName + "\".flyway_schema_history",
                        Integer.class);
                jdbcTemplate.update(
                        "INSERT INTO \"" + schemaName + "\".flyway_schema_history " +
                                "(installed_rank, version, description, script, checksum, execution_time, success) " +
                                "VALUES (?, ?, ?, ?, ?, ?, true)",
                        nextRank != null ? nextRank : 1, version, description, filename, checksum, durationMs);
                appliedCount++;
                log.info("Applied migration script={} to schema={} in {}ms", filename, schemaName, durationMs);
            }
            return appliedCount;
        } catch (Exception e) {
            log.error("Failed to migrate schema={} in core_platform_db", schemaName, e);
            throw new IllegalStateException("Schema migration failed for " + schemaName + ": " + e.getMessage(), e);
        }
    }

    public List<String> findExistingTenantSchemas() {
        return jdbcTemplate.queryForList(
                "SELECT schema_name FROM information_schema.schemata WHERE LOWER(schema_name) LIKE 'tenant_%'",
                String.class
        ).stream().map(String::toLowerCase).toList();
    }
}
