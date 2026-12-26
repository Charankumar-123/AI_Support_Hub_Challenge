package com.supportplatform.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-memory fixed-window edge API rate limiter protecting auth login brute-force,
 * public OTP/webhook abuse, and general burst traffic with HTTP 429 + Retry-After.
 */
@Component
@Slf4j
public class RateLimitGatewayFilter implements GlobalFilter, Ordered {

    private record WindowBucket(long windowEpochMinute, AtomicInteger count) {}

    private final Map<String, WindowBucket> buckets = new ConcurrentHashMap<>();

    @Value("${platform.security.rate-limit.enabled:true}")
    private boolean enabled;

    @Value("${platform.security.rate-limit.auth-per-minute:60}")
    private int authPerMinute;

    @Value("${platform.security.rate-limit.public-per-minute:180}")
    private int publicPerMinute;

    @Value("${platform.security.rate-limit.api-per-minute:600}")
    private int apiPerMinute;

    @Override
    public int getOrder() {
        return -150;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!enabled || exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        String path = exchange.getRequest().getURI().getPath();
        if (path.startsWith("/actuator") || path.startsWith("/ws")) {
            return chain.filter(exchange);
        }

        String clientIp = resolveClientIp(exchange);
        String bucketGroup;
        int limit;
        if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/platform/login")) {
            bucketGroup = "AUTH";
            limit = authPerMinute;
        } else if (path.startsWith("/api/v1/public/")) {
            bucketGroup = "PUBLIC";
            limit = publicPerMinute;
        } else {
            bucketGroup = "API";
            limit = apiPerMinute;
        }

        long currentMinute = System.currentTimeMillis() / 60_000L;
        String key = bucketGroup + ":" + clientIp;
        WindowBucket bucket = buckets.compute(key, (k, existing) -> {
            if (existing == null || existing.windowEpochMinute() != currentMinute) {
                return new WindowBucket(currentMinute, new AtomicInteger(1));
            }
            existing.count().incrementAndGet();
            return existing;
        });

        if (buckets.size() > 10_000) {
            buckets.entrySet().removeIf(e -> e.getValue().windowEpochMinute() < currentMinute - 2);
        }

        int current = bucket.count().get();
        if (current > limit) {
            log.warn("Rate limit exceeded: group={}, clientIp={}, count={}, limit={}",
                    bucketGroup, clientIp, current, limit);
            exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
            exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
            exchange.getResponse().getHeaders().set("Retry-After", "60");
            String body = "{\"status\":\"ERROR\",\"success\":false,\"message\":\"Rate limit exceeded. Please retry shortly.\",\"httpStatus\":429,\"data\":null}";
            DataBuffer buf = exchange.getResponse().bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
            return exchange.getResponse().writeWith(Mono.just(buf));
        }

        return chain.filter(exchange);
    }

    private String resolveClientIp(ServerWebExchange exchange) {
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        var remote = exchange.getRequest().getRemoteAddress();
        return remote != null && remote.getAddress() != null
                ? remote.getAddress().getHostAddress()
                : "unknown";
    }
}
