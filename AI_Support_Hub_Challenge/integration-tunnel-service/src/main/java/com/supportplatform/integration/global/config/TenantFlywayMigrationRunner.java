package com.supportplatform.integration.global.config;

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
import java.util.regex.Pattern;

/**
 * Dual-Schema Migration Runner for integration_tunnel_db:
 * 1. Migrates 'public' schema (connector_cluster_nodes) from classpath:db/migration/public/*.sql
 * 2. Migrates all 'tenant_<key>' schemas from classpath:db/migration/tenants/*.sql
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class TenantFlywayMigrationRunner implements ApplicationRunner {

    private static final Pattern VALID_TENANT_SCHEMA = Pattern.compile("^tenant_[a-z][a-z0-9_]{2,30}$");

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
        validateTenantSchemaIdentifier(tenantSchema);
        return migrateSchema(tenantSchema, "classpath*:db/migration/tenants/V*.sql");
    }

    public void dropTenantSchemaOnRollback(String tenantSchema) {
        validateTenantSchemaIdentifier(tenantSchema);
        log.warn("Executing compensating rollback DROP SCHEMA IF EXISTS {} CASCADE in integration_tunnel_db", tenantSchema);
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + tenantSchema + "\" CASCADE");
    }

    public int migrateSchema(String schemaName, String locationPattern) {
        if (!"public".equals(schemaName)) {
            validateTenantSchemaIdentifier(schemaName);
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
            log.error("Failed to migrate schema={} in integration_tunnel_db", schemaName, e);
            throw new IllegalStateException("Schema migration failed for " + schemaName + ": " + e.getMessage(), e);
        }
    }

    private List<String> findExistingTenantSchemas() {
        return jdbcTemplate.queryForList(
                "SELECT schema_name FROM information_schema.schemata WHERE LOWER(schema_name) LIKE 'tenant_%'",
                String.class
        ).stream().map(String::toLowerCase).toList();
    }

    private void validateTenantSchemaIdentifier(String tenantSchema) {
        if (tenantSchema == null || !VALID_TENANT_SCHEMA.matcher(tenantSchema).matches()) {
            throw new IllegalArgumentException("Invalid or prohibited tenant schema identifier: " + tenantSchema);
        }
    }
}
