package com.supportplatform.integration.modules.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.integration.modules.studio.entity.IntegrationEntity;
import com.supportplatform.integration.modules.studio.entity.IntegrationMappingEntity;
import com.supportplatform.integration.modules.studio.repository.IntegrationMappingRepository;
import com.supportplatform.integration.modules.studio.repository.IntegrationRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Executes tenant-configured REST integration tool mappings against external client APIs
 * (such as the E-commerce /api/support/* endpoints) with Resilience4j fault tolerance and SSRF checks.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class RestToolExecutionService {

    private static final Set<String> BLOCKED_METADATA_HOSTS = Set.of(
            "169.254.169.254",
            "metadata.google.internal",
            "metadata.goog"
    );

    private final IntegrationRepository integrationRepository;
    private final IntegrationMappingRepository mappingRepository;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Value("${platform.support-widget.ecommerce-api-base-url:http://localhost:8090}")
    private String defaultEcommerceBaseUrl;

    @Value("${platform.support-widget.ecommerce-shared-secret:edesk-internal-support-hub-ecommerce-secret-2026}")
    private String ecommerceSharedSecret;

    private final CircuitBreaker restCircuitBreaker = CircuitBreaker.of("external-rest-tool", CircuitBreakerConfig.custom()
            .slidingWindowSize(10)
            .minimumNumberOfCalls(4)
            .failureRateThreshold(50.0f)
            .waitDurationInOpenState(Duration.ofSeconds(15))
            .permittedNumberOfCallsInHalfOpenState(2)
            .build());

    private final Retry restRetry = Retry.of("external-rest-tool", RetryConfig.custom()
            .maxAttempts(2)
            .waitDuration(Duration.ofMillis(200))
            .retryExceptions(IOException.class)
            .build());

    private volatile HttpClient httpClient;

    @Data
    @Builder
    public static class ExecuteRestToolRequest {
        private String toolName;
        private Map<String, String> pathParams;
        private Map<String, String> queryParams;
        private Map<String, Object> bodyParams;
        private String idempotencyKey;
        private String verifiedCustomerId;
        private String customerSupportToken;
    }

    @Data
    @Builder
    public static class ExecuteRestToolResult {
        private String status;
        private String toolName;
        private String endpointCalled;
        private int httpStatus;
        private int latencyMs;
        private String payloadJson;
        private String errorMessage;
    }

    public ExecuteRestToolResult executeConfiguredTool(ExecuteRestToolRequest req) {
        long start = System.currentTimeMillis();
        if (req == null || req.getToolName() == null || req.getToolName().isBlank()) {
            return ExecuteRestToolResult.builder()
                    .status("FAILED")
                    .errorMessage("toolName is required")
                    .build();
        }

        Optional<IntegrationMappingEntity> mappingOpt = mappingRepository
                .findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc(req.getToolName().trim());
        if (mappingOpt.isEmpty()) {
            return ExecuteRestToolResult.builder()
                    .status("FAILED")
                    .toolName(req.getToolName())
                    .errorMessage("No integration mapping configured for tool: " + req.getToolName())
                    .build();
        }

        IntegrationMappingEntity mapping = mappingOpt.get();
        IntegrationEntity integration = integrationRepository.findById(mapping.getIntegrationId()).orElse(null);
        String baseUrl = resolveSafeBaseUrl(integration != null ? integration.getBaseUrl() : null);
        if (baseUrl == null) {
            return ExecuteRestToolResult.builder()
                    .status("FAILED")
                    .toolName(mapping.getToolName())
                    .errorMessage("Invalid or missing baseUrl on integration")
                    .build();
        }

        String resolvedPath = resolvePathAndQuery(mapping.getEndpointOrAction(), req.getPathParams(), req.getQueryParams());
        String fullUrl = baseUrl + (resolvedPath.startsWith("/") ? resolvedPath : "/" + resolvedPath);
        String method = (mapping.getHttpMethod() != null && !mapping.getHttpMethod().isBlank())
                ? mapping.getHttpMethod().trim().toUpperCase(Locale.ROOT)
                : "GET";

        try {
            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(fullUrl))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/json")
                    .header("X-Support-Hub-Secret", ecommerceSharedSecret);

            if (req.getVerifiedCustomerId() != null && !req.getVerifiedCustomerId().isBlank()) {
                reqBuilder.header("X-Verified-Customer-Id", req.getVerifiedCustomerId().trim());
            }
            if (req.getCustomerSupportToken() != null && !req.getCustomerSupportToken().isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + req.getCustomerSupportToken().trim());
            }
            if (req.getIdempotencyKey() != null && !req.getIdempotencyKey().isBlank()) {
                reqBuilder.header("X-Idempotency-Key", req.getIdempotencyKey().trim());
            }

            if ("POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method)) {
                String jsonBody = (req.getBodyParams() != null && !req.getBodyParams().isEmpty())
                        ? objectMapper.writeValueAsString(req.getBodyParams())
                        : "{}";
                reqBuilder.header("Content-Type", "application/json");
                reqBuilder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
            } else {
                reqBuilder.GET();
            }

            HttpResponse<String> response = Retry.decorateCheckedSupplier(restRetry,
                    CircuitBreaker.decorateCheckedSupplier(restCircuitBreaker, () -> {
                        HttpResponse<String> r = getHttpClient().send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
                        if (r.statusCode() >= 500) {
                            throw new IOException("Client API returned HTTP " + r.statusCode());
                        }
                        return r;
                    })).get();

            int latency = (int) (System.currentTimeMillis() - start);
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                String cleanJson = unwrapDataPayload(response.body());
                return ExecuteRestToolResult.builder()
                        .status("SUCCEEDED")
                        .toolName(mapping.getToolName())
                        .endpointCalled(method + " " + resolvedPath)
                        .httpStatus(response.statusCode())
                        .latencyMs(latency)
                        .payloadJson(cleanJson)
                        .build();
            }

            String errMsg = extractErrorMessage(response.body(), response.statusCode());
            return ExecuteRestToolResult.builder()
                    .status("FAILED")
                    .toolName(mapping.getToolName())
                    .endpointCalled(method + " " + resolvedPath)
                    .httpStatus(response.statusCode())
                    .latencyMs(latency)
                    .payloadJson(response.body())
                    .errorMessage(errMsg)
                    .build();
        } catch (Throwable ex) {
            int latency = (int) (System.currentTimeMillis() - start);
            log.warn("REST tool execution failed for tool={}, url={}: {}", mapping.getToolName(), fullUrl, ex.getMessage());
            return ExecuteRestToolResult.builder()
                    .status("FAILED")
                    .toolName(mapping.getToolName())
                    .endpointCalled(method + " " + resolvedPath)
                    .httpStatus(503)
                    .latencyMs(latency)
                    .errorMessage(ex.getMessage())
                    .build();
        }
    }

    @Transactional
    public int seedDefaultEcommerceRestIntegration(String tenantSchema, String orgName) {
        String candidateBaseUrl = resolveSafeBaseUrl(defaultEcommerceBaseUrl);
        final String baseUrl = candidateBaseUrl != null ? candidateBaseUrl : "http://localhost:8090";

        List<IntegrationEntity> existing = integrationRepository.findAllByOrderByCreatedAtDesc();
        IntegrationEntity restIntegration = existing.stream()
                .filter(i -> "REST_OPENAPI".equalsIgnoreCase(i.getIntegrationType()))
                .findFirst()
                .orElseGet(() -> integrationRepository.save(IntegrationEntity.builder()
                        .id(UUID.randomUUID())
                        .name((orgName != null && !orgName.isBlank() ? orgName : "ModernStore") + " E-Commerce REST API")
                        .integrationType("REST_OPENAPI")
                        .authStrategy("SIGNED_SUPPORT_TOKEN")
                        .transportMode("REST_HTTP")
                        .sdkKeyId("rest_ecom_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10))
                        .healthStatus("ACTIVE")
                        .baseUrl(baseUrl)
                        .authHeaderName("X-Support-Hub-Secret")
                        .secretReference("env://SUPPORT_HUB_SHARED_SECRET")
                        .build()));

        if (restIntegration.getBaseUrl() == null || restIntegration.getBaseUrl().isBlank()) {
            restIntegration.setBaseUrl(baseUrl);
            restIntegration.setHealthStatus("ACTIVE");
            integrationRepository.save(restIntegration);
        }

        List<String[]> toolMappings = List.of(
                new String[]{"get_customer_profile", "GET", "/api/support/customers/me"},
                new String[]{"list_orders", "GET", "/api/support/orders"},
                new String[]{"get_order", "GET", "/api/support/orders/{orderId}"},
                new String[]{"get_order_tracking", "GET", "/api/support/orders/{orderId}/tracking"},
                new String[]{"check_refund_status", "GET", "/api/support/orders/{orderId}/refund"},
                new String[]{"get_product", "GET", "/api/support/products/{productId}"},
                new String[]{"search_products", "GET", "/api/support/products/search"},
                new String[]{"check_availability", "GET", "/api/support/products/{productId}/availability"},
                new String[]{"cancel_order", "POST", "/api/support/orders/{orderId}/cancel"},
                new String[]{"create_return", "POST", "/api/support/orders/{orderId}/return"},
                new String[]{"request_refund", "POST", "/api/support/orders/{orderId}/refund"},
                new String[]{"update_delivery_address", "PUT", "/api/support/orders/{orderId}/address"},
                new String[]{"resend_invoice", "POST", "/api/support/orders/{orderId}/invoice"},
                new String[]{"create_complaint", "POST", "/api/support/orders/{orderId}/complaints"},
                new String[]{"create_general_complaint", "POST", "/api/support/complaints"}
        );

        int inserted = 0;
        for (String[] spec : toolMappings) {
            if (mappingRepository.findFirstByToolNameIgnoreCaseOrderByCreatedAtDesc(spec[0]).isEmpty()) {
                mappingRepository.save(IntegrationMappingEntity.builder()
                        .id(UUID.randomUUID())
                        .integrationId(restIntegration.getId())
                        .toolName(spec[0])
                        .executionMode("REST_HTTP")
                        .authStrategy("SIGNED_SUPPORT_TOKEN")
                        .httpMethod(spec[1])
                        .endpointOrAction(spec[2])
                        .build());
                inserted++;
            }
        }
        return inserted;
    }

    public List<String> findExistingTenantSchemas() {
        return jdbcTemplate.queryForList(
                "SELECT schema_name FROM information_schema.schemata WHERE schema_name LIKE 'tenant_%'",
                String.class);
    }

    private String resolveSafeBaseUrl(String raw) {
        String candidate = (raw != null && !raw.isBlank()) ? raw.trim() : defaultEcommerceBaseUrl;
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(candidate);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
            if ((!"http".equals(scheme) && !"https".equals(scheme)) || host.isBlank() || BLOCKED_METADATA_HOSTS.contains(host)) {
                return null;
            }
            return candidate.endsWith("/") ? candidate.substring(0, candidate.length() - 1) : candidate;
        } catch (Exception ex) {
            return null;
        }
    }

    private String resolvePathAndQuery(
            String template,
            Map<String, String> pathParams,
            Map<String, String> queryParams) {
        String path = template != null ? template.trim() : "/";
        if (pathParams != null) {
            for (Map.Entry<String, String> entry : pathParams.entrySet()) {
                String key = "{" + entry.getKey() + "}";
                String val = URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", StandardCharsets.UTF_8);
                path = path.replace(key, val);
            }
        }
        if (queryParams != null && !queryParams.isEmpty()) {
            StringBuilder qs = new StringBuilder(path.contains("?") ? "&" : "?");
            boolean first = true;
            for (Map.Entry<String, String> entry : queryParams.entrySet()) {
                if (!first) qs.append("&");
                qs.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                  .append("=")
                  .append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", StandardCharsets.UTF_8));
                first = false;
            }
            path += qs.toString();
        }
        return path;
    }

    private String extractErrorMessage(String rawBody, int statusCode) {
        if (rawBody != null && !rawBody.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(rawBody);
                if (root.hasNonNull("message") && !root.get("message").asText().isBlank()) {
                    return root.get("message").asText();
                }
                if (root.hasNonNull("detail") && !root.get("detail").asText().isBlank()) {
                    return root.get("detail").asText();
                }
            } catch (Exception ignored) {}
        }
        return "Endpoint returned HTTP " + statusCode;
    }

    private String unwrapDataPayload(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return "{}";
        }
        try {
            JsonNode root = objectMapper.readTree(rawBody);
            if (root.has("data")) {
                return objectMapper.writeValueAsString(root.get("data"));
            }
            return rawBody;
        } catch (Exception ex) {
            return rawBody;
        }
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            this.httpClient = client;
        }
        return client;
    }
}
