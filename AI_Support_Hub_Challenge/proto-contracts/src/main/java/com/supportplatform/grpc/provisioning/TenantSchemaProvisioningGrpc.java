package com.supportplatform.grpc.provisioning;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.grpc.BindableService;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.MethodDescriptor;
import io.grpc.ServerServiceDefinition;
import io.grpc.stub.AbstractBlockingStub;
import io.grpc.stub.ClientCalls;
import io.grpc.stub.ServerCalls;
import io.grpc.stub.StreamObserver;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * gRPC HTTP/2 Descriptor and Stubs for TenantSchemaProvisioningService.
 */
public final class TenantSchemaProvisioningGrpc {

    public static final String SERVICE_NAME = "com.supportplatform.grpc.provisioning.TenantSchemaProvisioningService";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TenantSchemaProvisioningGrpc() {
    }

    public static final MethodDescriptor<ProvisionTenantSchemaRequest, ProvisionTenantSchemaResponse> PROVISION_TENANT_SCHEMA_METHOD =
            MethodDescriptor.<ProvisionTenantSchemaRequest, ProvisionTenantSchemaResponse>newBuilder()
                    .setType(MethodDescriptor.MethodType.UNARY)
                    .setFullMethodName(MethodDescriptor.generateFullMethodName(SERVICE_NAME, "ProvisionTenantSchema"))
                    .setRequestMarshaller(jsonMarshaller(ProvisionTenantSchemaRequest.class))
                    .setResponseMarshaller(jsonMarshaller(ProvisionTenantSchemaResponse.class))
                    .build();

    public static final MethodDescriptor<RollbackTenantSchemaRequest, RollbackTenantSchemaResponse> ROLLBACK_TENANT_SCHEMA_METHOD =
            MethodDescriptor.<RollbackTenantSchemaRequest, RollbackTenantSchemaResponse>newBuilder()
                    .setType(MethodDescriptor.MethodType.UNARY)
                    .setFullMethodName(MethodDescriptor.generateFullMethodName(SERVICE_NAME, "RollbackTenantSchema"))
                    .setRequestMarshaller(jsonMarshaller(RollbackTenantSchemaRequest.class))
                    .setResponseMarshaller(jsonMarshaller(RollbackTenantSchemaResponse.class))
                    .build();

    public static TenantSchemaProvisioningBlockingStub newBlockingStub(Channel channel) {
        return TenantSchemaProvisioningBlockingStub.newStub(TenantSchemaProvisioningBlockingStub::new, channel);
    }

    public abstract static class TenantSchemaProvisioningImplBase implements BindableService {

        public void provisionTenantSchema(
                ProvisionTenantSchemaRequest request,
                StreamObserver<ProvisionTenantSchemaResponse> responseObserver) {
            ServerCalls.asyncUnimplementedUnaryCall(PROVISION_TENANT_SCHEMA_METHOD, responseObserver);
        }

        public void rollbackTenantSchema(
                RollbackTenantSchemaRequest request,
                StreamObserver<RollbackTenantSchemaResponse> responseObserver) {
            ServerCalls.asyncUnimplementedUnaryCall(ROLLBACK_TENANT_SCHEMA_METHOD, responseObserver);
        }

        @Override
        public final ServerServiceDefinition bindService() {
            return ServerServiceDefinition.builder(SERVICE_NAME)
                    .addMethod(
                            PROVISION_TENANT_SCHEMA_METHOD,
                            ServerCalls.asyncUnaryCall(this::provisionTenantSchema))
                    .addMethod(
                            ROLLBACK_TENANT_SCHEMA_METHOD,
                            ServerCalls.asyncUnaryCall(this::rollbackTenantSchema))
                    .build();
        }
    }

    public static final class TenantSchemaProvisioningBlockingStub
            extends AbstractBlockingStub<TenantSchemaProvisioningBlockingStub> {

        private TenantSchemaProvisioningBlockingStub(Channel channel, CallOptions callOptions) {
            super(channel, callOptions);
        }

        @Override
        protected TenantSchemaProvisioningBlockingStub build(Channel channel, CallOptions callOptions) {
            return new TenantSchemaProvisioningBlockingStub(channel, callOptions);
        }

        public ProvisionTenantSchemaResponse provisionTenantSchema(ProvisionTenantSchemaRequest request) {
            return ClientCalls.blockingUnaryCall(
                    getChannel(), PROVISION_TENANT_SCHEMA_METHOD, getCallOptions(), request);
        }

        public RollbackTenantSchemaResponse rollbackTenantSchema(RollbackTenantSchemaRequest request) {
            return ClientCalls.blockingUnaryCall(
                    getChannel(), ROLLBACK_TENANT_SCHEMA_METHOD, getCallOptions(), request);
        }
    }

    private static <T> MethodDescriptor.Marshaller<T> jsonMarshaller(Class<T> clazz) {
        return new MethodDescriptor.Marshaller<>() {
            @Override
            public InputStream stream(T value) {
                try {
                    return new ByteArrayInputStream(MAPPER.writeValueAsBytes(value));
                } catch (IOException e) {
                    throw new IllegalArgumentException("Failed to serialize gRPC payload for " + clazz.getSimpleName(), e);
                }
            }

            @Override
            public T parse(InputStream stream) {
                try {
                    return MAPPER.readValue(stream, clazz);
                } catch (IOException e) {
                    throw new IllegalArgumentException("Failed to deserialize gRPC payload for " + clazz.getSimpleName(), e);
                }
            }
        };
    }
}
