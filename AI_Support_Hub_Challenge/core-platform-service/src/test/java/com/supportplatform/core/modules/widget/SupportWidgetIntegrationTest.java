package com.supportplatform.core.modules.widget;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.widget.dto.SupportWidgetCustomerContext;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.CreateTicketFromConversationRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.SendMessageRequest;
import com.supportplatform.core.modules.widget.entity.ConversationAttachmentEntity;
import com.supportplatform.core.modules.widget.repository.ConversationAttachmentRepository;
import com.supportplatform.core.modules.widget.service.SupportWidgetAiService;
import com.supportplatform.core.modules.widget.service.SupportWidgetAttachmentService;
import com.supportplatform.core.modules.widget.service.SupportWidgetConversationService;
import com.supportplatform.core.modules.widget.service.SupportWidgetTokenService;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAttachmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SupportWidgetIntegrationTest {

    private static final String TEST_SECRET =
            "U3VwcG9ydEh1YlNlY3JldEtleUZvckhNQUNTSEEyNTZUb2tlblNpZ25pbmdNdXN0QmVBdExlYXN0NjRCeXRlcw==";

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
    }

    @Test
    void validatesSignedCustomerTokenAndRejectsTamperedOrWrongTypeTokens() {
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        UnifiedCustomerIdentityService identitySvc = mock(UnifiedCustomerIdentityService.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);

        SupportWidgetTokenService tokenService = new SupportWidgetTokenService(orgRepo, identitySvc, txTemplate);
        ReflectionTestUtils.setField(tokenService, "supportWidgetTokenSecret", TEST_SECRET);

        String validJwt = Jwts.builder()
                .setClaims(Map.of(
                        "tokenType", "SUPPORT_CUSTOMER",
                        "tenantId", "ecommerce-tenant",
                        "customerId", 42L,
                        "name", "Charan Kumar",
                        "email", "charan@modernstore.com",
                        "role", "CUSTOMER"
                ))
                .setSubject("42")
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + 600_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_SECRET)))
                .compact();

        var verified = tokenService.parseAndVerifyToken("Bearer " + validJwt);
        assertThat(verified.rawTenantId()).isEqualTo("ecommerce-tenant");
        assertThat(verified.tenantKey()).isEqualTo("ecommerce_tenant");
        assertThat(verified.externalCustomerId()).isEqualTo("42");
        assertThat(verified.email()).isEqualTo("charan@modernstore.com");

        String wrongTypeJwt = Jwts.builder()
                .setClaims(Map.of(
                        "tokenType", "ACCESS_TOKEN",
                        "tenantId", "ecommerce-tenant",
                        "customerId", 42L
                ))
                .setExpiration(new Date(System.currentTimeMillis() + 600_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(TEST_SECRET)))
                .compact();

        assertThatThrownBy(() -> tokenService.parseAndVerifyToken(wrongTypeJwt))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThatThrownBy(() -> tokenService.parseAndVerifyToken(validJwt + "tampered"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void enforcesOwnershipUploadsAttachmentsSendsMessageAndCreatesTicket() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationMessageRepository msgRepo = mock(ConversationMessageRepository.class);
        ConversationAttachmentRepository attRepo = mock(ConversationAttachmentRepository.class);
        TicketRepository ticketRepo = mock(TicketRepository.class);
        TicketAttachmentRepository ticketAttRepo = mock(TicketAttachmentRepository.class);
        TicketManagementService ticketSvc = mock(TicketManagementService.class);
        ConversationOwnershipService ownershipSvc = mock(ConversationOwnershipService.class);
        SupportWidgetAiService aiSvc = mock(SupportWidgetAiService.class);
        SimpMessagingTemplate wsTemplate = mock(SimpMessagingTemplate.class);

        SupportWidgetAttachmentService attSvc = new SupportWidgetAttachmentService(attRepo, convRepo);
        SupportWidgetConversationService convSvc = new SupportWidgetConversationService(
                convRepo, msgRepo, attRepo, ticketRepo, ticketAttRepo,
                ticketSvc, ownershipSvc, attSvc, aiSvc, wsTemplate);

        OrganizationEntity org = OrganizationEntity.builder()
                .id(UUID.randomUUID())
                .tenantKey("ecommerce_tenant")
                .tenantSchema("tenant_ecommerce_tenant")
                .name("ModernStore E-Commerce")
                .status("ACTIVE")
                .build();

        UUID ownerId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        SupportWidgetCustomerContext ownerCtx = new SupportWidgetCustomerContext(
                org, "ecommerce-tenant", ownerId, "42", "Charan", "charan@modernstore.com", "CUSTOMER");
        SupportWidgetCustomerContext attackerCtx = new SupportWidgetCustomerContext(
                org, "ecommerce-tenant", attackerId, "99", "Attacker", "bad@example.com", "CUSTOMER");

        when(convRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(msgRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(attRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(attRepo.saveAll(any())).thenAnswer(i -> i.getArgument(0));
        when(ticketRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(ticketAttRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        // 1. Create conversation
        var created = convSvc.createConversation(ownerCtx, null);
        assertThat(created.getTitle()).isEqualTo("New Support Chat");
        assertThat(created.getMessages()).hasSize(1);
        assertThat(created.getMessages().get(0).getSenderType()).isEqualTo("AI");

        UUID convId = created.getId();
        ConversationEntity convEntity = ConversationEntity.builder()
                .id(convId)
                .customerId(ownerId)
                .channelType("WEB_TEXT_CHAT")
                .status("OPEN")
                .ownershipState("AI_ACTIVE")
                .title("New Support Chat")
                .build();

        when(convRepo.findByIdAndCustomerId(convId, ownerId)).thenReturn(Optional.of(convEntity));
        when(convRepo.findByIdAndCustomerId(convId, attackerId)).thenReturn(Optional.empty());

        // 2. Cross-customer BOLA/IDOR check
        assertThatThrownBy(() -> convSvc.getConversation(attackerCtx, convId))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getHttpStatus())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 3. Upload attachment & send message
        MockMultipartFile imageFile = new MockMultipartFile(
                "file", "damaged_box.png", "image/png", "fake-png-bytes".getBytes(StandardCharsets.UTF_8));
        var uploadedAtt = attSvc.uploadAttachment(convId, ownerId, imageFile);
        assertThat(uploadedAtt.isImage()).isTrue();
        assertThat(uploadedAtt.getUrl()).isEqualTo("/api/v1/attachments/" + uploadedAtt.getId());

        ConversationAttachmentEntity attEntity = ConversationAttachmentEntity.builder()
                .id(uploadedAtt.getId())
                .conversationId(convId)
                .customerId(ownerId)
                .originalFilename("damaged_box.png")
                .contentType("image/png")
                .fileSize(14L)
                .isImage(true)
                .dataBase64("ZmFrZS1wbmctYnl0ZXM=")
                .build();
        when(attRepo.findByIdInAndConversationIdAndCustomerId(List.of(uploadedAtt.getId()), convId, ownerId))
                .thenReturn(List.of(attEntity));
        when(attRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(attEntity));

        SendMessageRequest msgReq = new SendMessageRequest("Where is my order #102?", List.of(uploadedAtt.getId()));
        var sent = convSvc.sendMessage(ownerCtx, convId, msgReq);
        assertThat(sent.getContent()).isEqualTo("Where is my order #102?");
        assertThat(sent.getAttachments()).hasSize(1);
        verify(wsTemplate).convertAndSend(eq("/topic/support/conversations/" + convId), any(Map.class));
        verify(aiSvc).generateAndPublishAiReply(
                eq("tenant_ecommerce_tenant"),
                eq(convId),
                eq("42"),
                eq("Charan"),
                eq("charan@modernstore.com"),
                eq("Where is my order #102?"),
                eq(List.of("damaged_box.png")));

        // 4. Create ticket from conversation
        when(msgRepo.findByConversationIdOrderByCreatedAtAsc(convId)).thenReturn(List.of(
                ConversationMessageEntity.builder()
                        .id(UUID.randomUUID())
                        .conversationId(convId)
                        .senderType("CUSTOMER")
                        .content("Where is my order #102?")
                        .build()
        ));
        TicketEntity createdTicket = TicketEntity.builder()
                .id(UUID.randomUUID())
                .ticketNumber("TKT-50123")
                .customerId(ownerId)
                .conversationId(convId)
                .categoryCode("DELIVERY")
                .priority("HIGH")
                .status("OPEN")
                .subject("Damaged package for order #102")
                .build();
        when(ticketSvc.createInteractionTicket(
                eq(ownerId), eq(convId), eq("WEB_TEXT_CHAT"), eq("HIGH"), eq("OPEN"),
                eq("Damaged package for order #102"), eq("DELIVERY")))
                .thenReturn(createdTicket);

        var ticketResp = convSvc.createTicketFromConversation(
                ownerCtx,
                convId,
                new CreateTicketFromConversationRequest("Damaged package for order #102", "Box torn", "ORDER", "HIGH"));
        assertThat(ticketResp.getTicket().getTicketNumber()).isEqualTo("TKT-50123");
        assertThat(ticketResp.getSystemMessage().getSenderType()).isEqualTo("SYSTEM");
        verify(ticketAttRepo).save(any());
    }
}
