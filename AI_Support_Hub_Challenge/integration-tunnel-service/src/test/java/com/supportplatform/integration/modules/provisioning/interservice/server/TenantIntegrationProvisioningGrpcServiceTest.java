package com.supportplatform.integration.modules.provisioning.interservice.server;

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
class TenantIntegrationProvisioningGrpcServiceTest {

    @Autowired
    private TenantIntegrationProvisioningGrpcServiceImpl integrationProvisioningService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldProvisionTenantIntegrationSchemaSeedSdkBindingAndRollbackCleanly() {
        String tenantSchema = "tenant_test_int_hub";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS \"" + tenantSchema + "\" CASCADE");
        AtomicReference<ProvisionTenantSchemaResponse> provisionResult = new AtomicReference<>();

        integrationProvisioningService.provisionTenantSchema(
                ProvisionTenantSchemaRequest.builder()
                        .organizationId(UUID.randomUUID().toString())
                        .tenantKey("test_int_hub")
                        .tenantSchema(tenantSchema)
                        .organizationName("Test Integration Hub")
                        .industryType("ECOMMERCE")
                        .defaultTimezone("Asia/Kolkata")
                        .defaultLanguage("en")
                        .traceId("trace-int-001")
                        .build(),
                new SimpleObserver<>(provisionResult)
        );

        assertThat(provisionResult.get()).isNotNull();
        assertThat(provisionResult.get().isSuccess()).isTrue();
        assertThat(provisionResult.get().getSeededRecords()).isEqualTo(17);

        Integer intCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + tenantSchema + "\".integrations", Integer.class);
        assertThat(intCount).isEqualTo(2);

        // Verify Compensating Rollback Drops the Tenant Schema
        AtomicReference<RollbackTenantSchemaResponse> rollbackResult = new AtomicReference<>();
        integrationProvisioningService.rollbackTenantSchema(
                RollbackTenantSchemaRequest.builder()
                        .organizationId(UUID.randomUUID().toString())
                        .tenantKey("test_int_hub")
                        .tenantSchema(tenantSchema)
                        .reason("Test rollback")
                        .traceId("trace-int-001")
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
