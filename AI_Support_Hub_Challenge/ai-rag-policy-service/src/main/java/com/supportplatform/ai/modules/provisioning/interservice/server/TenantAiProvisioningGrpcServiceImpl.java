package com.supportplatform.ai.modules.provisioning.interservice.server;

import com.supportplatform.ai.global.config.TenantFlywayMigrationRunner;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.TenantSchemaProvisioningGrpc;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Interservice gRPC Server in ai-rag-policy-service:
 * Handles Step B2 of TenantProvisioningSagaOrchestrator (Provisions tenant_<key> AI/RAG tables and seeds default AI Agent & Industry Tools).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantAiProvisioningGrpcServiceImpl extends TenantSchemaProvisioningGrpc.TenantSchemaProvisioningImplBase {

    private final TenantFlywayMigrationRunner migrationRunner;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void provisionTenantSchema(
            ProvisionTenantSchemaRequest request,
            StreamObserver<ProvisionTenantSchemaResponse> responseObserver) {
        String tenantSchema = request.getTenantSchema();
        log.info("Received gRPC ProvisionTenantSchema for tenantSchema={}, industry={}, traceId={}",
                tenantSchema, request.getIndustryType(), request.getTraceId());
        try {
            int appliedMigrations = migrationRunner.provisionAndMigrateTenantSchema(tenantSchema);
            int seededRecords = seedDefaultTenantAiResources(request);

            ProvisionTenantSchemaResponse response = ProvisionTenantSchemaResponse.builder()
                    .success(true)
                    .tenantSchema(tenantSchema)
                    .serviceName("ai-rag-policy-service")
                    .appliedMigrations(appliedMigrations)
                    .seededRecords(seededRecords)
                    .message("Provisioned AI Agent v1, RAG Knowledge schema, and Industry Tool bindings in " + tenantSchema)
                    .provisionedAtUtc(Instant.now().toString())
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Failed gRPC ProvisionTenantSchema in ai-rag-policy-service for schema={}", tenantSchema, e);
            ProvisionTenantSchemaResponse errorResponse = ProvisionTenantSchemaResponse.builder()
                    .success(false)
                    .tenantSchema(tenantSchema)
                    .serviceName("ai-rag-policy-service")
                    .message("AI schema provisioning failed: " + e.getMessage())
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
        log.warn("Received gRPC RollbackTenantSchema for tenantSchema={}, reason={}", tenantSchema, request.getReason());
        try {
            migrationRunner.dropTenantSchemaOnRollback(tenantSchema);
            RollbackTenantSchemaResponse response = RollbackTenantSchemaResponse.builder()
                    .rolledBack(true)
                    .tenantSchema(tenantSchema)
                    .serviceName("ai-rag-policy-service")
                    .message("Dropped schema " + tenantSchema + " in ai_knowledge_db")
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            log.error("Failed RollbackTenantSchema in ai-rag-policy-service for schema={}", tenantSchema, e);
            RollbackTenantSchemaResponse response = RollbackTenantSchemaResponse.builder()
                    .rolledBack(false)
                    .tenantSchema(tenantSchema)
                    .serviceName("ai-rag-policy-service")
                    .message("Rollback error: " + e.getMessage())
                    .build();
            responseObserver.onNext(response);
            responseObserver.onCompleted();
        }
    }

    private int seedDefaultTenantAiResources(ProvisionTenantSchemaRequest req) {
        String schema = req.getTenantSchema();
        Integer existingAgents = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + schema + "\".ai_agents", Integer.class);
        if (existingAgents != null && existingAgents > 0) {
            return 0;
        }

        UUID agentId = UUID.randomUUID();
        UUID configVersionId = UUID.randomUUID();
        String agentName = req.getOrganizationName() + " Universal AI Concierge";
        String industry = req.getIndustryType() != null ? req.getIndustryType().toUpperCase() : "ECOMMERCE";

        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".ai_agents " +
                        "(id, name, persona_tone, default_language, active_version_Number, is_active) " +
                        "VALUES (?, ?, 'PROFESSIONAL_EMPATHETIC', ?, 1, true)",
                agentId, agentName, req.getDefaultLanguage() != null ? req.getDefaultLanguage() : "en");

        jdbcTemplate.update(
                "INSERT INTO \"" + schema + "\".ai_config_versions " +
                        "(id, ai_agent_id, version_number, model_provider, model_name, confidence_threshold, max_clarification_turns, system_instructions) " +
                        "VALUES (?, ?, 1, 'MULTI_PROVIDER_ROUTER', 'gemini-2.5-pro / gpt-4o', 0.82, 2, ?)",
                configVersionId, agentId,
                "Grounded AI Support & Action Orchestrator for " + req.getOrganizationName() + " (" + industry + "). Never execute unverified mutations.");

        // Bind industry-relevant global tools into tenant's organization_tools using portable UUID generation
        var toolRows = jdbcTemplate.queryForList(
                "SELECT name, category, default_risk_level, requires_confirmation " +
                        "FROM public.tool_definitions WHERE category IN (?, 'GENERIC_SUPPORT')",
                industry);
        int toolsBound = 0;
        for (var row : toolRows) {
            jdbcTemplate.update(
                    "INSERT INTO \"" + schema + "\".organization_tools " +
                            "(id, tool_name, category, risk_level, requires_confirmation, is_enabled) VALUES (?, ?, ?, ?, ?, true)",
                    UUID.randomUUID(),
                    row.get("name"),
                    row.get("category"),
                    row.get("default_risk_level"),
                    row.get("requires_confirmation"));
            toolsBound++;
        }

        return 2 + toolsBound;
    }
}
