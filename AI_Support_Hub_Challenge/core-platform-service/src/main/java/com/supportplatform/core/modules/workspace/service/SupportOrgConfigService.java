package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.service.TenantPhoneRoutingService;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.AuditLogSummaryDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.BusinessHoursDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.ChannelConfigDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.CreateSupportTeamRequestDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.DepartmentDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.OrgProfileDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.SlaPolicyDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.SupportTeamDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.UpdateChannelConfigRequestDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.UpdateOrgProfileRequestDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.UpdateSlaPolicyRequestDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.UpsertDepartmentRequestDto;
import com.supportplatform.core.modules.workspace.entity.ChannelConfigEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.SlaPolicyEntity;
import com.supportplatform.core.modules.workspace.entity.SupportTeamEntity;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.repository.BusinessHoursCalendarRepository;
import com.supportplatform.core.modules.workspace.repository.ChannelConfigRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 100% JPA Repository-backed Support Organization Configuration Service.
 */
@Service
@RequiredArgsConstructor
public class SupportOrgConfigService {

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final SupportTeamRepository supportTeamRepository;
    private final SlaPolicyRepository slaPolicyRepository;
    private final BusinessHoursCalendarRepository businessHoursRepository;
    private final ChannelConfigRepository channelConfigRepository;
    private final TenantAuditLogRepository auditLogRepository;
    private final TenantPhoneRoutingService phoneRoutingService;

    @Transactional(readOnly = true)
    public OrgProfileDto getOrgProfile(AuthenticatedUserPrincipal principal) {
        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        return toOrgProfileDto(org);
    }

