package com.supportplatform.integration.global.grpc;

import com.supportplatform.grpc.trace.GrpcTraceMetadataConstants;
import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class GrpcServerTraceInterceptor implements ServerInterceptor {

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {
        String traceId = headers.get(GrpcTraceMetadataConstants.TRACE_ID_KEY);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "");
        }
        String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String tenantId = headers.get(GrpcTraceMetadataConstants.TENANT_ID_KEY);

        MDC.put("traceId", traceId);
        MDC.put("spanId", spanId);
        if (tenantId != null) {
            MDC.put("tenantId", tenantId);
        }
        return Contexts.interceptCall(Context.current(), call, headers, next);
    }
}
