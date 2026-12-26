package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AssignTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AssignableAgentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkConversationRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.LinkTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketAttachmentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketCategoryDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.service.TicketAssignmentService;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
import com.supportplatform.core.modules.workspace.service.TicketCategoryService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace/tickets")
@RequiredArgsConstructor
public class TicketLifecycleController {

    private final TicketManagementService ticketManagementService;
    private final TicketAssignmentService assignmentService;
    private final TicketCategoryService categoryService;
    private final TicketAttachmentService attachmentService;

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<List<TicketCategoryDto>>> listCategories() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Ticket categories loaded.", HttpStatus.OK, categoryService.listActiveCategories())));
    }

    @GetMapping("/assignable-agents")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<List<AssignableAgentDto>>> listAssignableAgents() {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Assignable support agents loaded.", HttpStatus.OK, assignmentService.listAssignableAgents())));
    }

    @PostMapping("/{ticketId}/assign")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TicketDetailDto>> assignTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @RequestBody AssignTicketRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Ticket assigned.", HttpStatus.OK,
                ticketManagementService.assignTicket(
                        principal, ticketId, req.getAgentId(), req.getExpectedVersion(), req.getReason()))));
    }

    @PostMapping("/{ticketId}/links")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketDetailDto>> linkTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @Valid @RequestBody LinkTicketRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Ticket link saved.", HttpStatus.OK,
                ticketManagementService.linkTickets(principal, ticketId, req))));
    }

    @PostMapping("/{ticketId}/conversations")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketDetailDto>> linkConversation(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @Valid @RequestBody LinkConversationRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversation linked to ticket.", HttpStatus.OK,
                ticketManagementService.linkConversation(principal, ticketId, req))));
    }

    @PostMapping("/{ticketId}/attachments")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketAttachmentDto>> uploadAttachment(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @Valid @RequestBody UploadAttachmentRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(Response.ok(new ApiSuccess<>(
                "Attachment uploaded.", HttpStatus.CREATED, attachmentService.uploadAttachment(principal, ticketId, req))));
    }

    @GetMapping("/{ticketId}/attachments/{attachmentId}/download")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable UUID ticketId,
            @PathVariable UUID attachmentId) {
        var file = attachmentService.downloadAttachment(ticketId, attachmentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.fileName() + "\"")
                .contentType(MediaType.parseMediaType(file.contentType()))
                .body(file.bytes());
    }
}
