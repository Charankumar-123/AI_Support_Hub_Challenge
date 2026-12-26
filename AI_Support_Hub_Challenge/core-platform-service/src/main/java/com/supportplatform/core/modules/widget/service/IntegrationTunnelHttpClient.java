package com.supportplatform.core.modules.widget.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Inter-service client executing configured tenant REST tools through integration-tunnel-service
 * (with Resilience4j fault tolerance and direct fallback to configured E-commerce REST APIs).
 */
@Slf4j
@Component
public class IntegrationTunnelHttpClient {

    private record FallbackEndpointSpec(String method, String path) {}

    private static final Map<String, FallbackEndpointSpec> DEFAULT_ECOMMERCE_ENDPOINTS = Map.ofEntries(
            Map.entry("get_customer_profile", new FallbackEndpointSpec("GET", "/api/support/customers/me")),
            Map.entry("list_orders", new FallbackEndpointSpec("GET", "/api/support/orders")),
            Map.entry("get_order", new FallbackEndpointSpec("GET", "/api/support/orders/{orderId}")),
            Map.entry("get_order_tracking", new FallbackEndpointSpec("GET", "/api/support/orders/{orderId}/tracking")),
            Map.entry("check_refund_status", new FallbackEndpointSpec("GET", "/api/support/orders/{orderId}/refund")),
            Map.entry("get_product", new FallbackEndpointSpec("GET", "/api/support/products/{productId}")),
            Map.entry("search_products", new FallbackEndpointSpec("GET", "/api/support/products/search")),
            Map.entry("check_availability", new FallbackEndpointSpec("GET", "/api/support/products/{productId}/availability")),
            Map.entry("cancel_order", new FallbackEndpointSpec("POST", "/api/support/orders/{orderId}/cancel")),
            Map.entry("create_return", new FallbackEndpointSpec("POST", "/api/support/orders/{orderId}/return")),
            Map.entry("request_refund", new FallbackEndpointSpec("POST", "/api/support/orders/{orderId}/refund")),
            Map.entry("update_delivery_address", new FallbackEndpointSpec("PUT", "/api/support/orders/{orderId}/address")),
            Map.entry("resend_invoice", new FallbackEndpointSpec("POST", "/api/support/orders/{orderId}/invoice")),
            Map.entry("create_complaint", new FallbackEndpointSpec("POST", "/api/support/orders/{orderId}/complaints")),
            Map.entry("create_general_complaint", new FallbackEndpointSpec("POST", "/api/support/complaints"))
    );

    private final ObjectMapper objectMapper;
    private final String integrationBaseUrl;
    private final String internalGatewaySecret;
    private final String ecommerceApiBaseUrl;
    private final String ecommerceSharedSecret;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;
    private final AtomicInteger rrCounter = new AtomicInteger(0);
    private final CircuitBreaker tunnelCircuitBreaker;
    private final Retry tunnelRetry;
    private volatile HttpClient httpClient;

