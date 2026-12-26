package com.supportplatform.core.modules.omnichannel;

import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.workspace.entity.CustomerCommunicationPreferenceEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.entity.TicketOutboundNotificationEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerCommunicationPreferenceRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerIdentityRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TicketOutboundNotificationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationService;
import com.supportplatform.core.modules.workspace.service.CustomerConsentService;
import com.supportplatform.core.modules.workspace.service.CustomerPostCallNotificationService;
import com.supportplatform.core.modules.workspace.service.TicketAccessTokenService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UnifiedCustomerIdentityAndCorrelationTest {

    @Test
    void unifiesVoiceWhatsAppAndMobileIdentitiesAndCorrelatesToActiveTicket() {
        CustomerRepository custRepo = mock(CustomerRepository.class);
        CustomerIdentityRepository idRepo = mock(CustomerIdentityRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        ConversationService convService = mock(ConversationService.class);
        CustomerCommunicationPreferenceRepository prefRepo = mock(CustomerCommunicationPreferenceRepository.class);
        TicketHistoryService historyService = mock(TicketHistoryService.class);

        CustomerConsentService consentService = new CustomerConsentService(prefRepo);
        UnifiedCustomerIdentityService identityService = new UnifiedCustomerIdentityService(
                custRepo, idRepo, ticketRepo, convRepo, msgRepo, convService, consentService, historyService);

        UUID customerId = UUID.randomUUID();
        CustomerEntity existingVoiceCustomer = CustomerEntity.builder()
                .id(customerId)
                .internalCode("CUS-VOICE1")
                .fullName("Charan Caller")
                .primaryPhone("+919876543210")
                .verificationStatus("OTP_VERIFIED")
                .build();
        CustomerIdentityEntity voiceIdentity = CustomerIdentityEntity.builder()
                .id(UUID.randomUUID())
                .customerId(customerId)
                .channelType("WEB_VOICE_CHAT")
                .externalHandle("+919876543210")
                .verificationLevel("OTP_VERIFIED")
                .build();

        when(prefRepo.findByCustomerId(customerId)).thenReturn(Optional.of(
                CustomerCommunicationPreferenceEntity.builder()
                        .customerId(customerId)
                        .emailOptIn(false)
                        .whatsappOptIn(true)
                        .smsOptIn(true)
                        .voiceCallbackOptIn(true)
                        .preferredChannel("WHATSAPP")
                        .preferredLanguage("te-IN")
                        .build()));
        when(idRepo.findByChannelTypeAndExternalHandle("WHATSAPP", "+919876543210")).thenReturn(Optional.empty());
        when(idRepo.findAllByExternalHandleIgnoreCase("+919876543210")).thenReturn(List.of(voiceIdentity));
        when(custRepo.findById(customerId)).thenReturn(Optional.of(existingVoiceCustomer));
        when(custRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(idRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        // 1. WhatsApp message with "whatsapp:+91 9876543210" links to the EXACT Voice Customer
        var resolved = identityService.resolveOrLinkCustomer(NormalizedInboundMessage.builder()
                .tenantKey("charanbrand")
                .channelType(ChannelType.WHATSAPP)
                .senderHandle("whatsapp:+91 9876543210")
                .senderName("Charan WA")
                .normalizedText("Checking update on my ticket")
                .preAuthenticatedSession(false)
                .build());

        assertThat(resolved.customerId()).isEqualTo(customerId);
        assertThat(resolved.linkedExistingCustomer()).isTrue();
        assertThat(resolved.normalizedHandle()).isEqualTo("+919876543210");

        // 2. Correlate incoming WhatsApp conversation to existing WAITING_FOR_CUSTOMER ticket
        UUID ticketId = UUID.randomUUID();
        UUID waConvId = UUID.randomUUID();
        TicketEntity ticket = TicketEntity.builder()
                .id(ticketId)
                .ticketNumber("TKT-40021")
                .customerId(customerId)
                .status("WAITING_FOR_CUSTOMER")
                .createdAt(Instant.now().minusSeconds(300))
                .build();
        when(ticketRepo.findFirstByCustomerIdAndStatusInOrderByUpdatedAtDesc(eq(customerId), any()))
                .thenReturn(Optional.of(ticket));
        when(ticketRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var correlated = identityService.correlateToExistingTicket(
                customerId, waConvId, ChannelType.WHATSAPP, null, "Following up on my order");
        assertThat(correlated).isPresent();
        assertThat(ticket.getStatus()).isEqualTo("IN_PROGRESS");
        assertThat(ticket.getAgentUnreadCustomerReply()).isTrue();
        verify(convService).ensureLinked(eq(ticketId), eq(waConvId), eq("CROSS_CHANNEL_WHATSAPP"), eq(null));

        // 3. Respect opt-out consent: Email opted out, WhatsApp opted in
        existingVoiceCustomer.setPrimaryEmail("charan@example.com");
        TicketOutboundNotificationRepository notifRepo = mock(TicketOutboundNotificationRepository.class);
        ChannelOutboundDispatcherService dispatcher = mock(ChannelOutboundDispatcherService.class);
        when(dispatcher.sendWhatsApp(anyString(), anyString()))
                .thenReturn(new ChannelOutboundDispatcherService.DispatchResult("QUEUED_SANDBOX", "wa_1"));
        TicketAccessTokenService tokenService = mock(TicketAccessTokenService.class);
        when(tokenService.issueTrackingLinkToken(ticketId, customerId)).thenReturn("tkt_secret_token");

        CustomerPostCallNotificationService notifSvc = new CustomerPostCallNotificationService(notifRepo, custRepo);
        ReflectionTestUtils.setField(notifSvc, "consentService", consentService);
        ReflectionTestUtils.setField(notifSvc, "tokenService", tokenService);
        ReflectionTestUtils.setField(notifSvc, "outboundDispatcher", dispatcher);

        notifSvc.notifyCustomerOnAgentUpdate("charanbrand", ticket, "Priya", "Please confirm address", "WAITING_FOR_CUSTOMER");

        verify(dispatcher, never()).sendEmail(anyString(), anyString(), anyString());
        verify(dispatcher).sendWhatsApp(eq("+919876543210"), anyString());
        verify(notifRepo, org.mockito.Mockito.times(2)).save(any(TicketOutboundNotificationEntity.class)); // PORTAL_ALERT + WHATSAPP only
    }
}
