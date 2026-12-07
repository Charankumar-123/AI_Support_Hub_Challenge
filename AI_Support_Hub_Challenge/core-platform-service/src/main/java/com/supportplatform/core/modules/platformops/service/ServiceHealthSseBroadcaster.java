package com.supportplatform.core.modules.platformops.service;

import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.ServiceHealthItemDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Real-time Server-Sent Events (SSE) broadcaster for Platform Microservice Health.
 * - Zero idle overhead: probes run only when at least one Platform Admin is subscribed.
 * - Broadcasts immediately whenever any service flips UP <-> DOWN or instance count changes.
 * - Emits lightweight keep-alive heartbeats every ~20s to keep HTTP proxies happy.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceHealthSseBroadcaster {

    private static final int MAX_SUBSCRIBERS = 100;
    private static final long HEARTBEAT_INTERVAL_MS = 20_000L;

    private final PlatformOpsService platformOpsService;
    private final CopyOnWriteArrayList<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    private volatile String lastSignature = "";
    private volatile List<ServiceHealthItemDto> lastSnapshot = List.of();
    private volatile long lastBroadcastAtMs = 0L;

    public SseEmitter subscribe() {
        while (emitters.size() >= MAX_SUBSCRIBERS) {
            SseEmitter oldest = emitters.remove(0);
            try {
                oldest.complete();
            } catch (Exception ignored) {
            }
        }

        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);

        Runnable cleanup = () -> emitters.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            List<ServiceHealthItemDto> snapshot = platformOpsService.probeLiveServiceHealth();
            lastSnapshot = snapshot;
            lastSignature = computeSignature(snapshot);
            lastBroadcastAtMs = System.currentTimeMillis();
            emitter.send(SseEmitter.event()
                    .name("health-update")
                    .data(buildPayload(snapshot), MediaType.APPLICATION_JSON));
        } catch (Exception ex) {
            cleanup.run();
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    @Scheduled(fixedDelay = 5000)
    public void pollAndBroadcast() {
        if (emitters.isEmpty()) {
            return;
        }
        try {
            List<ServiceHealthItemDto> current = platformOpsService.probeLiveServiceHealth();
            String signature = computeSignature(current);
            long now = System.currentTimeMillis();

            if (!signature.equals(lastSignature)) {
                lastSnapshot = current;
                lastSignature = signature;
                lastBroadcastAtMs = now;
                broadcastEvent("health-update", buildPayload(current));
            } else if (now - lastBroadcastAtMs >= HEARTBEAT_INTERVAL_MS) {
                lastBroadcastAtMs = now;
                broadcastEvent("heartbeat", Map.of("checkedAtUtc", Instant.now().toString()));
            }
        } catch (Exception ex) {
            log.debug("SSE service health poll skipped: {}", ex.getMessage());
        }
    }

    public int activeSubscriberCount() {
        return emitters.size();
    }

    private void broadcastEvent(String eventName, Object payload) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException ex) {
                emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private Map<String, Object> buildPayload(List<ServiceHealthItemDto> services) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("services", services);
        body.put("checkedAtUtc", Instant.now().toString());
        return body;
    }

    private String computeSignature(List<ServiceHealthItemDto> services) {
        return services.stream()
                .map(s -> s.getServiceId() + "|" + s.getStatus() + "|" + s.getInstanceCount()
                        + "|" + String.join(",", s.getEndpoints() != null ? s.getEndpoints() : List.of()))
                .collect(Collectors.joining(";"));
    }
}
