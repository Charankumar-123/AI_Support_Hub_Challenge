package com.supportplatform.grpc.trace;

import io.grpc.Metadata;

/**
 * Shared W3C Trace Context and Zero-Trust Identity Metadata Keys for gRPC Interceptors.
 */
public final class GrpcTraceMetadataConstants {

    public static final Metadata.Key<String> TRACE_ID_KEY =
            Metadata.Key.of("x-trace-id", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> SPAN_ID_KEY =
            Metadata.Key.of("x-span-id", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> TENANT_ID_KEY =
            Metadata.Key.of("x-tenant-id", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> USER_ID_KEY =
            Metadata.Key.of("x-user-id", Metadata.ASCII_STRING_MARSHALLER);

    private GrpcTraceMetadataConstants() {
    }
}
