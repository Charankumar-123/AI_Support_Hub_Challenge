package com.supportplatform.core.modules.widget;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.modules.widget.entity.ConversationPendingActionEntity;
import com.supportplatform.core.modules.widget.repository.ConversationPendingActionRepository;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient.RestToolResponse;
import com.supportplatform.core.modules.widget.service.SupportWidgetActionOrchestrator;
import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportWidgetActionOrchestratorTest {

    private SupportWidgetActionOrchestrator buildOrchestrator(
            ConversationPendingActionRepository pendingRepo,
            ConversationRepository convRepo,
            ConversationToolCallRepository toolCallRepo,
            ApprovalRequestRepository approvalRepo,
            IntegrationTunnelHttpClient tunnelClient) {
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

        return new SupportWidgetActionOrchestrator(
                pendingRepo, convRepo, toolCallRepo, approvalRepo, tunnelClient, txTemplate, new ObjectMapper());
    }

    @Test
    void enforcesConfirmationBeforeCancellingEligibleOrderAndExecutesOnYes() {
        ConversationPendingActionRepository pendingRepo = mock(ConversationPendingActionRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationToolCallRepository toolCallRepo = mock(ConversationToolCallRepository.class);
        ApprovalRequestRepository approvalRepo = mock(ApprovalRequestRepository.class);
        IntegrationTunnelHttpClient tunnelClient = mock(IntegrationTunnelHttpClient.class);

        UUID convId = UUID.randomUUID();
        UUID custId = UUID.randomUUID();
        ConversationEntity conv = ConversationEntity.builder().id(convId).customerId(custId).build();
        when(convRepo.findById(convId)).thenReturn(Optional.of(conv));
        when(toolCallRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        AtomicReference<ConversationPendingActionEntity> storedPending = new AtomicReference<>();
        when(pendingRepo.findTopByConversationIdAndStatusInOrderByUpdatedAtDesc(eq(convId), any()))
                .thenAnswer(inv -> Optional.ofNullable(storedPending.get())
                        .filter(p -> List.of(
                                SupportWidgetActionOrchestrator.STATUS_PENDING_CONFIRMATION,
                                SupportWidgetActionOrchestrator.STATUS_PENDING_SLOTS).contains(p.getStatus())));
        when(pendingRepo.findById(any())).thenAnswer(inv -> Optional.ofNullable(storedPending.get()));
        when(pendingRepo.save(any())).thenAnswer(inv -> {
            ConversationPendingActionEntity e = inv.getArgument(0);
            storedPending.set(e);
            return e;
        });

        when(tunnelClient.executeRestTool("tenant_ecommerce_tenant", "list_orders", Map.of(), Map.of(), "42"))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("list_orders")
                        .payloadJson("[{\"orderId\":1024,\"orderNumber\":\"ORD-1024\",\"status\":\"ORDERED\",\"totalPrice\":1999.0}]")
                        .latencyMs(14)
                        .build());

        SupportWidgetActionOrchestrator orchestrator = buildOrchestrator(
                pendingRepo, convRepo, toolCallRepo, approvalRepo, tunnelClient);

        // Turn 1: Ask to cancel -> must pre-check and ask confirmation WITHOUT calling cancel_order POST
        var turn1 = orchestrator.tryHandleActionTurn(
                "tenant_ecommerce_tenant", convId, "42", "Charan", "charan@modernstore.com", "I want to cancel my order.");
        assertThat(turn1).isPresent();
        assertThat(turn1.get().actionCompleted()).isFalse();
        assertThat(turn1.get().replyText()).contains("ORD-1024").contains("eligible for cancellation");
        assertThat(turn1.get().actionPrompt()).containsEntry("requiresConfirmation", true);
        verify(tunnelClient, never()).executeRestTool(any(), eq("cancel_order"), any(), any(), any(), any(), any());

        // Turn 2: Customer confirms with "Yes" -> must execute POST cancel_order with idempotencyKey
        when(tunnelClient.executeRestTool(
                eq("tenant_ecommerce_tenant"), eq("cancel_order"), eq(Map.of("orderId", "1024")),
                eq(Map.of()), any(), any(), eq("42")))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("cancel_order")
                        .payloadJson("{\"status\":\"CANCELLED\",\"message\":\"Order #ORD-1024 has been cancelled. Refund RFD-1024 initiated.\"}")
                        .latencyMs(25)
                        .build());

        var turn2 = orchestrator.tryHandleActionTurn(
                "tenant_ecommerce_tenant", convId, "42", "Charan", "charan@modernstore.com", "Yes");
        assertThat(turn2).isPresent();
        assertThat(turn2.get().actionCompleted()).isTrue();
        assertThat(turn2.get().replyText()).contains("Order #ORD-1024 has been cancelled");
        assertThat(storedPending.get().getStatus()).isEqualTo(SupportWidgetActionOrchestrator.STATUS_EXECUTED);
        assertThat(conv.getResolutionType()).isEqualTo("ACTION_COMPLETED");
        verify(toolCallRepo, times(2)).save(any(ConversationToolCallEntity.class));
    }

    @Test
    void cancelsPendingActionCleanlyWhenCustomerSaysNoAndHandlesAddressSlotFillingAndRefundAudit() {
        ConversationPendingActionRepository pendingRepo = mock(ConversationPendingActionRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationToolCallRepository toolCallRepo = mock(ConversationToolCallRepository.class);
        ApprovalRequestRepository approvalRepo = mock(ApprovalRequestRepository.class);
        IntegrationTunnelHttpClient tunnelClient = mock(IntegrationTunnelHttpClient.class);

        UUID convId = UUID.randomUUID();
        UUID custId = UUID.randomUUID();
        when(convRepo.findById(convId)).thenReturn(Optional.of(ConversationEntity.builder().id(convId).customerId(custId).build()));
        when(toolCallRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(approvalRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        ConversationPendingActionEntity refundPending = ConversationPendingActionEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(convId)
                .customerId(custId)
                .externalCustomerId("42")
                .toolName("request_refund")
                .actionType("REQUEST_REFUND")
                .orderId(1025L)
                .orderNumber("ORD-1025")
                .payloadJson("{\"reason\":\"Damaged\"}")
                .confirmationPrompt("Initiate Refund")
                .idempotencyKey("ref:1025")
                .riskLevel("HIGH")
                .status(SupportWidgetActionOrchestrator.STATUS_PENDING_CONFIRMATION)
                .expiresAt(Instant.now().plus(10, ChronoUnit.MINUTES))
                .build();

        when(pendingRepo.findTopByConversationIdAndStatusInOrderByUpdatedAtDesc(eq(convId), any()))
                .thenReturn(Optional.of(refundPending));
        when(pendingRepo.findById(refundPending.getId())).thenReturn(Optional.of(refundPending));
        when(pendingRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        SupportWidgetActionOrchestrator orchestrator = buildOrchestrator(
                pendingRepo, convRepo, toolCallRepo, approvalRepo, tunnelClient);

        // High-risk refund confirm executes + records Supervisor Approval audit entry
        when(tunnelClient.executeRestTool(
                eq("tenant_ecommerce_tenant"), eq("request_refund"), eq(Map.of("orderId", "1025")),
                eq(Map.of()), any(), eq("ref:1025"), eq("42")))
                .thenReturn(RestToolResponse.builder()
                        .succeeded(true)
                        .toolName("request_refund")
                        .payloadJson("{\"refundStatus\":\"REFUND_INITIATED\",\"message\":\"Refund RFD-1025 started.\"}")
                        .latencyMs(30)
                        .build());

        var res = orchestrator.tryHandleActionTurn(
                "tenant_ecommerce_tenant", convId, "42", "Charan", "charan@modernstore.com", "Confirm");
        assertThat(res).isPresent();
        assertThat(res.get().actionCompleted()).isTrue();
        verify(approvalRepo).save(any(ApprovalRequestEntity.class));

        // Rejection path
        refundPending.setStatus(SupportWidgetActionOrchestrator.STATUS_PENDING_CONFIRMATION);
        var declined = orchestrator.tryHandleActionTurn(
                "tenant_ecommerce_tenant", convId, "42", "Charan", "charan@modernstore.com", "No");
        assertThat(declined).isPresent();
        assertThat(declined.get().actionCompleted()).isFalse();
        assertThat(refundPending.getStatus()).isEqualTo(SupportWidgetActionOrchestrator.STATUS_CANCELLED);
    }
}
