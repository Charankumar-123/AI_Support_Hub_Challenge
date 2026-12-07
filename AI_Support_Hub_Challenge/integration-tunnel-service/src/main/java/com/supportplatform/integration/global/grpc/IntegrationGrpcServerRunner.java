package com.supportplatform.integration.global.grpc;

import com.supportplatform.integration.modules.provisioning.interservice.server.TenantIntegrationProvisioningGrpcServiceImpl;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
@Slf4j
@RequiredArgsConstructor
public class IntegrationGrpcServerRunner {

    private final TenantIntegrationProvisioningGrpcServiceImpl provisioningGrpcService;
    private final GrpcServerTraceInterceptor traceInterceptor;

    @Value("${grpc.server.port:9083}")
    private int grpcPort;

    private Server grpcServer;

    @PostConstruct
    public void startGrpcServer() throws IOException {
        if (grpcPort <= 0) {
            return;
        }
        this.grpcServer = NettyServerBuilder.forPort(grpcPort)
                .addService(ServerInterceptors.intercept(provisioningGrpcService, traceInterceptor))
                .build()
                .start();
        log.info("Started integration-tunnel-service gRPC server on port={}", grpcPort);
    }

    @PreDestroy
    public void stopGrpcServer() {
        if (this.grpcServer != null) {
            this.grpcServer.shutdown();
        }
    }
}
