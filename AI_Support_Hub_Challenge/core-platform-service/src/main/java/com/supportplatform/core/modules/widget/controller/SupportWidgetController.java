package com.supportplatform.core.modules.widget.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.CreateConversationRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.CreateTicketFromConversationRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.RequestHumanHandoffRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.SendMessageRequest;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetAttachmentDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetConversationDetailDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetConversationSummaryDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetCreateTicketResponseDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetHandoffResponseDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetMessageDto;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetTicketSummaryDto;
import com.supportplatform.core.modules.widget.service.SupportWidgetAttachmentService;
import com.supportplatform.core.modules.widget.service.SupportWidgetConversationService;
import com.supportplatform.core.modules.widget.service.SupportWidgetTokenService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * Customer Web Chat Widget REST API.
 * Strictly authenticates every request via short-lived signed SUPPORT_CUSTOMER JWTs
 * issued by the host application backend — never trusting browser-supplied customerId or tenantId.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SupportWidgetController {

    private final SupportWidgetTokenService tokenService;
    private final SupportWidgetConversationService conversationService;
    private final SupportWidgetAttachmentService attachmentService;

    @PostMapping("/conversations")
    public ResponseEntity<APIResponse<WidgetConversationDetailDto>> createConversation(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @Valid @RequestBody(required = false) CreateConversationRequest req) {
        WidgetConversationDetailDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.createConversation(ctx, req != null ? req.getTitle() : null));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Conversation created.", HttpStatus.CREATED, data)));
    }

    @GetMapping("/conversations")
    public ResponseEntity<APIResponse<List<WidgetConversationSummaryDto>>> listConversations(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        List<WidgetConversationSummaryDto> data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.listConversations(ctx, page, size));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversations loaded.", HttpStatus.OK, data)));
    }

    @GetMapping("/conversations/{id}")
    public ResponseEntity<APIResponse<WidgetConversationDetailDto>> getConversation(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader) {
        WidgetConversationDetailDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.getConversation(ctx, id));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversation loaded.", HttpStatus.OK, data)));
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<APIResponse<List<WidgetMessageDto>>> getMessages(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader) {
        List<WidgetMessageDto> data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.getMessages(ctx, id));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Messages loaded.", HttpStatus.OK, data)));
    }

    @PostMapping("/conversations/{id}/messages")
    public ResponseEntity<APIResponse<WidgetMessageDto>> sendMessage(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @Valid @RequestBody SendMessageRequest req) {
        WidgetMessageDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.sendMessage(ctx, id, req));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Message sent.", HttpStatus.CREATED, data)));
    }

    @PostMapping(value = "/conversations/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<APIResponse<WidgetAttachmentDto>> uploadAttachment(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @RequestParam("file") MultipartFile file) {
        WidgetAttachmentDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> attachmentService.uploadAttachment(id, ctx.customerId(), file));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Attachment uploaded.", HttpStatus.CREATED, data)));
    }

    @GetMapping("/attachments/{attachmentId}")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable UUID attachmentId,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @RequestParam(value = "token", required = false) String queryToken) {
        var loaded = tokenService.executeAuthenticated(authHeader, supportHeader, queryToken,
                ctx -> attachmentService.loadAttachment(ctx.customerId(), attachmentId));
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(loaded.contentType());
        } catch (Exception ex) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        ContentDisposition disposition = (loaded.image() ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(loaded.originalFilename())
                .build();
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(loaded.bytes());
    }

    @PostMapping("/conversations/{id}/tickets")
    public ResponseEntity<APIResponse<WidgetCreateTicketResponseDto>> createTicket(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @Valid @RequestBody(required = false) CreateTicketFromConversationRequest req) {
        WidgetCreateTicketResponseDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.createTicketFromConversation(ctx, id, req));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Ticket created.", HttpStatus.CREATED, data)));
    }

    @GetMapping("/conversations/{id}/tickets")
    public ResponseEntity<APIResponse<List<WidgetTicketSummaryDto>>> getTickets(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader) {
        List<WidgetTicketSummaryDto> data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.getTicketsForConversation(ctx, id));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tickets loaded.", HttpStatus.OK, data)));
    }

    @PostMapping("/conversations/{id}/request-human")
    public ResponseEntity<APIResponse<WidgetHandoffResponseDto>> requestHumanHandoff(
            @PathVariable UUID id,
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestHeader(value = "X-Support-Token", required = false) String supportHeader,
            @Valid @RequestBody(required = false) RequestHumanHandoffRequest req) {
        WidgetHandoffResponseDto data = tokenService.executeAuthenticated(authHeader, supportHeader, null,
                ctx -> conversationService.requestHumanHandoff(ctx, id, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Human specialist requested.", HttpStatus.OK, data)));
    }
}
