package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TeamMemberRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TeamMemberSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TenantTeamDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.UpsertTeamRequestDto;
import com.supportplatform.core.modules.workspace.entity.AgentAvailabilityEntity;
import com.supportplatform.core.modules.workspace.entity.AgentPresenceEntity;
import com.supportplatform.core.modules.workspace.entity.AgentProfileEntity;
import com.supportplatform.core.modules.workspace.entity.AgentWorkloadEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.SupportTeamEntity;
import com.supportplatform.core.modules.workspace.entity.TeamMemberEntity;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.repository.AgentAvailabilityRepository;
import com.supportplatform.core.modules.workspace.repository.AgentPresenceRepository;
import com.supportplatform.core.modules.workspace.repository.AgentProfileRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TeamMemberRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Phase 4 Tenant-Scoped Support Team, Supervisor & Member Management Service.
 */
@Service
@RequiredArgsConstructor
public class TenantTeamService {

    private final SupportTeamRepository teamRepository;
    private final DepartmentRepository departmentRepository;
    private final TeamMemberRepository memberRepository;
    private final TenantUserRepository userRepository;
    private final AgentAvailabilityRepository availabilityRepository;
    private final AgentPresenceRepository presenceRepository;
    private final AgentWorkloadRepository workloadRepository;
    private final AgentProfileRepository profileRepository;
    private final TicketRepository ticketRepository;
    private final TenantAuditLogRepository auditLogRepository;

    @Transactional(readOnly = true)
    public List<TenantTeamDetailDto> listTeams(AuthenticatedUserPrincipal principal) {
        List<SupportTeamEntity> teams = teamRepository.findAllByOrderByNameAsc();
        Map<UUID, DepartmentEntity> depts = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(DepartmentEntity::getId, Function.identity()));
        List<UUID> teamIds = teams.stream().map(SupportTeamEntity::getId).toList();
        Map<UUID, List<TeamMemberEntity>> membersByTeam = teamIds.isEmpty()
                ? Map.of()
                : memberRepository.findByTeamIdIn(teamIds).stream()
                        .collect(Collectors.groupingBy(TeamMemberEntity::getTeamId));

