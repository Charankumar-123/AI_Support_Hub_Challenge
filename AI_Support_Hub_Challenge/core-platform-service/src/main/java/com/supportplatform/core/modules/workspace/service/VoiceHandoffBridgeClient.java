package com.supportplatform.core.modules.workspace.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Inter-service bridge notifying voice-streaming-service when a human agent
 * takes over a live voice conversation, sends a live spoken message, transfers,
 * or releases control back to AI.
 */
@Slf4j
@Service
public class VoiceHandoffBridgeClient {

    private final ObjectMapper objectMapper;
    private final String voiceBaseUrl;
    private final String gatewaySharedSecret;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;
    private final AtomicInteger rrCounter = new AtomicInteger(0);
    private volatile HttpClient httpClient;

    @Autowired
    public VoiceHandoffBridgeClient(
            ObjectMapper objectMapper,
            @Value("${platform.interservice.voice-base-url:http://localhost:8084}") String voiceBaseUrl,
            @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}") String gatewaySharedSecret,
            ObjectProvider<DiscoveryClient> discoveryClientProvider) {
        this.objectMapper = objectMapper;
        this.voiceBaseUrl = voiceBaseUrl.endsWith("/") ? voiceBaseUrl.substring(0, voiceBaseUrl.length() - 1) : voiceBaseUrl;
        this.gatewaySharedSecret = gatewaySharedSecret;
        this.discoveryClientProvider = discoveryClientProvider;
    }

    public void notifyOwnershipChange(
            UUID conversationId,
            String ownershipState,
            String agentName,
            String systemNoticeText) {
        if (conversationId == null) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ownershipState", ownershipState);
        body.put("agentName", agentName);
        body.put("systemNoticeText", systemNoticeText);
        postAsync("/api/v1/voice/internal/sessions/" + conversationId + "/ownership", body);
    }

    public void sendAgentSpokenReply(
            UUID conversationId,
            String agentName,
            String content,
            boolean speakAudio) {
        if (conversationId == null || content == null || content.isBlank()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("agentName", agentName != null ? agentName : "Support Specialist");
        body.put("content", content);
        body.put("speakAudio", speakAudio);
        postAsync("/api/v1/voice/internal/sessions/" + conversationId + "/agent-message", body);
    }

    private void postAsync(String path, Map<String, Object> payload) {
        CompletableFuture.runAsync(() -> {
            try {
                String json = objectMapper.writeValueAsString(payload);
                String targetUrl = resolveVoiceBaseUrl() + path;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(targetUrl))
                        .timeout(Duration.ofSeconds(4))
                        .header("Content-Type", "application/json")
                        .header("X-Internal-Gateway-Secret", gatewaySharedSecret)
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build();
                HttpResponse<String> response = getHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() >= 400 && response.statusCode() != 404) {
                    log.warn("Voice handoff bridge {} returned HTTP {}", path, response.statusCode());
                }
            } catch (Exception ex) {
                log.debug("Voice handoff bridge {} unreachable (session may not be live audio): {}", path, ex.getMessage());
            }
        });
    }

    private String resolveVoiceBaseUrl() {
        DiscoveryClient dc = discoveryClientProvider != null ? discoveryClientProvider.getIfAvailable() : null;
        if (dc != null) {
            try {
                List<ServiceInstance> instances = dc.getInstances("voice-streaming-service");
                if (instances != null && !instances.isEmpty()) {
                    ServiceInstance inst = instances.get(Math.floorMod(rrCounter.getAndIncrement(), instances.size()));
                    return inst.getUri().toString().replaceAll("/$", "");
                }
            } catch (Exception ex) {
                log.debug("Eureka lookup for voice-streaming-service fell back to configured URL: {}", ex.getMessage());
            }
        }
        return voiceBaseUrl;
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