    @Transactional
    public OrgProfileDto updateOrgProfile(AuthenticatedUserPrincipal principal, UpdateOrgProfileRequestDto req) {
        OrganizationEntity org = organizationRepository.findById(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        org.setName(req.getName().trim());
        org.setDefaultTimezone(req.getDefaultTimezone().trim());
        org.setDefaultLanguage(req.getDefaultLanguage().trim());
        organizationRepository.save(org);
        writeAudit(principal, "ORG_PROFILE_UPDATED", org.getTenantKey(),
                "Updated name=" + org.getName() + ", tz=" + org.getDefaultTimezone());
        return toOrgProfileDto(org);
    }

    @Transactional(readOnly = true)
    public List<DepartmentDto> listDepartments(AuthenticatedUserPrincipal principal) {
        return departmentRepository.findAllByOrderByIsDefaultDescNameAsc().stream()
                .map(d -> DepartmentDto.builder()
                        .id(d.getId())
                        .code(d.getCode())
                        .name(d.getName())
                        .description(d.getDescription())
                        .isDefault(d.getIsDefault())
                        .teamCount((int) supportTeamRepository.countByDepartmentId(d.getId()))
                        .createdAtUtc(d.getCreatedAt() != null ? d.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }

    @Transactional
    public DepartmentDto createDepartment(AuthenticatedUserPrincipal principal, UpsertDepartmentRequestDto req) {
        String code = req.getCode().trim().toUpperCase().replaceAll("[^A-Z0-9_]", "_");
        if (departmentRepository.existsByCode(code)) {
            throw new ApiException("Department code '" + code + "' already exists.", HttpStatus.CONFLICT);
        }
        DepartmentEntity saved = departmentRepository.save(DepartmentEntity.builder()
                .id(UUID.randomUUID())
                .code(code)
                .name(req.getName().trim())
                .description(req.getDescription() != null ? req.getDescription().trim() : null)
                .isDefault(Boolean.TRUE.equals(req.getIsDefault()))
                .build());
        writeAudit(principal, "DEPARTMENT_CREATED", "dept:" + code, "Created department " + saved.getName());
        return DepartmentDto.builder()
                .id(saved.getId())
                .code(saved.getCode())
                .name(saved.getName())
                .description(saved.getDescription())
                .isDefault(saved.getIsDefault())
                .teamCount(0)
                .createdAtUtc(saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : null)
                .build();
    }

    @Transactional(readOnly = true)
    public List<SupportTeamDto> listSupportTeams(AuthenticatedUserPrincipal principal) {
        Map<UUID, String> deptNames = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(DepartmentEntity::getId, DepartmentEntity::getName));
        return supportTeamRepository.findAllByOrderByNameAsc().stream()
                .map(t -> SupportTeamDto.builder()
                        .id(t.getId())
                        .departmentId(t.getDepartmentId())
                        .departmentName(deptNames.getOrDefault(t.getDepartmentId(), "Department"))
                        .name(t.getName())
                        .routingStrategy(t.getRoutingStrategy())
                        .createdAtUtc(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }

    @Transactional
    public SupportTeamDto createSupportTeam(AuthenticatedUserPrincipal principal, CreateSupportTeamRequestDto req) {
        String strategy = req.getRoutingStrategy().trim().toUpperCase();
        if (!List.of("ROUND_ROBIN", "LEAST_LOADED", "SKILL_MATCH").contains(strategy)) {
            throw new ApiException("Routing strategy must be ROUND_ROBIN, LEAST_LOADED, or SKILL_MATCH.", HttpStatus.BAD_REQUEST);
        }
        DepartmentEntity dept = departmentRepository.findById(req.getDepartmentId())
                .orElseThrow(() -> new ApiException("Department not found.", HttpStatus.NOT_FOUND));
        SupportTeamEntity saved = supportTeamRepository.save(SupportTeamEntity.builder()
                .id(UUID.randomUUID())
                .departmentId(dept.getId())
                .name(req.getName().trim())
                .routingStrategy(strategy)
                .build());
        writeAudit(principal, "SUPPORT_TEAM_CREATED", "team:" + saved.getName(), "Strategy=" + strategy);
        return SupportTeamDto.builder()
                .id(saved.getId())
                .departmentId(dept.getId())
                .departmentName(dept.getName())
                .name(saved.getName())
                .routingStrategy(saved.getRoutingStrategy())
                .createdAtUtc(saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : null)
                .build();
    }

    @Transactional(readOnly = true)
    public List<SlaPolicyDto> listSlaPolicies(AuthenticatedUserPrincipal principal) {
        return slaPolicyRepository.findAllByOrderByFirstResponseMinutesAsc().stream()
                .map(this::toSlaDto)
                .toList();
    }

    @Transactional
    public SlaPolicyDto updateSlaPolicy(AuthenticatedUserPrincipal principal, String priority, UpdateSlaPolicyRequestDto req) {
        SlaPolicyEntity sla = slaPolicyRepository.findByPriorityIgnoreCase(priority.trim())
                .orElseThrow(() -> new ApiException("SLA policy not found for priority: " + priority, HttpStatus.NOT_FOUND));
        sla.setFirstResponseMinutes(req.getFirstResponseMinutes());
        sla.setResolutionMinutes(req.getResolutionMinutes());
        sla.setPauseOnWaitingCustomer(req.getPauseOnWaitingCustomer() != null ? req.getPauseOnWaitingCustomer() : true);
        SlaPolicyEntity saved = slaPolicyRepository.save(sla);
        writeAudit(principal, "SLA_POLICY_UPDATED", "sla:" + saved.getPriority(),
                "FRT=" + saved.getFirstResponseMinutes() + "m, Resolution=" + saved.getResolutionMinutes() + "m");
        return toSlaDto(saved);
    }

    @Transactional(readOnly = true)
    public List<BusinessHoursDto> listBusinessHours(AuthenticatedUserPrincipal principal) {
        return businessHoursRepository.findAllByOrderByNameAsc().stream()
                .map(b -> BusinessHoursDto.builder()
                        .id(b.getId())
                        .name(b.getName())
                        .timezone(b.getTimezone())
                        .workingDays(b.getWorkingDays())
                        .openTime(b.getOpenTime())
                        .closeTime(b.getCloseTime())
                        .is24x7(b.getIs24x7())
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChannelConfigDto> listChannelConfigs(AuthenticatedUserPrincipal principal) {
        return channelConfigRepository.findAllByOrderByChannelTypeAsc().stream()
                .map(this::toChannelDto)
                .toList();
    }

    @Transactional
    public ChannelConfigDto updateChannelConfig(
            AuthenticatedUserPrincipal principal, String channelType, UpdateChannelConfigRequestDto req) {
        String normalizedType = channelType.trim().toUpperCase();
        ChannelConfigEntity channel = channelConfigRepository.findById(normalizedType)
                .orElseThrow(() -> new ApiException("Unknown channel type: " + channelType, HttpStatus.NOT_FOUND));
        String endpoint = req.getEndpointAddress() != null ? req.getEndpointAddress().trim() : null;
        if ("TELEPHONE_CALL".equals(normalizedType) || "WHATSAPP".equals(normalizedType)) {
            endpoint = phoneRoutingService.syncChannelPhoneNumber(
                    principal.getOrganizationId(),
                    normalizedType,
                    endpoint,
                    req.getProviderName(),
                    Boolean.TRUE.equals(req.getIsEnabled()));
        }
        channel.setDisplayName(req.getDisplayName().trim());
        channel.setIsEnabled(req.getIsEnabled());
        channel.setProviderName(req.getProviderName().trim());
        channel.setEndpointAddress(endpoint);
        channel.setWelcomeMessage(req.getWelcomeMessage().trim());
        ChannelConfigEntity saved = channelConfigRepository.save(channel);
        writeAudit(principal, "CHANNEL_CONFIG_UPDATED", "channel:" + saved.getChannelType(),
                "enabled=" + saved.getIsEnabled() + ", provider=" + saved.getProviderName() + ", endpoint=" + endpoint);
        return toChannelDto(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogSummaryDto> listAuditLogs(AuthenticatedUserPrincipal principal, int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Page<TenantAuditLogEntity> logPage = auditLogRepository.findAllByOrderByCreatedAtDesc(
                PageRequest.of(Math.max(page, 0), boundedSize));
        List<AuditLogSummaryDto> items = logPage.getContent().stream()
                .map(l -> AuditLogSummaryDto.builder()
                        .id(l.getId())
                        .actorId(l.getActorId())
                        .actorRole(l.getActorRole())
                        .actionType(l.getActionType())
                        .targetResource(l.getTargetResource())
                        .outcome(l.getOutcome())
                        .traceId(l.getTraceId())
                        .details(l.getDetails())
                        .createdAtUtc(l.getCreatedAt() != null ? l.getCreatedAt().toString() : null)
                        .build())
                .toList();
        return PagedResponse.of(logPage, items);
    }

    private OrgProfileDto toOrgProfileDto(OrganizationEntity org) {
        return OrgProfileDto.builder()
                .organizationId(org.getId())
                .name(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .industryType(org.getIndustryType())
                .defaultTimezone(org.getDefaultTimezone())
                .defaultLanguage(org.getDefaultLanguage())
                .status(org.getStatus())
                .build();
    }

    private SlaPolicyDto toSlaDto(SlaPolicyEntity s) {
        return SlaPolicyDto.builder()
                .id(s.getId())
                .priority(s.getPriority())
                .firstResponseMinutes(s.getFirstResponseMinutes())
                .resolutionMinutes(s.getResolutionMinutes())
                .pauseOnWaitingCustomer(s.getPauseOnWaitingCustomer())
                .build();
    }

    private ChannelConfigDto toChannelDto(ChannelConfigEntity c) {
        return ChannelConfigDto.builder()
                .channelType(c.getChannelType())
                .displayName(c.getDisplayName())
                .isEnabled(c.getIsEnabled())
                .providerName(c.getProviderName())
                .endpointAddress(c.getEndpointAddress())
                .welcomeMessage(c.getWelcomeMessage())
                .updatedAtUtc(c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null)
                .build();
    }

    private void writeAudit(AuthenticatedUserPrincipal actor, String action, String resource, String details) {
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
