package com.supportplatform.core.modules.widget;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient.RestToolResponse;
import com.supportplatform.core.modules.widget.service.SupportWidgetAiService;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportWidgetAiServiceTest {

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
    }

    @Test
    void resolvesCustomerOrderAndTrackingAutomaticallyWhenCustomerAsksWhereIsMyOrder() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        ConversationToolCallRepository toolCallRepo = mock(ConversationToolCallRepository.class);
        ConversationOwnershipService ownershipSvc = mock(ConversationOwnershipService.class);
        IntegrationTunnelHttpClient tunnelClient = mock(IntegrationTunnelHttpClient.class);
        AiOrchestratorHttpClient aiClient = mock(AiOrchestratorHttpClient.class);
        SimpMessagingTemplate wsTemplate = mock(SimpMessagingTemplate.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);

        when(txTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
        doAnswer(inv -> {
            Consumer<TransactionStatus> cb = inv.getArgument(0);
            cb.accept(mock(TransactionStatus.class));
            return null;
        }).when(txTemplate).executeWithoutResult(any());

        SupportWidgetAiService aiService = new SupportWidgetAiService(
                convRepo, msgRepo, toolCallRepo, ownershipSvc,
                tunnelClient, aiClient, wsTemplate, txTemplate, new ObjectMapper());

        UUID convId = UUID.randomUUID();
        when(ownershipSvc.isAiResponseAllowed(convId)).thenReturn(true);
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationMessageEntity.builder().senderType("CUSTOMER").content("Where is my order?").build()
        ));
        when(convRepo.findById(convId)).thenReturn(Optional.of(ConversationEntity.builder().id(convId).build()));
        when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(toolCallRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        when(tunnelClient.executeRestTool("tenant_ecommerce_tenant", "list_orders", Map.of(), Map.of(), "42"))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("list_orders")
                        .payloadJson("[{\"orderId\":1024,\"status\":\"SHIPPED\",\"totalPrice\":2499.0}]")
                        .latencyMs(18)
                        .build());
        when(tunnelClient.executeRestTool("tenant_ecommerce_tenant", "get_order", Map.of("orderId", "1024"), Map.of(), "42"))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("get_order")
                        .payloadJson("{\"orderId\":1024,\"orderNumber\":\"ORD-1024\",\"status\":\"SHIPPED\",\"totalPrice\":2499.0,\"paymentStatus\":\"SUCCESS\",\"items\":[{\"productName\":\"Wireless Headphones\",\"quantity\":1}]}")
                        .latencyMs(22)
                        .build());
        when(tunnelClient.executeRestTool("tenant_ecommerce_tenant", "get_order_tracking", Map.of("orderId", "1024"), Map.of(), "42"))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("get_order_tracking")
                        .payloadJson("{\"orderId\":1024,\"orderNumber\":\"ORD-1024\",\"trackingStatus\":\"In Transit\",\"carrier\":\"FedEx\",\"trackingNumber\":\"TRK-1024\",\"estimatedDeliveryDate\":\"2026-12-20\"}")
                        .latencyMs(15)
                        .build());

        when(aiClient.orchestrateTurn(any(), any(), any(), any(), any(), eq(true), any(), any(), any()))
                .thenReturn(Optional.empty());

        aiService.generateAndPublishAiReply(
                "tenant_ecommerce_tenant",
                convId,
                "42",
                "Charan",
                "charan@modernstore.com",
                "Where is my order?",
                List.of()
        );

        verify(toolCallRepo, atLeastOnce()).save(any(ConversationToolCallEntity.class));
        verify(aiClient).orchestrateTurn(
                eq("tenant_ecommerce_tenant"),
                eq(convId),
                eq("Where is my order?"),
                eq("Charan"),
                eq("WEB_TEXT_CHAT"),
                eq(true),
                any(),
                argThat(tc -> tc != null && "get_order_tracking".equals(tc.getToolName())),
                contains("ORD-1024")
        );
        verify(msgRepo).save(argThat(m ->
                "AI".equals(m.getSenderType())
                        && m.getContent().contains("ORD-1024")
                        && m.getContent().contains("In Transit")
                        && m.getContent().contains("TRK-1024")));
        verify(wsTemplate).convertAndSend(eq("/topic/support/conversations/" + convId), any(Map.class));
    }
}
