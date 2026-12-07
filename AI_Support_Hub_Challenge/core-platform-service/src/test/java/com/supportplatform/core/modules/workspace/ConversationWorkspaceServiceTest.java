package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationWorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversationWorkspaceServiceTest {

    @Mock private ConversationRepository conversationRepository;
    @Mock private ConversationMessageRepository messageRepository;
    @Mock private ConversationToolCallRepository toolCallRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private TicketRepository ticketRepository;
    @Mock private AiOrchestratorHttpClient aiOrchestratorHttpClient;

    private ConversationWorkspaceService service;

    @BeforeEach
    void setUp() {
        service = new ConversationWorkspaceService(
                conversationRepository, messageRepository, toolCallRepository,
                customerRepository, ticketRepository, aiOrchestratorHttpClient);
    }

    @Test
    void shouldReturnPureQaConversationWithNoLinkedTicket() {
        UUID convId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();

        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(customerId)
                .channelType("WEB_TEXT_CHAT")
                .status("OPEN")
                .aiHandled(true)
                .summary("Customer asked about return window — answered by AI.")
                .detectedIntent("GENERAL_FAQ")
                .sentiment("POSITIVE")
                .resolutionType("RESOLVED_BY_AI")
                .durationSeconds(0)
                .creditsBilled(BigDecimal.ZERO)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        when(conversationRepository.findById(convId)).thenReturn(Optional.of(conv));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(
                CustomerEntity.builder().id(customerId).fullName("Aarav Sharma").build()));
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationMessageEntity.builder().id(UUID.randomUUID()).conversationId(convId)
                        .senderType("CUSTOMER").senderName("Aarav Sharma").channelType("WEB_TEXT_CHAT")
                        .content("What is your return window?").createdAt(Instant.now()).build(),
                ConversationMessageEntity.builder().id(UUID.randomUUID()).conversationId(convId)
                        .senderType("AI").senderName("E-Desk AI").channelType("WEB_TEXT_CHAT")
                        .content("You can return items within 30 days.").createdAt(Instant.now()).build()
        ));
        when(toolCallRepository.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of());
        when(ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.empty());

        var detail = service.getConversationDetail(convId);

        assertThat(detail.getConversation().getResolutionType()).isEqualTo("RESOLVED_BY_AI");
        assertThat(detail.getConversation().getLinkedTicket()).isNull();
        assertThat(detail.getMessages()).hasSize(2);
        assertThat(detail.getToolCalls()).isEmpty();
    }

    @Test
    void shouldReturnActionConversationWithToolCallsAndLinkedTicket() {
        UUID convId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID ticketId = UUID.randomUUID();

        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(customerId)
                .channelType("WEB_VOICE_CHAT")
                .status("OPEN")
                .aiHandled(true)
                .summary("Executed cancel_order workflow and created ticket TKT-54321.")
                .detectedIntent("ORDER_CANCELLATION")
                .sentiment("NEUTRAL")
                .resolutionType("ACTION_COMPLETED")
                .durationSeconds(90)
                .creditsBilled(new BigDecimal("1.50"))
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        when(conversationRepository.findById(convId)).thenReturn(Optional.of(conv));
        when(customerRepository.findById(customerId)).thenReturn(Optional.of(
                CustomerEntity.builder().id(customerId).fullName("Neha Verma").build()));
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of());
        when(toolCallRepository.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationToolCallEntity.builder().id(UUID.randomUUID()).conversationId(convId)
                        .ticketId(ticketId).toolName("cancel_order").riskLevel("MEDIUM").status("SUCCEEDED")
                        .latencyMs(38).createdAt(Instant.now()).build()
        ));
        when(ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.of(
                TicketEntity.builder().id(ticketId).ticketNumber("TKT-54321").status("IN_PROGRESS")
                        .priority("MEDIUM").subject("Workflow Action (cancel_order)").build()));

        var detail = service.getConversationDetail(convId);

        assertThat(detail.getConversation().getLinkedTicket()).isNotNull();
        assertThat(detail.getConversation().getLinkedTicket().getTicketNumber()).isEqualTo("TKT-54321");
        assertThat(detail.getToolCalls()).hasSize(1);
        assertThat(detail.getToolCalls().get(0).getToolName()).isEqualTo("cancel_order");
    }
}
