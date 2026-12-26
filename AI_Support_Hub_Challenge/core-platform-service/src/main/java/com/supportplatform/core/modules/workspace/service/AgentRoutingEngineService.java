package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentSkillDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TicketAssignmentHistoryDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TicketAssignmentResultDto;
import com.supportplatform.core.modules.workspace.entity.AgentTransferHistoryEntity;
import com.supportplatform.core.modules.workspace.entity.SupportTeamEntity;
import com.supportplatform.core.modules.workspace.entity.TeamMemberEntity;
import com.supportplatform.core.modules.workspace.entity.TicketAssignmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.AgentTransferHistoryRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TeamMemberRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketAssignmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Production agent assignment engine supporting:
 * MANUAL, AUTO (Skill + Least-Loaded hybrid), LEAST_LOADED, SKILL_BASED,
 * PRIORITY_BASED, ROUND_ROBIN, REASSIGNMENT, ESCALATION, and atomic CLAIM.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentRoutingEngineService {

    public static final Set<String> VALID_METHODS = Set.of(
            "MANUAL", "AUTO", "LEAST_LOADED", "SKILL_BASED",
            "PRIORITY_BASED", "ROUND_ROBIN", "REASSIGNMENT", "ESCALATION");

    private final TicketRepository ticketRepository;
    private final TicketAssignmentRepository assignmentRepository;
    private final AgentWorkloadRepository workloadRepository;
    private final AgentTransferHistoryRepository transferHistoryRepository;
    private final TenantUserRepository userRepository;
    private final AgentProfileAndPresenceService agentService;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;

    @Autowired(required = false)
    private SupportTeamRepository supportTeamRepository;

    @Autowired(required = false)
    private TeamMemberRepository teamMemberRepository;

    public record RoutingCandidate(AgentRosterItemDto agent, double score, String reason) {
    }

    @Transactional
    public TicketAssignmentResultDto assignTicket(
            UUID ticketId,
            RouteTicketRequest request,
            AuthenticatedUserPrincipal actor) {
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
        if ("RESOLVED".equalsIgnoreCase(ticket.getStatus()) || "CLOSED".equalsIgnoreCase(ticket.getStatus())) {
            throw new ApiException("Cannot assign a resolved or closed ticket.", HttpStatus.BAD_REQUEST);
        }

        String method = request.getMethod() == null || request.getMethod().isBlank()
                ? "AUTO"
                : request.getMethod().trim().toUpperCase(Locale.ROOT);
        if (!VALID_METHODS.contains(method)) {
            throw new ApiException("Unsupported assignment method: " + method, HttpStatus.BAD_REQUEST);
        }

        Instant now = Instant.now();
        List<AgentRosterItemDto> roster = agentService.listAgentRoster();
        UUID previousAgentId = ticket.getAssignedAgentId();
        UUID effectiveTeamId = request.getTargetTeamId() != null
                ? request.getTargetTeamId()
                : resolveMatchingTeamId(ticket);

        RoutingCandidate selected;
        if ("MANUAL".equals(method) || ("REASSIGNMENT".equals(method) && request.getTargetAgentId() != null)
                || ("ESCALATION".equals(method) && request.getTargetAgentId() != null)) {
            if (request.getTargetAgentId() == null) {
                throw new ApiException("targetAgentId is required for " + method + " assignment.", HttpStatus.BAD_REQUEST);
            }
            AgentRosterItemDto target = roster.stream()
                    .filter(a -> a.getUserId().equals(request.getTargetAgentId()))
                    .findFirst()
                    .orElseThrow(() -> new ApiException("Target agent is not an active support user.", HttpStatus.NOT_FOUND));
            selected = new RoutingCandidate(target, 100.0, method + " assignment selected " + target.getFullName());
        } else {
            List<AgentRosterItemDto> candidateRoster = filterRosterByTeam(roster, effectiveTeamId);
            String effectiveMethod = resolveTeamStrategyIfAuto(method, effectiveTeamId);
            Optional<RoutingCandidate> best = selectBestCandidateForTicket(
                    candidateRoster, ticket.getCategoryCode(), ticket.getPriority(), effectiveMethod, previousAgentId);
            if (best.isEmpty()) {
                boolean updatedTeam = false;
                if (effectiveTeamId != null && ticket.getSupportTeamId() == null) {
                    ticket.setSupportTeamId(effectiveTeamId);
                    updatedTeam = true;
                }
                if (ticket.getQueuedAt() == null) {
                    ticket.setQueuedAt(now);
                    updatedTeam = true;
                }
                if (updatedTeam) {
                    ticketRepository.save(ticket);
                }
                return TicketAssignmentResultDto.builder()
                        .ticketId(ticket.getId())
                        .ticketNumber(ticket.getTicketNumber())
                        .assignedTeamId(effectiveTeamId)
                        .assignmentMethod(effectiveMethod)
                        .routingScore(0.0)
                        .routingReason("No eligible agent is currently available within team shift and capacity limits; ticket queued.")
                        .queuedWaitingForAgent(true)
                        .status(ticket.getStatus())
                        .build();
            }
            selected = best.get();
        }

        UUID targetAgentId = selected.agent().getUserId();
        boolean capacityBypass = "MANUAL".equals(method) || "ESCALATION".equals(method);
        if (!capacityBypass) {
            int acquired = workloadRepository.incrementTicketLoadIfUnderLimit(
                    targetAgentId, selected.agent().getMaxConcurrentTickets(), now);
            if (acquired == 0) {
                throw new ApiException(
                        "Selected agent reached maximum concurrent ticket limit concurrently; please retry routing.",
                        HttpStatus.CONFLICT);
            }
        } else {
            agentService.ensureWorkload(targetAgentId);
            workloadRepository.incrementTicketLoadIfUnderLimit(targetAgentId, 1000, now);
        }

        String nextStatus = computeAssignedTicketStatus(ticket.getStatus());
        int updated = ticketRepository.atomicAssignWithVersion(
                ticket.getId(),
                ticket.getVersion(),
                targetAgentId,
                effectiveTeamId,
                nextStatus,
                method,
                now);
        if (updated == 0) {
            workloadRepository.decrementTicketLoad(targetAgentId, now);
            throw new ApiException(
                    "Ticket was modified concurrently by another user. Refresh and retry.",
                    HttpStatus.CONFLICT);
        }

        if (previousAgentId != null && !previousAgentId.equals(targetAgentId)) {
            workloadRepository.decrementTicketLoad(previousAgentId, now);
        }

        assignmentRepository.deactivateActiveForTicket(ticket.getId(), now);
        long waitSeconds = computeQueueWaitSeconds(ticket.getQueuedAt(), ticket.getCreatedAt(), now);
        assignmentRepository.save(TicketAssignmentEntity.builder()
                .ticketId(ticket.getId())
                .assignedAgentId(targetAgentId)
                .assignedTeamId(request.getTargetTeamId() != null ? request.getTargetTeamId() : ticket.getSupportTeamId())
                .assignedByUserId(actor != null ? actor.getUserId() : null)
                .assignmentMethod(method)
                .routingScore(BigDecimal.valueOf(selected.score()).setScale(2, RoundingMode.HALF_UP))
                .routingReason(request.getReason() != null && !request.getReason().isBlank()
                        ? request.getReason().trim() + " (" + selected.reason() + ")"
                        : selected.reason())
                .queueWaitSeconds(waitSeconds)
                .active(true)
                .assignedAt(now)
                .build());

        if (previousAgentId != null || "ESCALATION".equals(method) || "REASSIGNMENT".equals(method)) {
            transferHistoryRepository.save(AgentTransferHistoryEntity.builder()
                    .conversationId(ticket.getConversationId())
                    .ticketId(ticket.getId())
                    .fromOwnerType(previousAgentId != null ? "HUMAN" : "AI")
                    .fromAgentId(previousAgentId)
                    .toOwnerType("HUMAN")
                    .toAgentId(targetAgentId)
                    .transferType("ESCALATION".equals(method) ? "ESCALATION" : "REASSIGN")
                    .reason(request.getReason() != null ? request.getReason() : selected.reason())
                    .actorUserId(actor != null ? actor.getUserId() : null)
                    .build());
        }

        if (!nextStatus.equalsIgnoreCase(ticket.getStatus())) {
            historyService.recordStatusTransition(
                    ticket.getId(), ticket.getStatus(), nextStatus, actor, method + " ticket assignment");
        }
        historyService.recordActivity(
                ticket.getId(),
                "TICKET_ROUTED",
                actor,
                "Assigned to " + selected.agent().getFullName() + " via " + method + " (" + selected.reason() + ")",
                null);
        auditService.record(
                actor,
                "TICKET_ROUTED_" + method,
                "ticket:" + ticket.getTicketNumber(),
                "agent=" + selected.agent().getEmail() + ", score=" + selected.score());

        return TicketAssignmentResultDto.builder()
                .ticketId(ticket.getId())
                .ticketNumber(ticket.getTicketNumber())
                .assignedAgentId(targetAgentId)
                .assignedAgentName(selected.agent().getFullName())
                .assignedTeamId(request.getTargetTeamId() != null ? request.getTargetTeamId() : ticket.getSupportTeamId())
                .assignmentMethod(method)
                .routingScore(selected.score())
                .routingReason(selected.reason())
                .queueWaitSeconds(waitSeconds)
                .queuedWaitingForAgent(false)
                .status(nextStatus)
                .assignedAt(now)
                .build();
    }

    @Transactional
    public TicketAssignmentResultDto claimUnassignedTicket(UUID ticketId, AuthenticatedUserPrincipal actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new ApiException("Authenticated staff session required to claim tickets.", HttpStatus.UNAUTHORIZED);
        }
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
        AgentRosterItemDto agent = agentService.getAgentRosterItem(actor.getUserId());
        Instant now = Instant.now();

        int loadAcquired = workloadRepository.incrementTicketLoadIfUnderLimit(
                agent.getUserId(), agent.getMaxConcurrentTickets(), now);
        if (loadAcquired == 0) {
            throw new ApiException(
                    "You have reached your maximum concurrent ticket limit (" + agent.getMaxConcurrentTickets() + ").",
                    HttpStatus.CONFLICT);
        }

        String nextStatus = computeAssignedTicketStatus(ticket.getStatus());
        int claimed = ticketRepository.claimUnassignedTicket(
                ticketId, agent.getUserId(), null, nextStatus, "CLAIM", now);
        if (claimed == 0) {
            workloadRepository.decrementTicketLoad(agent.getUserId(), now);
            throw new ApiException(
                    "Ticket has already been claimed by another agent or is closed.",
                    HttpStatus.CONFLICT);
        }

        assignmentRepository.deactivateActiveForTicket(ticketId, now);
        long waitSeconds = computeQueueWaitSeconds(ticket.getQueuedAt(), ticket.getCreatedAt(), now);
        assignmentRepository.save(TicketAssignmentEntity.builder()
                .ticketId(ticketId)
                .assignedAgentId(agent.getUserId())
                .assignedByUserId(agent.getUserId())
                .assignmentMethod("CLAIM")
                .routingScore(BigDecimal.valueOf(100.00))
                .routingReason("Atomic self-claim by " + agent.getFullName())
                .queueWaitSeconds(waitSeconds)
                .active(true)
                .assignedAt(now)
                .build());

        historyService.recordStatusTransition(ticketId, ticket.getStatus(), nextStatus, actor, "Agent self-claim");
        historyService.recordActivity(ticketId, "TICKET_CLAIMED", actor, "Claimed atomically by " + agent.getFullName(), null);
        auditService.record(actor, "TICKET_CLAIMED", "ticket:" + ticket.getTicketNumber(), "agent=" + agent.getEmail());

        return TicketAssignmentResultDto.builder()
                .ticketId(ticket.getId())
                .ticketNumber(ticket.getTicketNumber())
                .assignedAgentId(agent.getUserId())
                .assignedAgentName(agent.getFullName())
                .assignmentMethod("CLAIM")
                .routingScore(100.0)
                .routingReason("Claimed atomically by " + agent.getFullName())
                .queueWaitSeconds(waitSeconds)
                .queuedWaitingForAgent(false)
                .status(nextStatus)
                .assignedAt(now)
                .build();
    }

    @Transactional(readOnly = true)
    public List<TicketAssignmentHistoryDto> listTicketAssignments(UUID ticketId) {
        List<TicketAssignmentEntity> entries = assignmentRepository.findByTicketIdOrderByAssignedAtDesc(ticketId);
        Set<UUID> userIds = entries.stream()
                .map(TicketAssignmentEntity::getAssignedAgentId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, String> names = userIds.isEmpty() ? Map.of() : userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(u -> u.getId(), u -> u.getFullName()));
        return entries.stream().map(e -> TicketAssignmentHistoryDto.builder()
                .id(e.getId())
                .ticketId(e.getTicketId())
                .assignedAgentId(e.getAssignedAgentId())
                .assignedAgentName(e.getAssignedAgentId() != null ? names.getOrDefault(e.getAssignedAgentId(), "Agent") : null)
                .assignedTeamId(e.getAssignedTeamId())
                .assignedByUserId(e.getAssignedByUserId())
                .assignmentMethod(e.getAssignmentMethod())
                .routingScore(e.getRoutingScore())
                .routingReason(e.getRoutingReason())
                .queueWaitSeconds(e.getQueueWaitSeconds() != null ? e.getQueueWaitSeconds() : 0L)
                .active(Boolean.TRUE.equals(e.getActive()))
                .assignedAt(e.getAssignedAt())
                .unassignedAt(e.getUnassignedAt())
                .build()).toList();
    }

    /**
     * Pure deterministic candidate selection used across ticket routing and live conversation handoff.
     */
    public Optional<RoutingCandidate> selectBestCandidateForTicket(
            List<AgentRosterItemDto> roster,
            String categoryCode,
            String priority,
            String method,
            UUID excludeAgentId) {
        String normalizedCategory = categoryCode == null ? "GENERAL" : categoryCode.trim().toUpperCase(Locale.ROOT);
        String normalizedPriority = priority == null ? "MEDIUM" : priority.trim().toUpperCase(Locale.ROOT);
        String normalizedMethod = method == null ? "AUTO" : method.trim().toUpperCase(Locale.ROOT);

        List<AgentRosterItemDto> eligible = roster.stream()
                .filter(AgentRosterItemDto::isEligibleForAutoRoute)
                .filter(a -> excludeAgentId == null || !a.getUserId().equals(excludeAgentId))
                .toList();
        if (eligible.isEmpty()) {
            return Optional.empty();
        }

        if ("SKILL_BASED".equals(normalizedMethod)) {
            List<AgentRosterItemDto> specialists = eligible.stream()
                    .filter(a -> hasSkill(a, normalizedCategory))
                    .toList();
            List<AgentRosterItemDto> pool = specialists.isEmpty() ? eligible : specialists;
            return pool.stream()
                    .map(a -> scoreCandidate(a, normalizedCategory, normalizedPriority, normalizedMethod))
                    .max(Comparator.comparingDouble(RoutingCandidate::score)
                            .thenComparing(c -> -c.agent().getActiveTicketCount()));
        }

        if ("LEAST_LOADED".equals(normalizedMethod)) {
            return eligible.stream()
                    .min(Comparator.comparingInt(AgentRosterItemDto::getActiveTicketCount)
                            .thenComparingInt(AgentRosterItemDto::getActiveConversationCount)
                            .thenComparing(AgentRosterItemDto::getFullName))
                    .map(a -> new RoutingCandidate(
                            a,
                            Math.max(10.0, 100.0 - (a.getActiveTicketCount() * 12.0)),
                            "Least loaded (" + a.getActiveTicketCount() + "/" + a.getMaxConcurrentTickets() + " active tickets)"));
        }

        if ("ROUND_ROBIN".equals(normalizedMethod)) {
            return eligible.stream()
                    .min(Comparator.comparingLong(AgentRosterItemDto::getRoundRobinSeq)
                            .thenComparing(AgentRosterItemDto::getLastAssignedAt,
                                    Comparator.nullsFirst(Comparator.naturalOrder()))
                            .thenComparing(a -> a.getUserId().toString()))
                    .map(a -> new RoutingCandidate(
                            a,
                            80.0,
                            "Round robin rotation (seq=" + a.getRoundRobinSeq() + ", active=" + a.getActiveTicketCount() + ")"));
        }

        // Default production hybrid: AUTO & PRIORITY_BASED combine Skill Match + Least-Loaded + Priority Seniority
        return eligible.stream()
                .map(a -> scoreCandidate(a, normalizedCategory, normalizedPriority, normalizedMethod))
                .max(Comparator.comparingDouble(RoutingCandidate::score));
    }

    public Optional<RoutingCandidate> selectBestCandidateForConversation(
            List<AgentRosterItemDto> roster,
            String categoryCode,
            String priority,
            UUID excludeAgentId) {
        List<AgentRosterItemDto> eligible = roster.stream()
                .filter(AgentRosterItemDto::isOnline)
                .filter(a -> "AVAILABLE".equalsIgnoreCase(a.getAvailabilityStatus()))
                .filter(AgentRosterItemDto::isWithinShift)
                .filter(AgentRosterItemDto::isAutoAcceptEnabled)
                .filter(a -> a.getActiveConversationCount() < a.getMaxConcurrentConversations())
                .filter(a -> excludeAgentId == null || !a.getUserId().equals(excludeAgentId))
                .toList();
        if (eligible.isEmpty()) {
            return Optional.empty();
        }
        String cat = categoryCode == null ? "GENERAL" : categoryCode.trim().toUpperCase(Locale.ROOT);
        String prio = priority == null ? "HIGH" : priority.trim().toUpperCase(Locale.ROOT);
        return eligible.stream()
                .map(a -> scoreCandidate(a, cat, prio, "AUTO"))
                .max(Comparator.comparingDouble(RoutingCandidate::score));
    }

    public int estimateWaitMinutes(List<AgentRosterItemDto> roster, long queuedCount) {
        long busyOrOnlineCount = roster.stream()
                .filter(a -> a.isOnline() && a.isWithinShift() && !"OFFLINE".equalsIgnoreCase(a.getAvailabilityStatus()))
                .count();
        if (busyOrOnlineCount == 0) {
            return 15;
        }
        return (int) Math.max(2, Math.min(30, ((queuedCount + 1) * 3L) / busyOrOnlineCount + 2));
    }

    private RoutingCandidate scoreCandidate(
            AgentRosterItemDto agent,
            String categoryCode,
            String priority,
            String method) {
        int skillProf = skillProficiency(agent, categoryCode);
        boolean primary = hasPrimarySkill(agent, categoryCode);
        int freeCapacity = Math.max(0, agent.getMaxConcurrentTickets() - agent.getActiveTicketCount());
        double loadRatio = agent.getMaxConcurrentTickets() > 0
                ? (double) agent.getActiveTicketCount() / agent.getMaxConcurrentTickets()
                : 1.0;

        double skillScore = skillProf > 0 ? (35.0 + skillProf * 6.0 + (primary ? 8.0 : 0.0)) : 5.0;
        double loadScore = (1.0 - loadRatio) * 40.0 + freeCapacity * 2.0;
        double priorityBonus = 0.0;
        if ("CRITICAL".equals(priority) || "HIGH".equals(priority) || "PRIORITY_BASED".equals(method)) {
            if ("SUPERVISOR".equalsIgnoreCase(agent.getRoleCode()) || "SUPPORT_MANAGER".equalsIgnoreCase(agent.getRoleCode())) {
                priorityBonus = 15.0;
            } else if (primary) {
                priorityBonus = 10.0;
            }
        }
        double weightBonus = (agent.getRoutingWeight() - 100) * 0.05;
        double total = Math.round((skillScore + loadScore + priorityBonus + weightBonus) * 100.0) / 100.0;

        String reason = String.format(
                "%s skill=%s(p=%d), load=%d/%d, score=%.1f",
                method,
                skillProf > 0 ? categoryCode : "GENERAL",
                skillProf,
                agent.getActiveTicketCount(),
                agent.getMaxConcurrentTickets(),
                total);
        return new RoutingCandidate(agent, total, reason);
    }

    private boolean hasSkill(AgentRosterItemDto agent, String skillCode) {
        return agent.getSkills() != null && agent.getSkills().stream()
                .anyMatch(s -> skillCode.equalsIgnoreCase(s.getSkillCode()));
    }

    private boolean hasPrimarySkill(AgentRosterItemDto agent, String skillCode) {
        return agent.getSkills() != null && agent.getSkills().stream()
                .anyMatch(s -> skillCode.equalsIgnoreCase(s.getSkillCode()) && Boolean.TRUE.equals(s.getPrimarySkill()));
    }

    private int skillProficiency(AgentRosterItemDto agent, String skillCode) {
        if (agent.getSkills() == null) {
            return 0;
        }
        return agent.getSkills().stream()
                .filter(s -> skillCode.equalsIgnoreCase(s.getSkillCode()))
                .mapToInt(s -> s.getProficiencyLevel() != null ? s.getProficiencyLevel() : 3)
                .max()
                .orElse(0);
    }

    private String computeAssignedTicketStatus(String currentStatus) {
        if (currentStatus == null || "NEW".equalsIgnoreCase(currentStatus) || "OPEN".equalsIgnoreCase(currentStatus)) {
            return "ASSIGNED";
        }
        return currentStatus;
    }

    private long computeQueueWaitSeconds(Instant queuedAt, Instant createdAt, Instant now) {
        Instant baseline = queuedAt != null ? queuedAt : createdAt;
        if (baseline == null || now.isBefore(baseline)) {
            return 0L;
        }
        return Duration.between(baseline, now).getSeconds();
    }

    @Transactional
    public void autoRouteOnTicketCreation(TicketEntity ticket, AuthenticatedUserPrincipal actor) {
        if (ticket == null || ticket.getAssignedAgentId() != null) {
            return;
        }
        try {
            UUID matchedTeamId = resolveMatchingTeamId(ticket);
            if (matchedTeamId != null && ticket.getSupportTeamId() == null) {
                ticket.setSupportTeamId(matchedTeamId);
                ticket = ticketRepository.saveAndFlush(ticket);
            }
            RouteTicketRequest req = new RouteTicketRequest();
            req.setMethod("AUTO");
            req.setTargetTeamId(matchedTeamId);
            req.setReason("Automated Phase 5 category & team routing on ticket creation");
            assignTicket(ticket.getId(), req, actor);
        } catch (Exception ex) {
            log.debug("Auto-route on ticket creation skipped for {}: {}", ticket.getTicketNumber(), ex.getMessage());
        }
    }

    private UUID resolveMatchingTeamId(TicketEntity ticket) {
        if (ticket.getSupportTeamId() != null) {
            return ticket.getSupportTeamId();
        }
        if (supportTeamRepository == null) {
            return null;
        }
        String category = ticket.getCategoryCode() != null
                ? ticket.getCategoryCode().trim().toUpperCase(Locale.ROOT)
                : "";
        List<SupportTeamEntity> teams = supportTeamRepository.findAllByOrderByNameAsc();
        if (!category.isBlank()) {
            for (SupportTeamEntity t : teams) {
                if (t.getCategoryCodes() != null && !t.getCategoryCodes().isBlank()) {
                    for (String code : t.getCategoryCodes().toUpperCase(Locale.ROOT).split(",")) {
                        if (code.trim().equals(category)) {
                            return t.getId();
                        }
                    }
                }
            }
        }
        return teams.stream()
                .filter(t -> t.getDepartmentId().equals(ticket.getDepartmentId()))
                .map(SupportTeamEntity::getId)
                .findFirst()
                .orElse(null);
    }

    private List<AgentRosterItemDto> filterRosterByTeam(List<AgentRosterItemDto> roster, UUID teamId) {
        if (teamId == null || teamMemberRepository == null) {
            return roster;
        }
        Set<UUID> memberIds = teamMemberRepository.findByTeamId(teamId).stream()
                .map(TeamMemberEntity::getAgentId)
                .collect(Collectors.toSet());
        if (memberIds.isEmpty()) {
            return roster;
        }
        return roster.stream()
                .filter(a -> memberIds.contains(a.getUserId()))
                .toList();
    }

    private String resolveTeamStrategyIfAuto(String requestedMethod, UUID teamId) {
        if (!"AUTO".equalsIgnoreCase(requestedMethod) || teamId == null || supportTeamRepository == null) {
            return requestedMethod;
        }
        return supportTeamRepository.findById(teamId)
                .map(t -> {
                    String s = t.getRoutingStrategy();
                    if (s == null || s.isBlank()) return requestedMethod;
                    if ("SKILL_MATCH".equalsIgnoreCase(s)) return "SKILL_BASED";
                    return s.trim().toUpperCase(Locale.ROOT);
                })
                .orElse(requestedMethod);
    }
}
