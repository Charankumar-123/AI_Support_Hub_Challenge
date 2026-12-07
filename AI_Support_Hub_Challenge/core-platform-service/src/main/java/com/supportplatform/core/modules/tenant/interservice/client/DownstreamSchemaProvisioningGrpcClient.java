package com.supportplatform.core.modules.tenant.interservice.client;

import com.supportplatform.core.global.grpc.GrpcClientTraceInterceptor;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.ProvisionTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaRequest;
import com.supportplatform.grpc.provisioning.RollbackTenantSchemaResponse;
import com.supportplatform.grpc.provisioning.TenantSchemaProvisioningGrpc;
import io.grpc.ManagedChannel;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Dynamic Eureka-Discovered Interservice gRPC Client in core-platform-service:
 * Resolves target host and 'grpc-port' metadata dynamically from 0. discovery-service (Eureka)
 * for 'ai-rag-policy-service' and 'integration-tunnel-service' — zero hardcoded ports required.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class DownstreamSchemaProvisioningGrpcClient {

    private static final String AI_SERVICE_ID = "ai-rag-policy-service";
    private static final String INTEGRATION_SERVICE_ID = "integration-tunnel-service";

    private final DiscoveryClient discoveryClient;
    private final GrpcClientTraceInterceptor traceInterceptor;

    @Value("${platform.interservice.ai-grpc.fallback-host:localhost}")
    private String aiFallbackHost;

    @Value("${platform.interservice.ai-grpc.fallback-port:9082}")
    private int aiFallbackPort;

    @Value("${platform.interservice.integration-grpc.fallback-host:localhost}")
    private String integrationFallbackHost;

    @Value("${platform.interservice.integration-grpc.fallback-port:9083}")
    private int integrationFallbackPort;

    @Value("${platform.interservice.grpc-timeout-ms:5000}")
    private long timeoutMs;

    private final Map<String, ManagedChannel> channelCache = new ConcurrentHashMap<>();

    @PreDestroy
    public void shutdownChannels() {
        channelCache.values().forEach(ManagedChannel::shutdown);
        channelCache.clear();
    }

    public ProvisionTenantSchemaResponse provisionAiTenantSchema(ProvisionTenantSchemaRequest request) {
        return invokeProvisionWithRetry(AI_SERVICE_ID, aiFallbackHost, aiFallbackPort, request);
    }

    public ProvisionTenantSchemaResponse provisionIntegrationTenantSchema(ProvisionTenantSchemaRequest request) {
        return invokeProvisionWithRetry(INTEGRATION_SERVICE_ID, integrationFallbackHost, integrationFallbackPort, request);
    }

    public RollbackTenantSchemaResponse rollbackAiTenantSchema(RollbackTenantSchemaRequest request) {
        try {
            ManagedChannel channel = resolveDynamicGrpcChannel(AI_SERVICE_ID, aiFallbackHost, aiFallbackPort);
            var stub = TenantSchemaProvisioningGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS);
            return stub.rollbackTenantSchema(request);
        } catch (Exception e) {
            log.error("Compensating gRPC rollback failed on {} for schema={}", AI_SERVICE_ID, request.getTenantSchema(), e);
            return RollbackTenantSchemaResponse.builder()
                    .rolledBack(false)
                    .tenantSchema(request.getTenantSchema())
                    .serviceName(AI_SERVICE_ID)
                    .message(e.getMessage())
                    .build();
        }
    }

    public RollbackTenantSchemaResponse rollbackIntegrationTenantSchema(RollbackTenantSchemaRequest request) {
        try {
            ManagedChannel channel = resolveDynamicGrpcChannel(INTEGRATION_SERVICE_ID, integrationFallbackHost, integrationFallbackPort);
            var stub = TenantSchemaProvisioningGrpc.newBlockingStub(channel)
                    .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS);
            return stub.rollbackTenantSchema(request);
        } catch (Exception e) {
            log.error("Compensating gRPC rollback failed on {} for schema={}", INTEGRATION_SERVICE_ID, request.getTenantSchema(), e);
            return RollbackTenantSchemaResponse.builder()
                    .rolledBack(false)
                    .tenantSchema(request.getTenantSchema())
                    .serviceName(INTEGRATION_SERVICE_ID)
                    .message(e.getMessage())
                    .build();
        }
    }

    private ProvisionTenantSchemaResponse invokeProvisionWithRetry(
            String serviceId,
            String fallbackHost,
            int fallbackPort,
            ProvisionTenantSchemaRequest request) {
        Exception lastException = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                ManagedChannel channel = resolveDynamicGrpcChannel(serviceId, fallbackHost, fallbackPort);
                var stub = TenantSchemaProvisioningGrpc.newBlockingStub(channel)
                        .withDeadlineAfter(timeoutMs, TimeUnit.MILLISECONDS);
                ProvisionTenantSchemaResponse response = stub.provisionTenantSchema(request);
                if (!response.isSuccess()) {
                    throw new IllegalStateException(serviceId + " returned failure: " + response.getMessage());
                }
                return response;
            } catch (Exception e) {
                lastException = e;
                log.warn("gRPC ProvisionTenantSchema attempt {}/2 to {} failed for schema={}: {}",
                        attempt, serviceId, request.getTenantSchema(), e.getMessage());
            }
        }
        throw new IllegalStateException("Downstream gRPC provisioning failed on " + serviceId + ": "
                + (lastException != null ? lastException.getMessage() : "unknown error"), lastException);
    }

    /**
     * Queries 0. discovery-service (Eureka) for active instances of serviceId
     * and extracts the 'grpc-port' from instance metadata-map.
     */
    private ManagedChannel resolveDynamicGrpcChannel(String serviceId, String fallbackHost, int fallbackPort) {
        String targetHost = fallbackHost;
        int targetGrpcPort = fallbackPort;

        try {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceId);
            if (instances != null && !instances.isEmpty()) {
                ServiceInstance instance = instances.get(0);
                targetHost = instance.getHost();
                String grpcPortMeta = instance.getMetadata() != null ? instance.getMetadata().get("grpc-port") : null;
                if (grpcPortMeta != null && !grpcPortMeta.isBlank()) {
                    targetGrpcPort = Integer.parseInt(grpcPortMeta.trim());
                }
                log.info("Discovered gRPC endpoint via Eureka for service={}: {}:{}",
                        serviceId, targetHost, targetGrpcPort);
            } else {
                log.debug("Eureka registry returned 0 instances for {}, using fallback {}:{}",
                        serviceId, fallbackHost, fallbackPort);
            }
        } catch (Exception e) {
            log.warn("Eureka discovery lookup failed for {}, using fallback {}:{}",
                    serviceId, fallbackHost, fallbackPort);
        }

        String endpointKey = targetHost + ":" + targetGrpcPort;
        final String resolvedHost = targetHost;
        final int resolvedPort = targetGrpcPort;
        return channelCache.compute(endpointKey, (key, existing) -> {
            if (existing != null && !existing.isShutdown() && !existing.isTerminated()) {
                return existing;
            }
            return NettyChannelBuilder.forAddress(resolvedHost, resolvedPort)
                    .usePlaintext()
                    .intercept(traceInterceptor)
                    .build();
        });
    }
}
