package com.supportplatform.ai.modules.provisioning.interservice.server;

import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaResponse;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "grpc.server.port=-1")
class TenantAiProvisioningGrpcServiceTest {

    @Autowired
    private TenantAiProvisioningGrpcServiceImpl aiProvisioningService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldProvisionTenantAiSchemaSeedIndustryToolsAndRollbackCleanly() {
        String tenantSchema = "tenant_test_ai_ecom";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + tenantSchema + "\" CASCADE");
        AtomicReference<ProvisionTenantSchemaResponse> provisionResult = new AtomicReference<>();

        aiProvisioningService.provisionTenantSchema(
                ProvisionTenantSchemaRequest.builder()
                        .organizationId(UUID.randomUUID().toString())
                        .tenantKey("test_ai_ecom")
                        .tenantSchema(tenantSchema)
                        .organizationName("Test AI Ecom")
                        .industryType("ECOMMERCE")
                        .defaultTimezone("Asia/Kolkata")
                        .defaultLanguage("en")
                        .traceId("trace-ai-001")
                        .build(),
                new SimpleObserver<>(provisionResult)
        );

        assertThat(provisionResult.get()).isNotNull();
        assertThat(provisionResult.get().isSuccess()).isTrue();
        assertThat(provisionResult.get().getSeededRecords()).isGreaterThanOrEqualTo(6);

        Integer toolCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + tenantSchema + "\".organization_tools", Integer.class);
        assertThat(toolCount).isEqualTo(17);

        // Verify Compensating Rollback Drops the Tenant Schema
        AtomicReference<RollbackTenantSchemaResponse> rollbackResult = new AtomicReference<>();
        aiProvisioningService.rollbackTenantSchema(
                RollbackTenantSchemaRequest.builder()
                        .organizationId(UUID.randomUUID().toString())
                        .tenantKey("test_ai_ecom")
                        .tenantSchema(tenantSchema)
                        .reason("Test rollback")
                        .traceId("trace-ai-001")
                        .build(),
                new SimpleObserver<>(rollbackResult)
        );

        assertThat(rollbackResult.get().isRolledBack()).isTrue();
    }

    private record SimpleObserver<T>(AtomicReference<T> ref) implements StreamObserver<T> {
        @Override
        public void onNext(T value) {
            ref.set(value);
        }

        @Override
        public void onError(Throwable t) {
            throw new RuntimeException(t);
        }

        @Override
        public void onCompleted() {
        }
    }
}
