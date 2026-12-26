package com.supportplatform.core.modules.omnichannel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.modules.omnichannel.controller.OmnichannelWebhookController;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailSupportEndToEndTest {

    @Test
    void outboundEmailValidatesAddressAndFallsBackToSandboxWhenUnconfigured() {
        ChannelOutboundDispatcherService dispatcher = new ChannelOutboundDispatcherService(new ObjectMapper());
        ReflectionTestUtils.setField(dispatcher, "emailProvider", "SANDBOX");
        ReflectionTestUtils.setField(dispatcher, "emailApiKey", "");
        ReflectionTestUtils.setField(dispatcher, "emailFromAddress", "support@example.com");

        assertThat(dispatcher.sendEmail("not-an-email", "Hi", "Body").deliveryStatus()).isEqualTo("FAILED");
        var sandboxResult = dispatcher.sendEmail("customer@example.com\r\nBcc:evil@x.com", "Test\nSubject", "Hello");
        assertThat(sandboxResult.deliveryStatus()).isEqualTo("QUEUED_SANDBOX");
    }

    @Test
    void parsesSendGridAndMailgunFormWebhooksAndPersistsThreadId() {
        OmnichannelOrchestrationService orchestration = mock(OmnichannelOrchestrationService.class);
        TicketAttachmentService attachmentService = mock(TicketAttachmentService.class);
        TicketRepository ticketRepository = mock(TicketRepository.class);

        OrganizationEntity org = OrganizationEntity.builder()
                .id(UUID.randomUUID())
                .tenantKey("charanbrand")
                .tenantSchema("tenant_charanbrand")
                .name("CharanBrand")
                .status("ACTIVE")
                .build();
        UUID ticketId = UUID.randomUUID();
        TicketEntity ticket = TicketEntity.builder()
                .id(ticketId)
                .ticketNumber("TKT-55101")
                .build();

        when(orchestration.resolveActiveOrg("charanbrand")).thenReturn(org);
        when(orchestration.handleInboundMessage(eq(org), eq(ChannelType.EMAIL), any()))
                .thenReturn(OmnichannelReplyResponseDto.builder()
                        .ticketId(ticketId)
                        .ticketNumber("TKT-55101")
                        .replyText("We received your email under TKT-55101.")
                        .build());
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        OmnichannelWebhookController controller = new OmnichannelWebhookController(
                orchestration, attachmentService, ticketRepository);

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("from", "\"Priya Sharma\" <Priya@Example.com>");
        form.add("subject", "[TKT-55101] Follow-up on invoice");
        form.add("stripped-text", "Please share the updated GST receipt.");
        form.add("Message-Id", "<msg-9988@mail.example.com>");

        var response = controller.handleInboundFormEmailWebhook("charanbrand", null, form);
        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getStatus()).isEqualTo("SUCCESS");
        assertThat(response.getData().getTicketNumber()).isEqualTo("TKT-55101");

        ArgumentCaptor<InboundChannelRequestDto> captor = ArgumentCaptor.forClass(InboundChannelRequestDto.class);
        verify(orchestration).handleInboundMessage(eq(org), eq(ChannelType.EMAIL), captor.capture());
        assertThat(captor.getValue().getSenderHandle()).isEqualTo("priya@example.com");
        assertThat(captor.getValue().getSenderName()).isEqualTo("Priya Sharma");
        assertThat(captor.getValue().getSubject()).isEqualTo("[TKT-55101] Follow-up on invoice");
        assertThat(captor.getValue().getMessage()).isEqualTo("Please share the updated GST receipt.");

        verify(ticketRepository).save(ticket);
        assertThat(ticket.getExternalThreadId()).isEqualTo("<msg-9988@mail.example.com>");
    }

    @Test
    void ignoresMetaStatusCallbacksAndPushesReplyOnInboundWhatsAppMessage() {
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
        when(orchestration.resolveActiveOrg("charanbrand")).thenReturn(org);
        when(orchestration.handleInboundMessage(eq(org), eq(ChannelType.WHATSAPP), any()))
                .thenReturn(OmnichannelReplyResponseDto.builder()
                        .ticketNumber("TKT-77100")
                        .replyText("Hello! Your ticket is active.")
                        .build());

        OmnichannelWebhookController controller = new OmnichannelWebhookController(
                orchestration, attachmentService, ticketRepository);
        ReflectionTestUtils.setField(controller, "outboundDispatcher", outbound);

        // 1. Meta status notification (no messages array) must not create a ticket
        var statusPayload = new OmnichannelWebhookController.WhatsAppJsonWebhookPayload();
        statusPayload.setEntry(List.of(Map.of("changes", List.of(Map.of("value", Map.of(
                "statuses", List.of(Map.of("id", "wamid.1", "status", "delivered"))))))));
        var statusResp = controller.handleJsonWhatsAppWebhook("charanbrand", null, statusPayload);
        assertThat(statusResp.isSuccess()).isTrue();
        verify(orchestration, never()).handleInboundMessage(any(), any(), any());

        // 2. Meta inbound message dispatches reply via ChannelOutboundDispatcherService
        var inboundPayload = new OmnichannelWebhookController.WhatsAppJsonWebhookPayload();
        inboundPayload.setEntry(List.of(Map.of("changes", List.of(Map.of("value", Map.of(
                "contacts", List.of(Map.of("profile", Map.of("name", "Ravi"))),
                "messages", List.of(Map.of("from", "919876543210", "type", "text", "text", Map.of("body", "Need order help")))))))));
        var msgResp = controller.handleJsonWhatsAppWebhook("charanbrand", null, inboundPayload);
        assertThat(msgResp.isSuccess()).isTrue();
        verify(outbound).sendWhatsApp("919876543210", "[TKT-77100] Hello! Your ticket is active.");
    }
}
