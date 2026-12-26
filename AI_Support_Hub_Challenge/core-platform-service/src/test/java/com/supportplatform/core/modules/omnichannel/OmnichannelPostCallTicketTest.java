package com.supportplatform.core.modules.omnichannel;

import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.FinalizeVoiceCallRequestDto;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterFactory;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.ChannelConfigRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerIdentityRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationWorkspaceService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OmnichannelPostCallTicketTest {

    @Test
    void createsPostCallTicketWhenVoiceCallHadCustomerUtteranceAndIsIdempotent() {
        UUID convId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();

        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        DepartmentRepository deptRepo = mock(DepartmentRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        ConversationWorkspaceService workspaceService = mock(ConversationWorkspaceService.class);

        ConversationEntity conv = ConversationEntity.builder()
                .id(convId)
                .customerId(customerId)
                .channelType("WEB_VOICE_CHAT")
                .status("OPEN")
                .aiHandled(true)
                .sentiment("NEUTRAL")
                .summary("Caller asked about pricing and ticket follow-up.")
                .build();

        when(convRepo.findById(convId)).thenReturn(Optional.of(conv));
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationMessageEntity.builder()
                        .id(UUID.randomUUID())
                        .conversationId(convId)
                        .senderType("CUSTOMER")
                        .content("నాకు ప్లాన్ వివరాలు కావాలి")
                        .build()));
        when(deptRepo.findFirstByOrderByIsDefaultDescCreatedAtAsc())
                .thenReturn(Optional.of(DepartmentEntity.builder().id(deptId).code("GEN").name("Support").build()));
        when(ticketRepo.save(any(TicketEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        OmnichannelOrchestrationService service = new OmnichannelOrchestrationService(
                mock(OrganizationRepository.class),
                mock(ChannelAdapterFactory.class),
                mock(ApplicationEventPublisher.class),
                mock(ChannelConfigRepository.class),
                mock(CustomerRepository.class),
                mock(CustomerIdentityRepository.class),
                convRepo,
                msgRepo,
                mock(ConversationToolCallRepository.class),
                deptRepo,
                ticketRepo,
                mock(ApprovalRequestRepository.class),
                mock(AiOrchestratorHttpClient.class),
                mock(TransactionTemplate.class),
                workspaceService);

        OrganizationEntity org = OrganizationEntity.builder()
                .tenantKey("charanbrand")
                .tenantSchema("tenant_charanbrand")
                .name("CharanBrand")
                .build();
        FinalizeVoiceCallRequestDto req = FinalizeVoiceCallRequestDto.builder()
                .conversationId(convId.toString())
                .senderHandle("+919876543210")
                .connectedSeconds(42L)
                .build();

        when(ticketRepo.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.empty());
        Map<String, Object> first = service.finalizeVoiceCall(org, req);
        assertThat(first.get("ticketCreated")).isEqualTo(true);
        assertThat((String) first.get("ticketNumber")).startsWith("TKT-");
        verify(workspaceService).triggerAsyncPostCallSummary("tenant_charanbrand", convId);

        TicketEntity existing = TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber((String) first.get("ticketNumber"))
                .conversationId(convId)
                .customerId(customerId)
                .departmentId(deptId)
                .priority("MEDIUM")
                .status("NEW")
                .subject("Post-Call Support Ticket: Caller asked about pricing")
                .build();
        when(ticketRepo.findFirstByConversationIdOrderByCreatedAtDesc(convId)).thenReturn(Optional.of(existing));

        Map<String, Object> second = service.finalizeVoiceCall(org, req);
        assertThat(second.get("ticketCreated")).isEqualTo(false);
        assertThat(second.get("ticketNumber")).isEqualTo(first.get("ticketNumber"));
    }
}
