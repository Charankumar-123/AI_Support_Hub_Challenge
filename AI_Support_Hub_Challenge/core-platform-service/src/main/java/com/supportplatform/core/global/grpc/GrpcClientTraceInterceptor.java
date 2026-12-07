package com.supportplatform.core.global.grpc;

import com.supportplatform.grpc.trace.GrpcTraceMetadataConstants;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class GrpcClientTraceInterceptor implements ClientInterceptor {

    @Override
    public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(
            MethodDescriptor<ReqT, RespT> method,
            CallOptions callOptions,
            Channel next) {
        return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, callOptions)) {
            @Override
            public void start(Listener<RespT> responseListener, Metadata headers) {
                String traceId = MDC.get("traceId");
                if (traceId == null || traceId.isBlank()) {
                    traceId = UUID.randomUUID().toString().replace("-", "");
                }
                String spanId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
                String tenantId = MDC.get("tenantId");
                String userId = MDC.get("userId");

                headers.put(GrpcTraceMetadataConstants.TRACE_ID_KEY, traceId);
                headers.put(GrpcTraceMetadataConstants.SPAN_ID_KEY, spanId);
                if (tenantId != null) {
                    headers.put(GrpcTraceMetadataConstants.TENANT_ID_KEY, tenantId);
                }
                if (userId != null) {
                    headers.put(GrpcTraceMetadataConstants.USER_ID_KEY, userId);
                }
                super.start(responseListener, headers);
            }
        };
    }
}
