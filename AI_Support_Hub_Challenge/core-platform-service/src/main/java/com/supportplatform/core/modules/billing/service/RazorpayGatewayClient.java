package com.supportplatform.core.modules.billing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-to-Server Razorpay Gateway Client.
 * Supports live/test Razorpay REST API calls (https://api.razorpay.com/v1) and
 * deterministic sandbox simulation when keyId starts with 'rzp_test_sim'.
 */
@Component
@Slf4j
@Getter
public class RazorpayGatewayClient {

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate = new RestTemplate();

    public RazorpayGatewayClient(
            @Value("${platform.razorpay.key-id:}") String keyId,
            @Value("${platform.razorpay.key-secret:}") String keySecret,
            @Value("${platform.razorpay.webhook-secret:}") String webhookSecret) {
        this.keyId = keyId != null ? keyId.trim() : "";
        this.keySecret = keySecret != null ? keySecret.trim() : "";
        this.webhookSecret = webhookSecret != null ? webhookSecret.trim() : "";
    }

    public boolean isSimulationMode() {
        return keyId == null || keyId.isBlank() || keyId.startsWith("rzp_test_sim");
    }

    public String createServerOrder(long amountPaise, String currency, String receipt, Map<String, String> notes) {
        if (isSimulationMode()) {
            String simOrderId = "order_sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
            log.info("Created Razorpay order in sandbox simulation mode: orderId={}, amountPaise={}", simOrderId, amountPaise);
            return simOrderId;
        }

        try {
            HttpHeaders headers = createBasicAuthHeaders();
            Map<String, Object> body = new HashMap<>();
            body.put("amount", amountPaise);
            body.put("currency", currency);
            body.put("receipt", receipt);
            body.put("notes", notes);

            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(
                    "https://api.razorpay.com/v1/orders",
                    HttpMethod.POST,
                    entity,
                    String.class
            );
            JsonNode root = objectMapper.readTree(response.getBody());
            return root.path("id").asText();
        } catch (Exception e) {
            log.error("Failed to create order on Razorpay API", e);
            throw new IllegalStateException("Unable to create payment order with Razorpay gateway.", e);
        }
    }

    /**
     * Server-to-Server Order Reconciliation Pull:
     * Queries Razorpay directly (GET /v1/orders/{orderId}/payments) using backend credentials
     * when webhook delivery is delayed, ensuring zero reliance on untrusted browser status claims.
     */
    public Optional<VerifiedRazorpayPayment> fetchCapturedPaymentFromRazorpayServer(String razorpayOrderId) {
        if (isSimulationMode()) {
            return Optional.empty();
        }
        try {
            HttpHeaders headers = createBasicAuthHeaders();
            HttpEntity<Void> entity = new HttpEntity<>(headers);
            ResponseEntity<String> response = restTemplate.exchange(
                    "https://api.razorpay.com/v1/orders/" + razorpayOrderId + "/payments",
                    HttpMethod.GET,
                    entity,
                    String.class
            );
            JsonNode items = objectMapper.readTree(response.getBody()).path("items");
            if (items.isArray()) {
                for (JsonNode item : items) {
                    String status = item.path("status").asText();
                    if ("captured".equalsIgnoreCase(status)) {
                        return Optional.of(new VerifiedRazorpayPayment(
                                item.path("id").asText(),
                                item.path("order_id").asText(),
                                item.path("amount").asLong(),
                                item.path("currency").asText(),
                                "captured"
                        ));
                    }
                }
            }
            return Optional.empty();
        } catch (Exception e) {
            log.warn("S2S Razorpay order payment pull failed for orderId={}: {}", razorpayOrderId, e.getMessage());
            return Optional.empty();
        }
    }

    private HttpHeaders createBasicAuthHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String credentials = keyId + ":" + keySecret;
        String encoded = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        headers.set(HttpHeaders.AUTHORIZATION, "Basic " + encoded);
        return headers;
    }

    public record VerifiedRazorpayPayment(
            String paymentId,
            String orderId,
            long amountPaise,
            String currency,
            String status
    ) {
    }
}
