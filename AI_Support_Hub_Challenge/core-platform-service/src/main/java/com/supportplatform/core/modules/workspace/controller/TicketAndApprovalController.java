package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AddTicketCommentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalDecisionRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.CreateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UpdateTicketRequestDto;
import com.supportplatform.core.modules.workspace.service.TicketAndApprovalService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class TicketAndApprovalController {

    private final TicketAndApprovalService service;
    private final TicketManagementService ticketManagementService;

    @GetMapping("/tickets")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<TicketSummaryDto>>> listTickets(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(defaultValue = "ALL") String queue,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "ALL") String priority,
            @RequestParam(defaultValue = "ALL") String category,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tickets loaded.", HttpStatus.OK,
                ticketManagementService.listTickets(principal, queue, status, priority, category, search, page, size))));
    }

    @GetMapping("/tickets/{ticketId}")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<TicketDetailDto>> getTicketDetail(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Ticket detail loaded.", HttpStatus.OK,
                service.getTicketDetail(principal, ticketId))));
    }

    @PostMapping("/tickets")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketDetailDto>> createTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody CreateTicketRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Ticket created.", HttpStatus.CREATED,
                        service.createTicket(principal, req))));
    }

    @PostMapping("/tickets/{ticketId}/claim")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketDetailDto>> claimTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @RequestParam(required = false) Long expectedVersion) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Ticket claimed.", HttpStatus.OK,
                service.claimTicket(principal, ticketId, expectedVersion))));
    }

    @PatchMapping("/tickets/{ticketId}")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TicketDetailDto>> updateTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @RequestBody UpdateTicketRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Ticket updated.", HttpStatus.OK,
                service.updateTicket(principal, ticketId, req))));
    }

    @PostMapping("/tickets/{ticketId}/comments")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketDetailDto>> addComment(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID ticketId,
            @Valid @RequestBody AddTicketCommentRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Comment added.", HttpStatus.OK,
                service.addTicketComment(principal, ticketId, req))));
    }

    @GetMapping("/approvals")
    @PreAuthorize("hasAuthority('FUNC_APPROVAL_QUEUE_MANAGE')")
    public ResponseEntity<APIResponse<PagedResponse<ApprovalRequestDto>>> listApprovals(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Approval requests loaded.", HttpStatus.OK,
                service.listApprovals(principal, status, page, size))));
    }

    @PostMapping("/approvals/{approvalId}/decision")
    @PreAuthorize("hasAuthority('FUNC_APPROVAL_QUEUE_MANAGE')")
    public ResponseEntity<APIResponse<ApprovalRequestDto>> decideApproval(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID approvalId,
            @Valid @RequestBody ApprovalDecisionRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Approval decision recorded.", HttpStatus.OK,
                service.decideApproval(principal, approvalId, req))));
    }
}
