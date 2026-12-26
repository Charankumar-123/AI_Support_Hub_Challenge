package com.supportplatform.integration.modules.provisioning.interservice.server;

import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.TenantSchemaProvisioningGrpc;
import com.supportplatform.integration.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.integration.global.multitenancy.TenantContextHolder;
import com.supportplatform.integration.modules.studio.RestToolExecutionService;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Interservice gRPC Server in integration-tunnel-service:
 * Handles Step B3 of TenantProvisioningSagaOrchestrator (Provisions tenant_<key> integrations, mappings, and connectors tables).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantIntegrationProvisioningGrpcServiceImpl
        extends TenantSchemaProvisioningGrpc.TenantSchemaProvisioningImplBase {

    private final TenantFlywayMigrationRunner migrationRunner;
    private final JdbcTemplate jdbcTemplate;
    private final RestToolExecutionService restToolExecutionService;

    @Override
    public void provisionTenantSchema(
            ProvisionTenantSchemaRequest request,
            StreamObserver<ProvisionTenantSchemaResponse> responseObserver) {
        String tenantSchema = request.getTenantSchema();
        log.info("Received gRPC ProvisionTenantSchema in integration-tunnel-service for tenantSchema={}, traceId={}",
                tenantSchema, request.getTraceId());
        try {
            int appliedMigrations = migrationRunner.provisionAndMigrateTenantSchema(tenantSchema);
            int seededRecords = seedDefaultSdkIntegration(request);
            if ("ECOMMERCE".equalsIgnoreCase(request.getIndustryType())) {
                try {
                    TenantContextHolder.setTenantSchema(tenantSchema);
                    seededRecords += restToolExecutionService.seedDefaultEcommerceRestIntegration(
                            tenantSchema, request.getOrganizationName());
                } finally {
                    TenantContextHolder.clear();
                }
            }

            ProvisionTenantSchemaResponse response = ProvisionTenantSchemaResponse.builder()
                    .success(true)
                    .tenantSchema(tenantSchema)
                    .serviceName("integration-tunnel-service")
                    .appliedMigrations(appliedMigrations)
                    .seededRecords(seededRecords)
                    .message("Provisioned Embedded SDK & Outbound mTLS Connector schema in " + tenantSchema)
                    .provisionedAtUtc(Instant.now().toString())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Failed gRPC ProvisionTenantSchema in integration-tunnel-service for schema={}", tenantSchema, e);
            ProvisionTenantSchemaResponse errorResponse = ProvisionTenantSchemaResponse.builder()
                    .success(false)
                    .tenantSchema(tenantSchema)
                    .serviceName("integration-tunnel-service")
                    .message("Integration schema provisioning failed: " + e.getMessage())
                    .provisionedAtUtc(Instant.now().toString())
                    .build();
            responseObserver.onNext(errorResponse);
            responseObserver.onCompleted();
        }
    }

    @Override
    public void rollbackTenantSchema(
            RollbackTenantSchemaRequest request,
            StreamObserver<RollbackTenantSchemaResponse> responseObserver) {
        String tenantSchema = request.getTenantSchema();
        log.warn("Received gRPC RollbackTenantSchema in integration-tunnel-service for tenantSchema={}, reason={}",
                tenantSchema, request.getReason());
        try {
            migrationRunner.dropTenantSchemaOnRollback(tenantSchema);
            RollbackTenantSchemaResponse response = RollbackTenantSchemaResponse.builder()
                    .rolledBack(true)
                    .tenantSchema(tenantSchema)
                    .serviceName("integration-tunnel-service")
                    .message("Dropped schema " + tenantSchema + " in integration_tunnel_db")
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Failed RollbackTenantSchema in integration-tunnel-service for schema={}", tenantSchema, e);
            RollbackTenantSchemaResponse response = RollbackTenantSchemaResponse.builder()
                    .rolledBack(false)
                    .tenantSchema(tenantSchema)
                    .serviceName("integration-tunnel-service")
                    .message("Rollback error: " + e.getMessage())
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }

    private int seedDefaultSdkIntegration(ProvisionTenantSchemaRequest req) {
        String schema = req.getTenantSchema();
        Integer existingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + schema + "\".integrations", Integer.class);
        if (existingCount != null && existingCount > 0) {
            return 0;
        }

        UUID integrationId = UUID.randomUUID();
        UUID connectorId = UUID.randomUUID();
        String sdkKeyId = "sdk_" + req.getTenantKey() + "_" + UUID.randomUUID().toString().substring(0, 8);

        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".integrations " +
                        "(id, name, integration_type, auth_strategy, transport_mode, sdk_key_id, health_status) " +
                        "VALUES (?, ?, 'EMBEDDED_SDK', 'SDK_HMAC_AND_SECURITY_BRIDGE', 'WEBHOOK_OR_OUTBOUND_TUNNEL', ?, 'READY_FOR_BOOT_SYNC')",
                integrationId,
                req.getOrganizationName() + " Primary Embedded Support SDK (@SupportAction)",
                sdkKeyId);

        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".connectors " +
                        "(id, integration_id, connector_name, transport_protocol, status, secret_reference) " +
                        "VALUES (?, ?, ?, 'MTLS_OUTBOUND_HTTP2', 'AWAITING_FIRST_HEARTBEAT', 'vault://secret/data/support-sdk#hmac_key')",
                connectorId,
                integrationId,
                req.getTenantKey() + "-primary-tunnel");

        return 2;
    }
}
