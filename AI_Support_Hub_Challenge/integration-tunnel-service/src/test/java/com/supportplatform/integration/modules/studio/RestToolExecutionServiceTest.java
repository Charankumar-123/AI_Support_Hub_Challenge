package com.supportplatform.integration.modules.studio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.supportplatform.integration.modules.studio.RestToolExecutionService.ExecuteRestToolRequest;
import com.supportplatform.integration.modules.studio.entity.IntegrationEntity;
import com.supportplatform.integration.modules.studio.entity.IntegrationMappingEntity;
import com.supportplatform.integration.modules.studio.repository.IntegrationMappingRepository;
import com.supportplatform.integration.modules.studio.repository.IntegrationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestToolExecutionServiceTest {

    @Test
    void executesConfiguredEcommerceRestMappingAndBlocksMetadataSsrf() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/support/orders/1024/tracking", exchange -> {
            String secret = exchange.getRequestHeaders().getFirst("X-Support-Hub-Secret");
            String customerId = exchange.getRequestHeaders().getFirst("X-Verified-Customer-Id");
            if (!"hub-secret-test".equals(secret) || !"42".equals(customerId)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }
            byte[] body = "{\"status\":true,\"data\":{\"orderId\":1024,\"trackingStatus\":\"In Transit\",\"carrier\":\"FedEx\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            int port = server.getAddress().getPort();
            IntegrationRepository intRepo = mock(IntegrationRepository.class);
            IntegrationMappingRepository mapRepo = mock(IntegrationMappingRepository.class);
            JdbcTemplate jdbc = mock(JdbcTemplate.class);

            RestToolExecutionService svc = new RestToolExecutionService(intRepo, mapRepo, jdbc, new ObjectMapper());
            ReflectionTestUtils.setField(svc, "defaultEcommerceBaseUrl", "http://127.0.0.1:" + port);
            ReflectionTestUtils.setField(svc, "ecommerceSharedSecret", "hub-secret-test");

            UUID integrationId = UUID.randomUUID();
            when(intRepo.findById(integrationId)).thenReturn(Optional.of(IntegrationEntity.builder()
                    .id(integrationId)
                    .name("Storefront REST")
                    .integrationType("REST_OPENAPI")
                    .baseUrl("http://127.0.0.1:" + port)
                    .build()));
            when(mapRepo.findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc("get_order_tracking"))
                    .thenReturn(Optional.of(IntegrationMappingEntity.builder()
                            .id(UUID.randomUUID())
                            .integrationId(integrationId)
                            .toolName("get_order_tracking")
                            .httpMethod("GET")
                            .endpointOrAction("/api/support/orders/{orderId}/tracking")
                            .build()));

            var result = svc.executeConfiguredTool(ExecuteRestToolRequest.builder()
                    .toolName("get_order_tracking")
                    .pathParams(Map.of("orderId", "1024"))
                    .verifiedCustomerId("42")
                    .build());

            assertThat(result.getStatus()).isEqualTo("SUCCEEDED");
            assertThat(result.getPayloadJson()).contains("In Transit").contains("FedEx");

            // Verify SSRF block against cloud metadata endpoint
            UUID ssrfIntId = UUID.randomUUID();
            when(intRepo.findById(ssrfIntId)).thenReturn(Optional.of(IntegrationEntity.builder()
                    .id(ssrfIntId)
                    .baseUrl("http://169.254.169.254")
                    .build()));
            when(mapRepo.findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc("ssrf_test"))
                    .thenReturn(Optional.of(IntegrationMappingEntity.builder()
                            .id(UUID.randomUUID())
                            .integrationId(ssrfIntId)
                            .toolName("ssrf_test")
                            .httpMethod("GET")
                            .endpointOrAction("/latest/meta-data/")
                            .build()));

            var blocked = svc.executeConfiguredTool(ExecuteRestToolRequest.builder()
                    .toolName("ssrf_test")
                    .build());
            assertThat(blocked.getStatus()).isEqualTo("FAILED");
            assertThat(blocked.getErrorMessage()).contains("baseUrl");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void forwardsJsonBodyIdempotencyKeyAndExtractsConflictMessageForPostActions() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/support/orders/1024/cancel", exchange -> {
            String idem = exchange.getRequestHeaders().getFirst("X-Idempotency-Key");
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (!"POST".equals(exchange.getRequestMethod()) || !"idem-1024".equals(idem) || !body.contains("Mistake")) {
                byte[] err = "{\"message\":\"Invalid cancel payload\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(400, err.length);
                exchange.getResponseBody().write(err);
                exchange.close();
                return;
            }
            byte[] ok = "{\"status\":true,\"data\":{\"status\":\"CANCELLED\",\"refundStatus\":\"REFUND_INITIATED\"}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            exchange.close();
        });
        server.createContext("/api/support/orders/1025/cancel", exchange -> {
            byte[] err = "{\"message\":\"Order #ORD-1025 cannot be cancelled because it is SHIPPED.\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(409, err.length);
            exchange.getResponseBody().write(err);
            exchange.close();
        });
        server.start();

        try {
            int port = server.getAddress().getPort();
            IntegrationRepository intRepo = mock(IntegrationRepository.class);
            IntegrationMappingRepository mapRepo = mock(IntegrationMappingRepository.class);
            RestToolExecutionService svc = new RestToolExecutionService(
                    intRepo, mapRepo, mock(JdbcTemplate.class), new ObjectMapper());
            ReflectionTestUtils.setField(svc, "defaultEcommerceBaseUrl", "http://127.0.0.1:" + port);
            ReflectionTestUtils.setField(svc, "ecommerceSharedSecret", "hub-secret-test");

            UUID integrationId = UUID.randomUUID();
            when(intRepo.findById(integrationId)).thenReturn(Optional.of(IntegrationEntity.builder()
                    .id(integrationId)
                    .baseUrl("http://127.0.0.1:" + port)
                    .build()));
            when(mapRepo.findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc("cancel_order"))
                    .thenReturn(Optional.of(IntegrationMappingEntity.builder()
                            .id(UUID.randomUUID())
                            .integrationId(integrationId)
                            .toolName("cancel_order")
                            .httpMethod("POST")
                            .endpointOrAction("/api/support/orders/{orderId}/cancel")
                            .build()));

            var okRes = svc.executeConfiguredTool(ExecuteRestToolRequest.builder()
                    .toolName("cancel_order")
                    .pathParams(Map.of("orderId", "1024"))
                    .bodyParams(Map.of("reason", "Mistake"))
                    .idempotencyKey("idem-1024")
                    .verifiedCustomerId("42")
                    .build());
            assertThat(okRes.getStatus()).isEqualTo("SUCCEEDED");
            assertThat(okRes.getPayloadJson()).contains("REFUND_INITIATED");

            var conflictRes = svc.executeConfiguredTool(ExecuteRestToolRequest.builder()
                    .toolName("cancel_order")
                    .pathParams(Map.of("orderId", "1025"))
                    .verifiedCustomerId("42")
                    .build());
            assertThat(conflictRes.getStatus()).isEqualTo("FAILED");
            assertThat(conflictRes.getHttpStatus()).isEqualTo(409);
            assertThat(conflictRes.getErrorMessage()).contains("SHIPPED");
        } finally {
            server.stop(0);
        }
    }
}