    @Autowired
    public IntegrationTunnelHttpClient(
            ObjectMapper objectMapper,
            @Value("${platform.interservice.integration-http-base-url:http://localhost:8083}") String integrationBaseUrl,
            @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}") String internalGatewaySecret,
            @Value("${platform.support-widget.ecommerce-api-base-url:http://localhost:8090}") String ecommerceApiBaseUrl,
            @Value("${platform.support-widget.ecommerce-shared-secret:edesk-internal-support-hub-ecommerce-secret-2026}") String ecommerceSharedSecret,
            ObjectProvider<DiscoveryClient> discoveryClientProvider) {
        this.objectMapper = objectMapper;
        this.integrationBaseUrl = trimTrailingSlash(integrationBaseUrl);
        this.internalGatewaySecret = internalGatewaySecret;
        this.ecommerceApiBaseUrl = trimTrailingSlash(ecommerceApiBaseUrl);
        this.ecommerceSharedSecret = ecommerceSharedSecret;
        this.discoveryClientProvider = discoveryClientProvider;
        this.tunnelCircuitBreaker = CircuitBreaker.of("integration-tunnel", CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(15))
                .permittedNumberOfCallsInHalfOpenState(2)
                .build());
        this.tunnelRetry = Retry.of("integration-tunnel", RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(200))
                .retryExceptions(IOException.class)
                .build());
    }

    @Data
    @Builder
    public static class RestToolResponse {
        private boolean succeeded;
        private String toolName;
        private String endpointCalled;
        private int httpStatus;
        private int latencyMs;
        private String payloadJson;
        private String errorMessage;
    }

    public RestToolResponse executeRestTool(
            String tenantSchema,
            String toolName,
            Map<String, String> pathParams,
            Map<String, String> queryParams,
            String verifiedCustomerId) {
        return executeRestTool(tenantSchema, toolName, pathParams, queryParams, Map.of(), null, verifiedCustomerId);
    }

    public RestToolResponse executeRestTool(
            String tenantSchema,
            String toolName,
            Map<String, String> pathParams,
            Map<String, String> queryParams,
            Map<String, Object> bodyParams,
            String idempotencyKey,
            String verifiedCustomerId) {
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("toolName", toolName);
            body.put("pathParams", pathParams != null ? pathParams : Map.of());
            body.put("queryParams", queryParams != null ? queryParams : Map.of());
            body.put("bodyParams", bodyParams != null ? bodyParams : Map.of());
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                body.put("idempotencyKey", idempotencyKey);
            }
            body.put("verifiedCustomerId", verifiedCustomerId);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(resolveTunnelBaseUrl() + "/api/v1/integrations/internal/execute"))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .header("X-Internal-Gateway-Secret", internalGatewaySecret)
                    .header("X-Tenant-Schema", tenantSchema)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> response = Retry.decorateCheckedSupplier(tunnelRetry,
                    CircuitBreaker.decorateCheckedSupplier(tunnelCircuitBreaker, () -> {
                        HttpResponse<String> r = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
                        if (r.statusCode() >= 500) {
                            throw new IOException("integration-tunnel-service returned HTTP " + r.statusCode());
                        }
                        return r;
                    })).get();

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode data = objectMapper.readTree(response.body()).path("data");
                String status = data.path("status").asText("FAILED");
                if ("SUCCEEDED".equalsIgnoreCase(status)) {
                    return RestToolResponse.builder()
                            .succeeded(true)
                            .toolName(data.path("toolName").asText(toolName))
                            .endpointCalled(data.path("endpointCalled").asText(""))
                            .httpStatus(data.path("httpStatus").asInt(200))
                            .latencyMs(data.path("latencyMs").asInt((int) (System.currentTimeMillis() - start)))
                            .payloadJson(data.path("payloadJson").asText("{}"))
                            .build();
                }
                int remoteStatus = data.path("httpStatus").asInt(400);
                String errMsg = data.path("errorMessage").asText("");
                if (remoteStatus >= 400 && remoteStatus < 500) {
                    return RestToolResponse.builder()
                            .succeeded(false)
                            .toolName(data.path("toolName").asText(toolName))
                            .endpointCalled(data.path("endpointCalled").asText(""))
                            .httpStatus(remoteStatus)
                            .latencyMs(data.path("latencyMs").asInt((int) (System.currentTimeMillis() - start)))
                            .payloadJson(data.path("payloadJson").asText("{}"))
                            .errorMessage(errMsg)
                            .build();
                }
                log.debug("integration-tunnel-service returned non-success for tool={}: {}", toolName, errMsg);
            }
        } catch (Throwable ex) {
            log.debug("integration-tunnel-service unavailable for tool={}, trying direct storefront API fallback: {}",
                    toolName, ex.getMessage());
        }

        return executeDirectEcommerceFallback(
                toolName, pathParams, queryParams, bodyParams, idempotencyKey, verifiedCustomerId, start);
    }

    private RestToolResponse executeDirectEcommerceFallback(
            String toolName,
            Map<String, String> pathParams,
            Map<String, String> queryParams,
            Map<String, Object> bodyParams,
            String idempotencyKey,
            String verifiedCustomerId,
            long startMs) {
        FallbackEndpointSpec spec = DEFAULT_ECOMMERCE_ENDPOINTS.get(toolName);
        if (spec == null || ecommerceApiBaseUrl.isBlank()) {
            return RestToolResponse.builder()
                    .succeeded(false)
                    .toolName(toolName)
                    .httpStatus(503)
                    .latencyMs((int) (System.currentTimeMillis() - startMs))
                    .errorMessage("Integration tunnel unavailable and no fallback path for " + toolName)
                    .build();
        }
        try {
            String path = spec.path();
            if (pathParams != null) {
                for (var e : pathParams.entrySet()) {
                    path = path.replace("{" + e.getKey() + "}",
                            URLEncoder.encode(e.getValue() != null ? e.getValue() : "", StandardCharsets.UTF_8));
                }
            }
            if (queryParams != null && !queryParams.isEmpty()) {
                StringBuilder qs = new StringBuilder(path.contains("?") ? "&" : "?");
                boolean first = true;
                for (var e : queryParams.entrySet()) {
                    if (!first) qs.append("&");
                    qs.append(URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8))
                      .append("=")
                      .append(URLEncoder.encode(e.getValue() != null ? e.getValue() : "", StandardCharsets.UTF_8));
                    first = false;
                }
                path += qs.toString();
            }

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(ecommerceApiBaseUrl + path))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/json")
                    .header("X-Support-Hub-Secret", ecommerceSharedSecret);
            if (verifiedCustomerId != null && !verifiedCustomerId.isBlank()) {
                builder.header("X-Verified-Customer-Id", verifiedCustomerId);
            }
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                builder.header("X-Idempotency-Key", idempotencyKey);
            }
            if ("POST".equals(spec.method()) || "PUT".equals(spec.method()) || "PATCH".equals(spec.method())) {
                String jsonBody = (bodyParams != null && !bodyParams.isEmpty())
                        ? objectMapper.writeValueAsString(bodyParams)
                        : "{}";
                builder.header("Content-Type", "application/json");
                builder.method(spec.method(), HttpRequest.BodyPublishers.ofString(jsonBody));
            } else {
                builder.GET();
            }

            HttpResponse<String> resp = getHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int latency = (int) (System.currentTimeMillis() - startMs);
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(resp.body());
                String payload = root.has("data") ? objectMapper.writeValueAsString(root.get("data")) : resp.body();
                return RestToolResponse.builder()
                        .succeeded(true)
                        .toolName(toolName)
                        .endpointCalled(spec.method() + " " + path)
                        .httpStatus(resp.statusCode())
                        .latencyMs(latency)
                        .payloadJson(payload)
                        .build();
            }
            String errMsg = extractErrorMessage(resp.body(), resp.statusCode());
            return RestToolResponse.builder()
                    .succeeded(false)
                    .toolName(toolName)
                    .endpointCalled(spec.method() + " " + path)
                    .httpStatus(resp.statusCode())
                    .latencyMs(latency)
                    .payloadJson(resp.body())
                    .errorMessage(errMsg)
                    .build();
        } catch (Exception ex) {
            return RestToolResponse.builder()
                    .succeeded(false)
                    .toolName(toolName)
                    .httpStatus(503)
                    .latencyMs((int) (System.currentTimeMillis() - startMs))
                    .errorMessage(ex.getMessage())
                    .build();
        }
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
        return "Storefront returned HTTP " + statusCode;
    }

    private String resolveTunnelBaseUrl() {
        DiscoveryClient dc = discoveryClientProvider != null ? discoveryClientProvider.getIfAvailable() : null;
        if (dc != null) {
            try {
                List<ServiceInstance> instances = dc.getInstances("integration-tunnel-service");
                if (instances != null && !instances.isEmpty()) {
                    ServiceInstance chosen = instances.get(Math.floorMod(rrCounter.getAndIncrement(), instances.size()));
                    return trimTrailingSlash(chosen.getUri().toString());
                }
            } catch (Exception ex) {
                log.debug("Eureka lookup for integration-tunnel-service fell back: {}", ex.getMessage());
            }
        }
        return integrationBaseUrl;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            this.httpClient = client;
        }
        return client;
    }

    private String trimTrailingSlash(String raw) {
        if (raw == null) return "";
        return raw.endsWith("/") ? raw.substring(0, raw.length() - 1) : raw;
    }
}