        return teams.stream()
                .map(t -> toTeamDetailDto(
                        principal.getOrganizationId(),
                        t,
                        depts.get(t.getDepartmentId()),
                        membersByTeam.getOrDefault(t.getId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public TenantTeamDetailDto getTeamDetail(AuthenticatedUserPrincipal principal, UUID teamId) {
        SupportTeamEntity team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException("Support team not found.", HttpStatus.NOT_FOUND));
        DepartmentEntity dept = departmentRepository.findById(team.getDepartmentId()).orElse(null);
        List<TeamMemberEntity> members = memberRepository.findByTeamId(team.getId());
        return toTeamDetailDto(principal.getOrganizationId(), team, dept, members);
    }

    @Transactional
    public TenantTeamDetailDto createTeam(AuthenticatedUserPrincipal principal, UpsertTeamRequestDto req) {
        DepartmentEntity dept = departmentRepository.findById(req.getDepartmentId())
                .orElseThrow(() -> new ApiException("Department not found.", HttpStatus.NOT_FOUND));
        if (req.getSupervisorId() != null) {
            validateSupervisorCandidate(req.getSupervisorId());
        }
        String strategy = normalizeStrategy(req.getRoutingStrategy());
        SupportTeamEntity saved = teamRepository.save(SupportTeamEntity.builder()
                .id(UUID.randomUUID())
                .departmentId(dept.getId())
                .name(req.getName().trim())
                .routingStrategy(strategy)
                .supervisorId(req.getSupervisorId())
                .description(req.getDescription() != null ? req.getDescription().trim() : null)
                .categoryCodes(req.getCategoryCodes() != null ? req.getCategoryCodes().trim().toUpperCase(Locale.ROOT) : null)
                .build());
        writeAuditLog(principal, "SUPPORT_TEAM_CREATED", "team:" + saved.getName(),
                "strategy=" + strategy + ", categories=" + saved.getCategoryCodes());
        return toTeamDetailDto(principal.getOrganizationId(), saved, dept, List.of());
    }

    @Transactional
    public TenantTeamDetailDto updateTeam(
            AuthenticatedUserPrincipal principal, UUID teamId, UpsertTeamRequestDto req) {
        SupportTeamEntity team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException("Support team not found.", HttpStatus.NOT_FOUND));
        DepartmentEntity dept = departmentRepository.findById(req.getDepartmentId())
                .orElseThrow(() -> new ApiException("Department not found.", HttpStatus.NOT_FOUND));
        if (req.getSupervisorId() != null) {
            validateSupervisorCandidate(req.getSupervisorId());
        }
        team.setDepartmentId(dept.getId());
        team.setName(req.getName().trim());
        team.setRoutingStrategy(normalizeStrategy(req.getRoutingStrategy()));
        team.setSupervisorId(req.getSupervisorId());
        team.setDescription(req.getDescription() != null ? req.getDescription().trim() : null);
        team.setCategoryCodes(req.getCategoryCodes() != null ? req.getCategoryCodes().trim().toUpperCase(Locale.ROOT) : null);
        SupportTeamEntity saved = teamRepository.save(team);

        writeAuditLog(principal, "SUPPORT_TEAM_UPDATED", "team:" + saved.getName(),
                "strategy=" + saved.getRoutingStrategy() + ", supervisorId=" + saved.getSupervisorId());
        return toTeamDetailDto(principal.getOrganizationId(), saved, dept, memberRepository.findByTeamId(saved.getId()));
    }

    @Transactional
    public TenantTeamDetailDto addMember(
            AuthenticatedUserPrincipal principal, UUID teamId, TeamMemberRequestDto req) {
        SupportTeamEntity team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException("Support team not found.", HttpStatus.NOT_FOUND));
        TenantUserEntity user = userRepository.findById(req.getAgentId())
                .orElseThrow(() -> new ApiException("Agent not found in this organization.", HttpStatus.NOT_FOUND));
        if ("DEACTIVATED".equalsIgnoreCase(user.getStatus())) {
            throw new ApiException("Cannot add a deactivated user to a support team.", HttpStatus.CONFLICT);
        }

        Optional<TeamMemberEntity> existing = memberRepository.findByTeamIdAndAgentId(team.getId(), user.getId());
        if (existing.isEmpty()) {
            memberRepository.save(TeamMemberEntity.builder()
                    .teamId(team.getId())
                    .agentId(user.getId())
                    .isLead(Boolean.TRUE.equals(req.getIsLead()))
                    .build());
        } else if (req.getIsLead() != null) {
            existing.get().setIsLead(req.getIsLead());
            memberRepository.save(existing.get());
        }
        if (user.getPrimaryTeamId() == null) {
            user.setPrimaryTeamId(team.getId());
            userRepository.save(user);
        }

        writeAuditLog(principal, "TEAM_MEMBER_ADDED", "team:" + team.getName(), "agent=" + user.getEmail());
        DepartmentEntity dept = departmentRepository.findById(team.getDepartmentId()).orElse(null);
        return toTeamDetailDto(principal.getOrganizationId(), team, dept, memberRepository.findByTeamId(team.getId()));
    }

    @Transactional
    public TenantTeamDetailDto removeMember(AuthenticatedUserPrincipal principal, UUID teamId, UUID agentId) {
        SupportTeamEntity team = teamRepository.findById(teamId)
                .orElseThrow(() -> new ApiException("Support team not found.", HttpStatus.NOT_FOUND));
        memberRepository.deleteByTeamIdAndAgentId(team.getId(), agentId);
        memberRepository.flush();
        userRepository.findById(agentId).ifPresent(u -> {
            if (team.getId().equals(u.getPrimaryTeamId())) {
                u.setPrimaryTeamId(null);
                userRepository.save(u);
            }
        });
        writeAuditLog(principal, "TEAM_MEMBER_REMOVED", "team:" + team.getName(), "agentId=" + agentId);
        DepartmentEntity dept = departmentRepository.findById(team.getDepartmentId()).orElse(null);
        return toTeamDetailDto(principal.getOrganizationId(), team, dept, memberRepository.findByTeamId(team.getId()));
    }

