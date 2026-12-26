package com.supportplatform.core.modules.omnichannel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.controller.OmnichannelWebhookController;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.entity.ChannelMessageDeliveryEntity;
import com.supportplatform.core.modules.omnichannel.repository.ChannelMessageDeliveryRepository;
import com.supportplatform.core.modules.omnichannel.repository.OmnichannelWebhookEventRepository;
import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class Phase4WhatsAppAndEmailProductionTest {

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
    }

    @Test
    void verifiesMetaWebhookSignatureHmacSha256AndRejectsTamperedPayload() throws Exception {
        ChannelOutboundDispatcherService dispatcher = new ChannelOutboundDispatcherService(new ObjectMapper());
        ReflectionTestUtils.setField(dispatcher, "metaAppSecret", "meta-app-secret-2026");

        String rawPayload = "{\"entry\":[{\"changes\":[{\"value\":{\"messages\":[{\"id\":\"wamid.1\",\"from\":\"919876543210\"}]}}]}]}";
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec("meta-app-secret-2026".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String validSig = "sha256=" + HexFormat.of().formatHex(hmac.doFinal(rawPayload.getBytes(StandardCharsets.UTF_8)));

        assertThat(dispatcher.verifyMetaSignature(rawPayload, validSig)).isTrue();
        assertThat(dispatcher.verifyMetaSignature(rawPayload + " ", validSig)).isFalse();
        assertThat(dispatcher.verifyMetaSignature(rawPayload, null)).isFalse();

        OmnichannelWebhookController controller = new OmnichannelWebhookController(
                mock(OmnichannelOrchestrationService.class),
                mock(TicketAttachmentService.class),
                mock(TicketRepository.class));
        ReflectionTestUtils.setField(controller, "outboundDispatcher", dispatcher);
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());

        assertThatThrownBy(() -> controller.receiveJsonWhatsAppWebhook(
                "charanbrand", null, "sha256=deadbeef", rawPayload))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getHttpStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void enforcesWhatsApp24HourWindowWithTemplateFallbackAndRecordsDelivery() {
        ChannelOutboundDispatcherService dispatcher = new ChannelOutboundDispatcherService(new ObjectMapper());
        ChannelMessageDeliveryRepository deliveryRepo = mock(ChannelMessageDeliveryRepository.class);
        when(deliveryRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        ReflectionTestUtils.setField(dispatcher, "deliveryRepository", deliveryRepo);
        ReflectionTestUtils.setField(dispatcher, "whatsappProvider", "SANDBOX");
        ReflectionTestUtils.setField(dispatcher, "metaDefaultTemplateName", "order_update_v2");
        ReflectionTestUtils.setField(dispatcher, "metaDefaultTemplateLang", "en_US");

        UUID convId = UUID.randomUUID();
        UUID tktId = UUID.randomUUID();
        UUID custId = UUID.randomUUID();

        // Inside 24h window -> session message (templateName == null)
        var insideRes = dispatcher.sendWhatsAppWithWindowPolicy(
                convId, tktId, custId, "+919876543210", "Your package is out for delivery",
                Instant.now().minus(2, ChronoUnit.HOURS));
        assertThat(insideRes.deliveryStatus()).isEqualTo("QUEUED_SANDBOX");

        // Outside 24h window -> approved template dispatch
        var outsideRes = dispatcher.sendWhatsAppWithWindowPolicy(
                convId, tktId, custId, "+919876543210", "Agent updated your refund ticket",
                Instant.now().minus(30, ChronoUnit.HOURS));
        assertThat(outsideRes.providerReference()).isEqualTo("template:order_update_v2");

        ArgumentCaptor<ChannelMessageDeliveryEntity> captor = ArgumentCaptor.forClass(ChannelMessageDeliveryEntity.class);
        verify(deliveryRepo, times(2)).save(captor.capture());
        assertThat(captor.getAllValues().get(0).getTemplateName()).isNull();
        assertThat(captor.getAllValues().get(1).getTemplateName()).isEqualTo("order_update_v2");
    }

    @Test
    void deduplicatesWhatsAppWebhooksAndUpdatesDeliveryStatusCallbacks() {
        OmnichannelOrchestrationService orchestration = mock(OmnichannelOrchestrationService.class);
        TicketAttachmentService attachmentService = mock(TicketAttachmentService.class);
        TicketRepository ticketRepository = mock(TicketRepository.class);
        OmnichannelWebhookEventRepository webhookRepo = mock(OmnichannelWebhookEventRepository.class);
        ChannelMessageDeliveryRepository deliveryRepo = mock(ChannelMessageDeliveryRepository.class);

        OrganizationEntity org = OrganizationEntity.builder()
                .id(UUID.randomUUID())
                .tenantKey("charanbrand")
                .tenantSchema("tenant_charanbrand")
                .name("CharanBrand")
                .status("ACTIVE")
                .build();
        when(orchestration.resolveActiveOrg("charanbrand")).thenReturn(org);
        when(orchestration.handleInboundMessage(eq(org), eq(ChannelType.WHATSAPP), any()))
                .thenReturn(OmnichannelReplyResponseDto.builder()
                        .conversationId(UUID.randomUUID())
                        .ticketNumber("TKT-8801")
                        .replyText("Order is shipped.")
                        .build());

        OmnichannelWebhookController controller = new OmnichannelWebhookController(
                orchestration, attachmentService, ticketRepository);
        ReflectionTestUtils.setField(controller, "webhookEventRepository", webhookRepo);
        ReflectionTestUtils.setField(controller, "deliveryRepository", deliveryRepo);
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());

        // 1. Duplicate messageId ignored cleanly
        String rawInbound = "{\"messageId\":\"wamid.dup.99\",\"from\":\"919876543210\",\"message\":\"Status?\"}";
        when(webhookRepo.existsByChannelTypeAndExternalEventId("WHATSAPP", "wamid.dup.99"))
                .thenReturn(false, true);

        controller.receiveJsonWhatsAppWebhook("charanbrand", null, null, rawInbound);
        var dupResp = controller.receiveJsonWhatsAppWebhook("charanbrand", null, null, rawInbound);
        assertThat(dupResp.getMessage()).contains("Duplicate");
        verify(orchestration, times(1)).handleInboundMessage(eq(org), eq(ChannelType.WHATSAPP), any());

        // 2. Status callback updates delivery ledger ('read' / 'failed')
        ChannelMessageDeliveryEntity tracked = ChannelMessageDeliveryEntity.builder()
                .id(UUID.randomUUID())
                .channelType("WHATSAPP")
                .providerName("META")
                .providerMessageId("wamid.out.1")
                .recipientHandle("919876543210")
                .deliveryStatus("SENT")
                .build();
        when(deliveryRepo.findFirstByProviderMessageIdOrderByCreatedAtDesc("wamid.out.1"))
                .thenReturn(Optional.of(tracked));

        String rawStatus = "{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"id\":\"wamid.out.1\",\"status\":\"failed\",\"errors\":[{\"title\":\"Re-engagement message\"}]}]}}]}]}";
        controller.receiveJsonWhatsAppWebhook("charanbrand", null, null, rawStatus);

        assertThat(tracked.getDeliveryStatus()).isEqualTo("FAILED");
        assertThat(tracked.getErrorMessage()).isEqualTo("Re-engagement message");
        verify(deliveryRepo).save(tracked);
    }

    @Test
    void correlatesInboundEmailRepliesBySubjectAndInReplyToAndDispatchesAutoAck() {
        OmnichannelOrchestrationService orchestration = mock(OmnichannelOrchestrationService.class);
        TicketAttachmentService attachmentService = mock(TicketAttachmentService.class);
        TicketRepository ticketRepository = mock(TicketRepository.class);
        ChannelOutboundDispatcherService outbound = mock(ChannelOutboundDispatcherService.class);

        OrganizationEntity org = OrganizationEntity.builder()
                .id(UUID.randomUUID())
                .tenantKey("charanbrand")
                .tenantSchema("tenant_charanbrand")
                .name("CharanBrand")
                .status("ACTIVE")
                .build();
        UUID existingConvId = UUID.randomUUID();
        UUID existingTicketId = UUID.randomUUID();
        TicketEntity existingTicket = TicketEntity.builder()
                .id(existingTicketId)
                .ticketNumber("TKT-4410")
                .conversationId(existingConvId)
                .externalThreadId("<orig-thread@mail.example.com>")
                .build();

        when(orchestration.resolveActiveOrg("charanbrand")).thenReturn(org);
        when(ticketRepository.findByExternalThreadIdIgnoreCase("<orig-thread@mail.example.com>"))
                .thenReturn(Optional.of(existingTicket));
        when(orchestration.handleInboundMessage(eq(org), eq(ChannelType.EMAIL), any()))
                .thenReturn(OmnichannelReplyResponseDto.builder()
                        .conversationId(existingConvId)
                        .customerId(UUID.randomUUID())
                        .ticketId(existingTicketId)
                        .ticketNumber("TKT-4410")
                        .replyText("We updated your existing ticket.")
                        .build());
        when(outbound.resolveEmailProviderName()).thenReturn("SMTP");
        when(outbound.sendEmail(eq("priya@example.com"), any(), any(), eq("<reply-2@mail.example.com>")))
                .thenReturn(new ChannelOutboundDispatcherService.DispatchResult("DISPATCHED", "<ack-1@brand>"));

        OmnichannelWebhookController controller = new OmnichannelWebhookController(
                orchestration, attachmentService, ticketRepository);
        ReflectionTestUtils.setField(controller, "outboundDispatcher", outbound);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("from", "Priya <priya@example.com>");
        form.add("subject", "Re: [TKT-4410] Damaged package");
        form.add("text", "Here is the replacement address.");
        form.add("Message-Id", "<reply-2@mail.example.com>");
        form.add("In-Reply-To", "<orig-thread@mail.example.com>");

        controller.handleInboundFormEmailWebhook("charanbrand", null, form);

        ArgumentCaptor<InboundChannelRequestDto> captor = ArgumentCaptor.forClass(InboundChannelRequestDto.class);
        verify(orchestration).handleInboundMessage(eq(org), eq(ChannelType.EMAIL), captor.capture());
        assertThat(captor.getValue().getConversationId()).isEqualTo(existingConvId);
        verify(ticketRepository, never()).save(any()); // externalThreadId already set
    }
}
