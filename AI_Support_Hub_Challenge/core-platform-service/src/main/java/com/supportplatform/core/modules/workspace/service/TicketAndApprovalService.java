package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AddTicketCommentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalDecisionRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.ApprovalRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.CreateTicketRequestDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UpdateTicketRequestDto;
import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Facade delegating ticket lifecycle operations to TicketManagementService while managing Supervisor Approvals.
 */
@Service
@RequiredArgsConstructor
public class TicketAndApprovalService {

    private final TicketManagementService ticketManagementService;
    private final ApprovalRequestRepository approvalRepository;
    private final CustomerRepository customerRepository;
    private final TicketAuditService ticketAuditService;

    @Transactional(readOnly = true)
    public PagedResponse<TicketSummaryDto> listTickets(
            AuthenticatedUserPrincipal principal, String queueFilter, String status, int page, int size) {
        return ticketManagementService.listTickets(principal, queueFilter, status, null, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public TicketDetailDto getTicketDetail(AuthenticatedUserPrincipal principal, UUID ticketId) {
        return ticketManagementService.getTicketDetail(principal, ticketId);
    }

    @Transactional
    public TicketDetailDto createTicket(AuthenticatedUserPrincipal principal, CreateTicketRequestDto req) {
        return ticketManagementService.createTicket(principal, req);
    }

    @Transactional
    public TicketDetailDto claimTicket(AuthenticatedUserPrincipal principal, UUID ticketId, Long expectedVersion) {
        return ticketManagementService.claimTicket(principal, ticketId, expectedVersion);
    }

    @Transactional
    public TicketDetailDto updateTicket(AuthenticatedUserPrincipal principal, UUID ticketId, UpdateTicketRequestDto req) {
        return ticketManagementService.updateTicket(principal, ticketId, req);
    }

    @Transactional
    public TicketDetailDto addTicketComment(AuthenticatedUserPrincipal principal, UUID ticketId, AddTicketCommentRequestDto req) {
        return ticketManagementService.addComment(principal, ticketId, req);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ApprovalRequestDto> listApprovals(AuthenticatedUserPrincipal principal, String status, int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<ApprovalRequestEntity> approvalPage = (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status))
                ? approvalRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase(), pageable)
                : approvalRepository.findAllByOrderByCreatedAtDesc(pageable);
        return PagedResponse.of(approvalPage, approvalPage.getContent().stream().map(this::toApprovalDto).toList());
    }

    @Transactional
    public ApprovalRequestDto decideApproval(
            AuthenticatedUserPrincipal principal, UUID approvalId, ApprovalDecisionRequestDto req) {
        String decision = req.getDecision().trim().toUpperCase();
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new ApiException("Decision must be APPROVED or REJECTED.", HttpStatus.BAD_REQUEST);
        }

        ApprovalRequestEntity entity = approvalRepository.findById(approvalId)
                .orElseThrow(() -> new ApiException("Approval request not found.", HttpStatus.NOT_FOUND));

        if (!"PENDING".equals(entity.getStatus())) {
            throw new ApiException("Approval request was already decided (" + entity.getStatus() + ").", HttpStatus.CONFLICT);
        }
        if (req.getExpectedVersion() != null && !req.getExpectedVersion().equals(entity.getVersion())) {
            throw new ApiException("Approval request version conflict.", HttpStatus.CONFLICT);
        }

        entity.setStatus(decision);
        entity.setDecidedByUserId(principal.getUserId());
        entity.setDecidedByName(principal.getFullName());
        entity.setDecisionReason(req.getDecisionReason().trim());
        ApprovalRequestEntity saved = approvalRepository.saveAndFlush(entity);

        ticketAuditService.record(principal, "HIGH_RISK_ACTION_" + decision, "approval:" + approvalId,
                "Reason: " + req.getDecisionReason().trim());
        return toApprovalDto(saved);
    }

    private ApprovalRequestDto toApprovalDto(ApprovalRequestEntity a) {
        CustomerEntity c = a.getCustomerId() != null ? customerRepository.findById(a.getCustomerId()).orElse(null) : null;
        return ApprovalRequestDto.builder()
                .id(a.getId())
                .ticketId(a.getTicketId())
                .conversationId(a.getConversationId())
                .customerName(c != null ? c.getFullName() : "Customer")
                .toolName(a.getToolName())
                .riskLevel(a.getRiskLevel())
                .actionSummary(a.getActionSummary())
                .sanitizedPayload(a.getSanitizedPayload())
                .status(a.getStatus())
                .decidedByName(a.getDecidedByName())
                .decisionReason(a.getDecisionReason())
                .version(a.getVersion())
                .createdAtUtc(a.getCreatedAt() != null ? a.getCreatedAt().toString() : null)
                .updatedAtUtc(a.getUpdatedAt() != null ? a.getUpdatedAt().toString() : null)
                .build();
    }
}
