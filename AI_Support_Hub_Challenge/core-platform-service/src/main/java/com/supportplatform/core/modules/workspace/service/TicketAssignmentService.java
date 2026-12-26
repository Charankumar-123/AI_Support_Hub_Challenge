package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.AssignableAgentDto;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Handles ticket ownership assignment, self-claim, and least-loaded agent directory lookups.
 */
@Service
@RequiredArgsConstructor
public class TicketAssignmentService {

    private static final Set<String> ASSIGNABLE_ROLES = Set.of(
            "SUPPORT_AGENT", "SUPERVISOR", "SUPPORT_MANAGER", "ORG_ADMIN");

    private final TenantUserRepository userRepository;
    private final TicketRepository ticketRepository;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;

    @Transactional(readOnly = true)
    public List<AssignableAgentDto> listAssignableAgents() {
        List<TenantUserEntity> users = userRepository.findByStatusAndRoleCodeInOrderByFullNameAsc(
                "ACTIVE", ASSIGNABLE_ROLES);
        if (users.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = users.stream().map(TenantUserEntity::getId).toList();
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : ticketRepository.countActiveByAssignedAgentIdIn(ids)) {
            if (row != null && row.length >= 2 && row[0] instanceof UUID id && row[1] instanceof Number n) {
                counts.put(id, n.longValue());
            }
        }
        return users.stream()
                .map(u -> AssignableAgentDto.builder()
                        .id(u.getId())
                        .fullName(u.getFullName())
                        .email(u.getEmail())
                        .roleCode(u.getRoleCode())
                        .activeTicketCount(counts.getOrDefault(u.getId(), 0L))
                        .build())
                .sorted(Comparator.comparingLong(AssignableAgentDto::getActiveTicketCount)
                        .thenComparing(AssignableAgentDto::getFullName))
                .toList();
    }

    @Transactional
    public TicketEntity assignTicket(
            AuthenticatedUserPrincipal actor,
            TicketEntity ticket,
            UUID targetAgentId,
            Long expectedVersion,
            String reason) {
        if (expectedVersion != null && !expectedVersion.equals(ticket.getVersion())) {
            throw new ApiException("Ticket version conflict. Please refresh.", HttpStatus.CONFLICT);
        }
        TenantUserEntity assignee = userRepository.findById(targetAgentId)
                .filter(u -> "ACTIVE".equalsIgnoreCase(u.getStatus()))
                .orElseThrow(() -> new ApiException("Active support agent not found.", HttpStatus.BAD_REQUEST));

        String previousStatus = ticket.getStatus();
        ticket.setAssignedAgentId(assignee.getId());
        if (ticket.getAssignedAt() == null) {
            ticket.setAssignedAt(Instant.now());
        }
        if ("NEW".equalsIgnoreCase(previousStatus) || "OPEN".equalsIgnoreCase(previousStatus)) {
            ticket.setStatus("ASSIGNED");
        }
        TicketEntity saved = ticketRepository.saveAndFlush(ticket);

        if (!saved.getStatus().equalsIgnoreCase(previousStatus)) {
            historyService.recordStatusTransition(
                    saved.getId(),
                    previousStatus,
                    saved.getStatus(),
                    actor,
                    reason != null && !reason.isBlank() ? reason : "Assigned to " + assignee.getFullName());
        }
        historyService.recordActivity(
                saved.getId(),
                "ASSIGNED",
                actor,
                "Assigned ticket to " + assignee.getFullName() + " (" + assignee.getRoleCode() + ")",
                "{\"assignedAgentId\":\"" + assignee.getId() + "\"}");
        auditService.record(actor, "TICKET_ASSIGNED", saved.getTicketNumber(), "Assigned to " + assignee.getEmail());
        return saved;
    }
}
