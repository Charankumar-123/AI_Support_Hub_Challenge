package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.global.security.TenantUserStatusCache;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService.IssuedInvitation;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantAdminInvitationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantAdminInvitationRepository;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.InviteAgentRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.SeatQuotaSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.TenantAgentDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.TenantAgentSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.UpdateAgentLifecycleStatusRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantAgentDtos.UpdateTenantAgentRequestDto;
import com.supportplatform.core.modules.workspace.entity.AgentAvailabilityEntity;
import com.supportplatform.core.modules.workspace.entity.AgentPresenceEntity;
import com.supportplatform.core.modules.workspace.entity.AgentProfileEntity;
import com.supportplatform.core.modules.workspace.entity.AgentSkillEntity;
import com.supportplatform.core.modules.workspace.entity.AgentWorkloadEntity;
import com.supportplatform.core.modules.workspace.entity.SupportTeamEntity;
import com.supportplatform.core.modules.workspace.entity.TeamMemberEntity;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.UserDepartmentAssignmentEntity;
import com.supportplatform.core.modules.workspace.repository.AgentAvailabilityRepository;
import com.supportplatform.core.modules.workspace.repository.AgentPresenceRepository;
import com.supportplatform.core.modules.workspace.repository.AgentProfileRepository;
import com.supportplatform.core.modules.workspace.repository.AgentSkillRepository;
import com.supportplatform.core.modules.workspace.repository.AgentWorkloadRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TeamMemberRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.UserDepartmentAssignmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Phase 3 Tenant Admin Agent & Member Lifecycle Service:
 * Invitations, seat quota enforcement, team memberships, role updates, and soft deactivation.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class TenantAgentService {

    private final TenantUserRepository userRepository;
    private final TenantRoleRepository roleRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final OrganizationRepository organizationRepository;
    private final SupportTeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final UserDepartmentAssignmentRepository deptAssignmentRepository;
    private final AgentProfileRepository profileRepository;
    private final AgentAvailabilityRepository availabilityRepository;
    private final AgentWorkloadRepository workloadRepository;
    private final AgentPresenceRepository presenceRepository;
    private final AgentSkillRepository skillRepository;
    private final AgentProfileAndPresenceService presenceService;
    private final TenantAdminInvitationService invitationService;
    private final TenantAdminInvitationRepository invitationRepository;
    private final RefreshTokenService refreshTokenService;
    private final TenantUserStatusCache userStatusCache;
    private final TenantAuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public SeatQuotaSummaryDto getSeatQuotaSummary(AuthenticatedUserPrincipal principal) {
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization subscription not found.", HttpStatus.NOT_FOUND));
        int active = (int) userRepository.countByStatus("ACTIVE");
        int pending = (int) userRepository.countByStatus("PENDING_INVITE");
        int used = active + pending;
        int max = sub.getMaxAgentSeats() != null ? sub.getMaxAgentSeats() : 5;
        return SeatQuotaSummaryDto.builder()
                .activeAgents(active)
                .pendingInvitations(pending)
                .usedSeats(used)
                .maxAgentSeats(max)
                .availableSeats(Math.max(0, max - used))
                .planCode(sub.getPlanCode())
                .build();
    }

    @Transactional
    public TenantAgentDetailDto inviteAgent(AuthenticatedUserPrincipal principal, InviteAgentRequestDto req) {
        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId())
                .orElseThrow(() -> new ApiException("Organization subscription not found.", HttpStatus.NOT_FOUND));

        long usedSeats = userRepository.countByStatusIn(List.of("ACTIVE", "PENDING_INVITE"));
        int maxSeats = sub.getMaxAgentSeats() != null ? sub.getMaxAgentSeats() : 5;
        if (usedSeats >= maxSeats) {
            throw new ApiException(
                    "Agent seat limit reached (" + usedSeats + "/" + maxSeats + " seats used on "
                            + sub.getPlanCode() + " plan, 0 available). Upgrade subscription or deactivate an inactive agent.",
                    HttpStatus.CONFLICT);
        }

        String normalizedEmail = req.getEmail().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException("A member with email '" + normalizedEmail + "' already exists in this organization.", HttpStatus.CONFLICT);
        }

        String roleCode = req.getRoleCode().trim().toUpperCase(Locale.ROOT);
        if (!roleRepository.existsByRoleCode(roleCode)) {
            throw new ApiException("Unknown role code: " + roleCode, HttpStatus.BAD_REQUEST);
        }

        SupportTeamEntity team = null;
        if (req.getTeamId() != null) {
            team = teamRepository.findById(req.getTeamId())
                    .orElseThrow(() -> new ApiException("Support team not found in this organization.", HttpStatus.NOT_FOUND));
        }

        String empCode = (req.getEmployeeCode() != null && !req.getEmployeeCode().isBlank())
                ? req.getEmployeeCode().trim().toUpperCase(Locale.ROOT)
                : generateEmployeeCode(org.getTenantKey());

        TenantUserEntity user = userRepository.save(TenantUserEntity.builder()
                .id(UUID.randomUUID())
                .email(normalizedEmail)
                .fullName(req.getFullName().trim())
                .phone(req.getPhone() != null && !req.getPhone().isBlank() ? req.getPhone().trim() : null)
                .passwordHash(passwordEncoder.encode(UUID.randomUUID() + "!Invite#2026"))
                .roleCode(roleCode)
                .status("PENDING_INVITE")
                .employeeCode(empCode)
                .primaryTeamId(team != null ? team.getId() : null)
                .failedLoginAttempts(0)
                .mfaEnabled(false)
                .build());

        if (team != null) {
            teamMemberRepository.save(TeamMemberEntity.builder()
                    .teamId(team.getId())
                    .agentId(user.getId())
                    .isLead("SUPERVISOR".equals(roleCode))
                    .build());
            deptAssignmentRepository.save(UserDepartmentAssignmentEntity.builder()
                    .id(UUID.randomUUID())
                    .userId(user.getId())
                    .departmentId(team.getDepartmentId())
                    .build());
        } else if (req.getDepartmentIds() != null) {
            for (UUID deptId : req.getDepartmentIds()) {
                deptAssignmentRepository.save(UserDepartmentAssignmentEntity.builder()
                        .id(UUID.randomUUID())
                        .userId(user.getId())
                        .departmentId(deptId)
                        .build());
            }
        }

        AgentProfileEntity profile = presenceService.ensureProfile(user);
        if (req.getMaxConcurrentTickets() != null) {
            profile.setMaxConcurrentTickets(req.getMaxConcurrentTickets());
        }
        if (req.getMaxConcurrentConversations() != null) {
            profile.setMaxConcurrentConversations(req.getMaxConcurrentConversations());
        }
        if (req.getSupportedLanguages() != null && !req.getSupportedLanguages().isBlank()) {
            profile.setSupportedLanguages(req.getSupportedLanguages().trim().toLowerCase(Locale.ROOT));
        }
        profileRepository.save(profile);
        presenceService.ensureAvailability(user.getId());
        presenceService.ensureWorkload(user.getId());
        presenceService.ensurePresence(user.getId());

        IssuedInvitation issued = invitationService.createOrReplaceInvitation(
                org, user.getEmail(), user.getFullName(), user.getPhone(), roleCode, principal.getUserId());

        writeAuditLog(principal, "AGENT_INVITED", "user:" + user.getEmail(),
                "role=" + roleCode + ", employeeCode=" + empCode + (team != null ? ", team=" + team.getName() : ""));

        TenantAgentDetailDto detail = buildDetailDto(principal.getOrganizationId(), user, sub);
        detail.setInvitationToken(issued.rawToken());
        detail.setInvitationUrl("/accept-invite?token=" + issued.rawToken());
        return detail;
    }

    @Transactional(readOnly = true)
    public PagedResponse<TenantAgentSummaryDto> listAgents(
            AuthenticatedUserPrincipal principal,
            String roleFilter,
            String statusFilter,
            UUID teamId,
            String search,
            int page,
            int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<TenantUserEntity> userPage = userRepository.findAll(pageable);

        List<UUID> userIds = userPage.getContent().stream().map(TenantUserEntity::getId).toList();
        Map<UUID, AgentProfileEntity> profiles = userIds.isEmpty() ? Map.of() : profileRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentProfileEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentAvailabilityEntity> avails = userIds.isEmpty() ? Map.of() : availabilityRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentAvailabilityEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentWorkloadEntity> workloads = userIds.isEmpty() ? Map.of() : workloadRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentWorkloadEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, AgentPresenceEntity> presences = userIds.isEmpty() ? Map.of() : presenceRepository.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(AgentPresenceEntity::getUserId, Function.identity(), (a, b) -> a));
        Map<UUID, String> teamNames = teamRepository.findAll().stream()
                .collect(Collectors.toMap(SupportTeamEntity::getId, SupportTeamEntity::getName));

        String rFilter = roleFilter != null ? roleFilter.trim().toUpperCase(Locale.ROOT) : "";
        String sFilter = statusFilter != null ? statusFilter.trim().toUpperCase(Locale.ROOT) : "";
        String q = search != null ? search.trim().toLowerCase(Locale.ROOT) : "";

        List<TenantAgentSummaryDto> items = userPage.getContent().stream()
                .filter(u -> rFilter.isEmpty() || "ALL".equals(rFilter) || rFilter.equalsIgnoreCase(u.getRoleCode()))
                .filter(u -> sFilter.isEmpty() || "ALL".equals(sFilter) || sFilter.equalsIgnoreCase(u.getStatus()))
                .filter(u -> teamId == null || teamId.equals(u.getPrimaryTeamId()))
                .filter(u -> q.isEmpty()
                        || u.getFullName().toLowerCase(Locale.ROOT).contains(q)
                        || u.getEmail().toLowerCase(Locale.ROOT).contains(q)
                        || (u.getEmployeeCode() != null && u.getEmployeeCode().toLowerCase(Locale.ROOT).contains(q)))
                .map(u -> {
                    AgentProfileEntity p = profiles.get(u.getId());
                    AgentAvailabilityEntity a = avails.get(u.getId());
                    AgentWorkloadEntity w = workloads.get(u.getId());
                    AgentPresenceEntity pr = presences.get(u.getId());
                    return TenantAgentSummaryDto.builder()
                            .userId(u.getId())
                            .organizationId(principal.getOrganizationId())
                            .employeeCode(u.getEmployeeCode())
                            .fullName(u.getFullName())
                            .email(u.getEmail())
                            .phone(u.getPhone())
                            .roleCode(u.getRoleCode())
                            .status(u.getStatus())
                            .teamId(u.getPrimaryTeamId())
                            .teamName(u.getPrimaryTeamId() != null ? teamNames.get(u.getPrimaryTeamId()) : null)
                            .availabilityStatus(a != null ? a.getStatus() : "OFFLINE")
                            .online(pr != null && Boolean.TRUE.equals(pr.getOnline()))
                            .activeTicketCount(w != null && w.getActiveTicketCount() != null ? w.getActiveTicketCount() : 0)
                            .maxConcurrentTickets(p != null && p.getMaxConcurrentTickets() != null ? p.getMaxConcurrentTickets() : 5)
                            .activeConversationCount(w != null && w.getActiveConversationCount() != null ? w.getActiveConversationCount() : 0)
                            .maxConcurrentConversations(p != null && p.getMaxConcurrentConversations() != null ? p.getMaxConcurrentConversations() : 3)
                            .supportedLanguages(p != null && p.getSupportedLanguages() != null ? p.getSupportedLanguages() : "en")
                            .lastLoginAtUtc(u.getLastLoginAt() != null ? u.getLastLoginAt().toString() : null)
                            .createdAtUtc(u.getCreatedAt() != null ? u.getCreatedAt().toString() : null)
                            .build();
                })
                .toList();

        return PagedResponse.of(userPage, items);
    }

    @Transactional(readOnly = true)
    public TenantAgentDetailDto getAgentDetail(AuthenticatedUserPrincipal principal, UUID agentId) {
        TenantUserEntity user = userRepository.findById(agentId)
                .orElseThrow(() -> new ApiException("Support agent not found in this organization.", HttpStatus.NOT_FOUND));
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId()).orElse(null);
        return buildDetailDto(principal.getOrganizationId(), user, sub);
    }

    @Transactional
    public TenantAgentDetailDto updateAgent(
            AuthenticatedUserPrincipal principal, UUID agentId, UpdateTenantAgentRequestDto req) {
        TenantUserEntity user = userRepository.findById(agentId)
                .orElseThrow(() -> new ApiException("Support agent not found in this organization.", HttpStatus.NOT_FOUND));

        String previousRole = user.getRoleCode();
        if (req.getFullName() != null && !req.getFullName().isBlank()) {
            user.setFullName(req.getFullName().trim());
        }
        if (req.getPhone() != null) {
            user.setPhone(req.getPhone().isBlank() ? null : req.getPhone().trim());
        }
        if (req.getEmployeeCode() != null && !req.getEmployeeCode().isBlank()) {
            user.setEmployeeCode(req.getEmployeeCode().trim().toUpperCase(Locale.ROOT));
        }
        if (req.getRoleCode() != null && !req.getRoleCode().isBlank()) {
            String nextRole = req.getRoleCode().trim().toUpperCase(Locale.ROOT);
            if (!roleRepository.existsByRoleCode(nextRole)) {
                throw new ApiException("Unknown role code: " + nextRole, HttpStatus.BAD_REQUEST);
            }
            user.setRoleCode(nextRole);
        }
        if (req.getTeamId() != null) {
            SupportTeamEntity team = teamRepository.findById(req.getTeamId())
                    .orElseThrow(() -> new ApiException("Support team not found.", HttpStatus.NOT_FOUND));
            user.setPrimaryTeamId(team.getId());
            if (teamMemberRepository.findByTeamIdAndAgentId(team.getId(), user.getId()).isEmpty()) {
                teamMemberRepository.save(TeamMemberEntity.builder()
                        .teamId(team.getId())
                        .agentId(user.getId())
                        .isLead("SUPERVISOR".equalsIgnoreCase(user.getRoleCode()))
                        .build());
            }
        }
        userRepository.save(user);

        AgentProfileEntity profile = presenceService.ensureProfile(user);
        profile.setDisplayName(user.getFullName());
        if (req.getMaxConcurrentTickets() != null) {
            profile.setMaxConcurrentTickets(req.getMaxConcurrentTickets());
        }
        if (req.getMaxConcurrentConversations() != null) {
            profile.setMaxConcurrentConversations(req.getMaxConcurrentConversations());
        }
        if (req.getSupportedLanguages() != null && !req.getSupportedLanguages().isBlank()) {
            profile.setSupportedLanguages(req.getSupportedLanguages().trim().toLowerCase(Locale.ROOT));
        }
        profileRepository.save(profile);

        if (!previousRole.equalsIgnoreCase(user.getRoleCode())) {
            refreshTokenService.revokeAllSessionsForUser(user.getId(), "TENANT");
            writeAuditLog(principal, "AGENT_ROLE_CHANGED", "user:" + user.getEmail(),
                    previousRole + " -> " + user.getRoleCode());
        } else {
            writeAuditLog(principal, "AGENT_UPDATED", "user:" + user.getEmail(),
                    "Updated agent details/team/capacity");
        }

        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId()).orElse(null);
        return buildDetailDto(principal.getOrganizationId(), user, sub);
    }

    @Transactional
    public TenantAgentDetailDto updateAgentStatus(
            AuthenticatedUserPrincipal principal,
            UUID agentId,
            UpdateAgentLifecycleStatusRequestDto req) {
        TenantUserEntity user = userRepository.findById(agentId)
                .orElseThrow(() -> new ApiException("Support agent not found in this organization.", HttpStatus.NOT_FOUND));

        String nextStatus = req.getStatus().trim().toUpperCase(Locale.ROOT);
        if (user.getId().equals(principal.getUserId()) && !"ACTIVE".equals(nextStatus)) {
            throw new ApiException("You cannot suspend or deactivate your own signed-in account.", HttpStatus.BAD_REQUEST);
        }

        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Subscription not found.", HttpStatus.NOT_FOUND));
        if ("ACTIVE".equals(nextStatus) && !"ACTIVE".equalsIgnoreCase(user.getStatus())
                && !"PENDING_INVITE".equalsIgnoreCase(user.getStatus())) {
            long used = userRepository.countByStatusIn(List.of("ACTIVE", "PENDING_INVITE"));
            if (used >= sub.getMaxAgentSeats()) {
                throw new ApiException(
                        "Cannot reactivate agent: subscription seat limit (" + sub.getMaxAgentSeats() + ") reached.",
                        HttpStatus.CONFLICT);
            }
            user.setDeactivatedAt(null);
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
        } else if ("DEACTIVATED".equals(nextStatus)) {
            user.setDeactivatedAt(Instant.now());
            presenceService.updateAvailability(user.getId(), "OFFLINE", "Account deactivated");
        } else if ("SUSPENDED".equals(nextStatus)) {
            presenceService.updateAvailability(user.getId(), "OFFLINE", "Account suspended");
        }

        user.setStatus(nextStatus);
        userRepository.save(user);

        if (!"ACTIVE".equals(nextStatus)) {
            refreshTokenService.revokeAllSessionsForUser(user.getId(), "TENANT");
            userStatusCache.evictUser(principal.getOrganizationId(), user.getId());
        } else {
            userStatusCache.evictUser(principal.getOrganizationId(), user.getId());
        }

        writeAuditLog(principal, "AGENT_STATUS_UPDATED", "user:" + user.getEmail(),
                "status=" + nextStatus + (req.getReason() != null ? ", reason=" + req.getReason().trim() : ""));
        return buildDetailDto(principal.getOrganizationId(), user, sub);
    }

    @Transactional
    public TenantAgentDetailDto softDeactivateAgent(AuthenticatedUserPrincipal principal, UUID agentId) {
        return updateAgentStatus(principal, agentId, UpdateAgentLifecycleStatusRequestDto.builder()
                .status("DEACTIVATED")
                .reason("Soft deactivated via delete endpoint (audit and ticket history preserved)")
                .build());
    }

    @Transactional
    public TenantAgentDetailDto resendAgentInvite(AuthenticatedUserPrincipal principal, UUID agentId) {
        TenantUserEntity user = userRepository.findById(agentId)
                .orElseThrow(() -> new ApiException("Support agent not found.", HttpStatus.NOT_FOUND));
        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        IssuedInvitation issued = invitationService.createOrReplaceInvitation(
                org, user.getEmail(), user.getFullName(), user.getPhone(), user.getRoleCode(), principal.getUserId());
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId()).orElse(null);
        TenantAgentDetailDto detail = buildDetailDto(org.getId(), user, sub);
        detail.setInvitationToken(issued.rawToken());
        detail.setInvitationUrl("/accept-invite?token=" + issued.rawToken());
        writeAuditLog(principal, "AGENT_INVITE_RESENT", "user:" + user.getEmail(), "Reissued onboarding invite link");
        return detail;
    }

    private TenantAgentDetailDto buildDetailDto(UUID orgId, TenantUserEntity user, SubscriptionEntity sub) {
        AgentProfileEntity p = profileRepository.findByUserId(user.getId()).orElse(null);
        AgentAvailabilityEntity a = availabilityRepository.findByUserId(user.getId()).orElse(null);
        AgentWorkloadEntity w = workloadRepository.findByUserId(user.getId()).orElse(null);
        AgentPresenceEntity pr = presenceRepository.findByUserId(user.getId()).orElse(null);
        List<UUID> teamIds = teamMemberRepository.findByAgentId(user.getId()).stream()
                .map(TeamMemberEntity::getTeamId)
                .toList();
        String primaryTeamName = user.getPrimaryTeamId() != null
                ? teamRepository.findById(user.getPrimaryTeamId()).map(SupportTeamEntity::getName).orElse(null)
                : null;
        List<UUID> deptIds = deptAssignmentRepository.findByUserId(user.getId()).stream()
                .map(UserDepartmentAssignmentEntity::getDepartmentId)
                .toList();
        List<String> skills = skillRepository.findByUserIdOrderByPrimarySkillDescProficiencyLevelDesc(user.getId()).stream()
                .map(AgentSkillEntity::getSkillCode)
                .toList();

        int usedSeats = (int) userRepository.countByStatusIn(List.of("ACTIVE", "PENDING_INVITE"));
        int maxSeats = sub != null && sub.getMaxAgentSeats() != null ? sub.getMaxAgentSeats() : 5;
        String inviteStatus = invitationRepository
                .findFirstByOrganizationIdAndEmailIgnoreCaseOrderByCreatedAtDesc(orgId, user.getEmail())
                .map(TenantAdminInvitationEntity::getStatus)
                .orElse("ACTIVE".equalsIgnoreCase(user.getStatus()) ? "ACCEPTED" : null);

        return TenantAgentDetailDto.builder()
                .userId(user.getId())
                .organizationId(orgId)
                .employeeCode(user.getEmployeeCode())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .roleCode(user.getRoleCode())
                .status(user.getStatus())
                .teamId(user.getPrimaryTeamId())
                .teamName(primaryTeamName)
                .teamIds(teamIds)
                .departmentIds(deptIds)
                .availabilityStatus(a != null ? a.getStatus() : "OFFLINE")
                .online(pr != null && Boolean.TRUE.equals(pr.getOnline()))
                .activeTicketCount(w != null && w.getActiveTicketCount() != null ? w.getActiveTicketCount() : 0)
                .maxConcurrentTickets(p != null && p.getMaxConcurrentTickets() != null ? p.getMaxConcurrentTickets() : 5)
                .activeConversationCount(w != null && w.getActiveConversationCount() != null ? w.getActiveConversationCount() : 0)
                .maxConcurrentConversations(p != null && p.getMaxConcurrentConversations() != null ? p.getMaxConcurrentConversations() : 3)
                .shiftStartTime(p != null ? p.getShiftStartTime() : "00:00")
                .shiftEndTime(p != null ? p.getShiftEndTime() : "23:59")
                .workingDays(p != null ? p.getWorkingDays() : "MON,TUE,WED,THU,FRI,SAT,SUN")
                .supportedLanguages(p != null && p.getSupportedLanguages() != null ? p.getSupportedLanguages() : "en")
                .skills(skills)
                .usedAgentSeats(usedSeats)
                .maxAgentSeats(maxSeats)
                .availableAgentSeats(Math.max(0, maxSeats - usedSeats))
                .invitationStatus(inviteStatus)
                .deactivatedAtUtc(user.getDeactivatedAt() != null ? user.getDeactivatedAt().toString() : null)
                .lastLoginAtUtc(user.getLastLoginAt() != null ? user.getLastLoginAt().toString() : null)
                .createdAtUtc(user.getCreatedAt() != null ? user.getCreatedAt().toString() : null)
                .build();
    }

    private String generateEmployeeCode(String tenantKey) {
        String prefix = tenantKey != null ? tenantKey.replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT) : "ORG";
        if (prefix.length() > 4) prefix = prefix.substring(0, 4);
        long count = userRepository.count() + 1;
        return String.format("%s-EMP-%03d", prefix, count);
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