    private void validateSupervisorCandidate(UUID userId) {
        TenantUserEntity sup = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Supervisor user not found in organization.", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(sup.getStatus()) && !"PENDING_INVITE".equalsIgnoreCase(sup.getStatus())) {
            throw new ApiException("Assigned supervisor account is not active.", HttpStatus.CONFLICT);
        }
    }

    private String normalizeStrategy(String raw) {
        String s = raw == null ? "LEAST_LOADED" : raw.trim().toUpperCase(Locale.ROOT);
        if ("SKILL_MATCH".equals(s)) return "SKILL_BASED";
        return s;
    }

    private TenantTeamDetailDto toTeamDetailDto(
            UUID orgId,
            SupportTeamEntity team,
            DepartmentEntity dept,
            List<TeamMemberEntity> memberRows) {
        List<UUID> agentIds = memberRows.stream().map(TeamMemberEntity::getAgentId).toList();
        Map<UUID, TenantUserEntity> users = agentIds.isEmpty() ? Map.of() : userRepository.findAllById(agentIds).stream()
                .collect(Collectors.toMap(TenantUserEntity::getId, Function.identity()));
        Map<UUID, AgentAvailabilityEntity> avails = agentIds.isEmpty() ? Map.of() : availabilityRepository.findByUserIdIn(agentIds).stream()
                .collect(Collectors.toMap(AgentAvailabilityEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentPresenceEntity> presences = agentIds.isEmpty() ? Map.of() : presenceRepository.findByUserIdIn(agentIds).stream()
                .collect(Collectors.toMap(AgentPresenceEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentWorkloadEntity> workloads = agentIds.isEmpty() ? Map.of() : workloadRepository.findByUserIdIn(agentIds).stream()
                .collect(Collectors.toMap(AgentWorkloadEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentProfileEntity> profiles = agentIds.isEmpty() ? Map.of() : profileRepository.findByUserIdIn(agentIds).stream()
                .collect(Collectors.toMap(AgentProfileEntity::getUserId, Function.identity(), (a, b) -> a));

        List<TeamMemberSummaryDto> members = memberRows.stream()
                .map(row -> {
                    TenantUserEntity u = users.get(row.getAgentId());
                    if (u == null) return null;
                    AgentAvailabilityEntity av = avails.get(u.getId());
                    AgentPresenceEntity pr = presences.get(u.getId());
                    AgentWorkloadEntity wl = workloads.get(u.getId());
                    AgentProfileEntity pf = profiles.get(u.getId());
                    return TeamMemberSummaryDto.builder()
                            .agentId(u.getId())
                            .employeeCode(u.getEmployeeCode())
                            .fullName(u.getFullName())
                            .email(u.getEmail())
                            .roleCode(u.getRoleCode())
                            .availabilityStatus(av != null ? av.getStatus() : "OFFLINE")
                            .online(pr != null && Boolean.TRUE.equals(pr.getOnline()))
                            .isLead(Boolean.TRUE.equals(row.getIsLead()))
                            .activeTicketCount(wl != null && wl.getActiveTicketCount() != null ? wl.getActiveTicketCount() : 0)
                            .maxConcurrentTickets(pf != null && pf.getMaxConcurrentTickets() != null ? pf.getMaxConcurrentTickets() : 5)
                            .joinedAtUtc(row.getJoinedAt() != null ? row.getJoinedAt().toString() : null)
                            .build();
                })
                .filter(m -> m != null)
                .toList();

        int availableCount = (int) members.stream()
                .filter(m -> "AVAILABLE".equalsIgnoreCase(m.getAvailabilityStatus()) && m.isOnline())
                .count();
        String supervisorName = team.getSupervisorId() != null
                ? userRepository.findById(team.getSupervisorId()).map(TenantUserEntity::getFullName).orElse(null)
                : null;
        int openTickets = (int) ticketRepository.countBySupportTeamIdAndStatusNotIn(
                team.getId(), List.of("RESOLVED", "CLOSED"));

        return TenantTeamDetailDto.builder()
                .id(team.getId())
                .organizationId(orgId)
                .departmentId(team.getDepartmentId())
                .departmentName(dept != null ? dept.getName() : "Support")
                .name(team.getName())
                .description(team.getDescription())
                .routingStrategy(team.getRoutingStrategy())
                .categoryCodes(team.getCategoryCodes())
                .supervisorId(team.getSupervisorId())
                .supervisorName(supervisorName)
                .memberCount(members.size())
                .availableMemberCount(availableCount)
                .openQueueTickets(openTickets)
                .members(members)
                .createdAtUtc(team.getCreatedAt() != null ? team.getCreatedAt().toString() : null)
                .build();
    }

    private void writeAuditLog(AuthenticatedUserPrincipal actor, String action, String resource, String details) {
        auditLogRepository.save(TenantAuditLogEntity.builder()
                .id(UUID.randomUUID())
                .actorId(actor.getUserId().toString())
                .actorRole(actor.getRoles() != null && !actor.getRoles().isEmpty() ? actor.getRoles().get(0) : "ORG_ADMIN")
                .actionType(action)
                .targetResource(resource)
                .outcome("SUCCEEDED")
                .traceId(MDC.get("traceId"))
                .details(details)
                .build());
    }
}
