package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AesGcmCryptoService;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantChannelRouteEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantChannelRouteRepository;
import com.supportplatform.core.modules.tenant.service.TenantPhoneRoutingService;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.AuditLogSummaryDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.BusinessHoursDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.ChannelConfigDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.ChannelTestResultDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.CreateSupportTeamRequestDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.DepartmentDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.OrgProfileDto;
import com.supportplatform.core.modules.workspace.dto.SupportOrgConfigDtos.RetentionPolicyDto;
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
import com.supportplatform.core.modules.workspace.entity.TenantRetentionPolicyEntity;
import com.supportplatform.core.modules.workspace.repository.BusinessHoursCalendarRepository;
import com.supportplatform.core.modules.workspace.repository.ChannelConfigRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.SupportTeamRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRetentionPolicyRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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

    @Autowired(required = false)
    private AesGcmCryptoService cryptoService;
    @Autowired(required = false)
    private TenantChannelRouteRepository channelRouteRepository;
    @Autowired(required = false)
    private TenantRetentionPolicyRepository retentionPolicyRepository;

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
        if (req.getExternalAccountId() != null) {
            channel.setWebhookSecretRef(req.getExternalAccountId().isBlank() ? null : req.getExternalAccountId().trim());
        }
        if (req.getAllowedDomains() != null) {
            channel.setAllowedDomains(req.getAllowedDomains().isBlank() ? null : req.getAllowedDomains().trim().toLowerCase(Locale.ROOT));
        }
        if (req.getApiCredential() != null && !req.getApiCredential().isBlank() && cryptoService != null) {
            String raw = req.getApiCredential().trim();
            channel.setEncryptedCredentials(cryptoService.encrypt(raw));
            channel.setCredentialsHint(AesGcmCryptoService.maskSecret(raw));
        }

        syncChannelRoutes(principal, normalizedType, endpoint, channel.getWebhookSecretRef(),
                channel.getAllowedDomains(), Boolean.TRUE.equals(req.getIsEnabled()));

        ChannelConfigEntity saved = channelConfigRepository.save(channel);
        writeAudit(principal, "CHANNEL_CONFIG_UPDATED", "channel:" + saved.getChannelType(),
                "enabled=" + saved.getIsEnabled() + ", provider=" + saved.getProviderName() + ", endpoint=" + endpoint);
        return toChannelDto(saved);
    }

    @Transactional
    public ChannelConfigDto rotateChannelSecret(
            AuthenticatedUserPrincipal principal, String channelType, String newSecret) {
        if (newSecret == null || newSecret.trim().length() < 8) {
            throw new ApiException("New channel credential/secret must be at least 8 characters.", HttpStatus.BAD_REQUEST);
        }
        String normalizedType = channelType.trim().toUpperCase(Locale.ROOT);
        ChannelConfigEntity channel = channelConfigRepository.findById(normalizedType)
                .orElseThrow(() -> new ApiException("Unknown channel type: " + channelType, HttpStatus.NOT_FOUND));
        if (cryptoService == null) {
            throw new ApiException("Encryption service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        String trimmed = newSecret.trim();
        channel.setEncryptedCredentials(cryptoService.encrypt(trimmed));
        channel.setCredentialsHint(AesGcmCryptoService.maskSecret(trimmed));
        ChannelConfigEntity saved = channelConfigRepository.save(channel);
        writeAudit(principal, "CHANNEL_CREDENTIAL_ROTATED", "channel:" + saved.getChannelType(),
                "Rotated AES-256-GCM encrypted credential (hint=" + saved.getCredentialsHint() + ")");
        return toChannelDto(saved);
    }

    @Transactional
    public ChannelTestResultDto testChannelConfig(AuthenticatedUserPrincipal principal, String channelType) {
        String normalizedType = channelType.trim().toUpperCase(Locale.ROOT);
        ChannelConfigEntity channel = channelConfigRepository.findById(normalizedType)
                .orElseThrow(() -> new ApiException("Unknown channel type: " + channelType, HttpStatus.NOT_FOUND));
        Instant now = Instant.now();
        String status = "PASSED";
        String msg;
        if (!Boolean.TRUE.equals(channel.getIsEnabled())) {
            status = "WARNING";
            msg = "Channel is configured but currently disabled.";
        } else if (("TELEPHONE_CALL".equals(normalizedType) || "WHATSAPP".equals(normalizedType))
                && (channel.getEndpointAddress() == null || channel.getEndpointAddress().isBlank())) {
            status = "FAILED";
            msg = "E.164 phone number is required before live carrier routing can operate.";
        } else if ("EMAIL".equals(normalizedType)
                && (channel.getEndpointAddress() == null || !channel.getEndpointAddress().contains("@"))) {
            status = "FAILED";
            msg = "Valid support inbound email address (e.g. support@yourcompany.com) is required.";
        } else {
            msg = normalizedType + " channel verified (provider=" + channel.getProviderName()
                    + (channel.getCredentialsHint() != null ? ", credential=" + channel.getCredentialsHint() : "")
                    + ").";
        }
        channel.setLastTestedAt(now);
        channel.setLastTestStatus(status);
        channel.setLastTestMessage(msg);
        channelConfigRepository.save(channel);
        writeAudit(principal, "CHANNEL_TESTED", "channel:" + normalizedType, "status=" + status + ", msg=" + msg);
        return ChannelTestResultDto.builder()
                .channelType(normalizedType)
                .status(status)
                .message(msg)
                .testedAtUtc(now.toString())
                .build();
    }

    @Transactional(readOnly = true)
    public RetentionPolicyDto getRetentionPolicy(AuthenticatedUserPrincipal principal) {
        TenantRetentionPolicyEntity p = retentionPolicyRepository != null
                ? retentionPolicyRepository.findAll().stream().findFirst().orElse(new TenantRetentionPolicyEntity())
                : new TenantRetentionPolicyEntity();
        return RetentionPolicyDto.builder()
                .ticketRetentionDays(p.getTicketRetentionDays() != null ? p.getTicketRetentionDays() : 365)
                .auditLogRetentionDays(p.getAuditLogRetentionDays() != null ? p.getAuditLogRetentionDays() : 730)
                .attachmentRetentionDays(p.getAttachmentRetentionDays() != null ? p.getAttachmentRetentionDays() : 180)
                .piiMaskingEnabled(p.getPiiMaskingEnabled() == null || p.getPiiMaskingEnabled())
                .updatedAtUtc(p.getUpdatedAt() != null ? p.getUpdatedAt().toString() : null)
                .build();
    }

    @Transactional
    public RetentionPolicyDto updateRetentionPolicy(
            AuthenticatedUserPrincipal principal, RetentionPolicyDto req) {
        if (retentionPolicyRepository == null) {
            throw new ApiException("Retention policy storage unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        TenantRetentionPolicyEntity p = retentionPolicyRepository.findAll().stream()
                .findFirst()
                .orElseGet(TenantRetentionPolicyEntity::new);
        p.setTicketRetentionDays(req.getTicketRetentionDays());
        p.setAuditLogRetentionDays(req.getAuditLogRetentionDays());
        p.setAttachmentRetentionDays(req.getAttachmentRetentionDays());
        p.setPiiMaskingEnabled(req.getPiiMaskingEnabled());
        p.setUpdatedByUserId(principal.getUserId());
        TenantRetentionPolicyEntity saved = retentionPolicyRepository.save(p);
        writeAudit(principal, "RETENTION_POLICY_UPDATED", "tenant:retention",
                "tickets=" + saved.getTicketRetentionDays() + "d, audit=" + saved.getAuditLogRetentionDays() + "d");
        return RetentionPolicyDto.builder()
                .ticketRetentionDays(saved.getTicketRetentionDays())
                .auditLogRetentionDays(saved.getAuditLogRetentionDays())
                .attachmentRetentionDays(saved.getAttachmentRetentionDays())
                .piiMaskingEnabled(saved.getPiiMaskingEnabled())
                .updatedAtUtc(saved.getUpdatedAt().toString())
                .build();
    }

    @Transactional(readOnly = true)
    public List<AuditLogSummaryDto> exportRecentAuditLogs(AuthenticatedUserPrincipal principal) {
        return listAuditLogs(principal, 0, 100).getContent();
    }

    private void syncChannelRoutes(
            AuthenticatedUserPrincipal principal,
            String channelType,
            String endpoint,
            String externalAccountId,
            String allowedDomains,
            boolean active) {
        if (channelRouteRepository == null) {
            return;
        }
        if ("EMAIL".equals(channelType) && endpoint != null && !endpoint.isBlank()) {
            upsertRoute(principal, "EMAIL", endpoint.trim().toLowerCase(Locale.ROOT), active);
        } else if ("WHATSAPP".equals(channelType) && externalAccountId != null && !externalAccountId.isBlank()) {
            upsertRoute(principal, "WHATSAPP_PHONE_ID", externalAccountId.trim(), active);
        } else if (("WEB_TEXT_CHAT".equals(channelType) || "WEB_VOICE_CHAT".equals(channelType))
                && allowedDomains != null && !allowedDomains.isBlank()) {
            for (String dom : allowedDomains.split(",")) {
                String clean = dom.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty()) {
                    upsertRoute(principal, "WEB_DOMAIN", clean, active);
                }
            }
        }
    }

    private void upsertRoute(
            AuthenticatedUserPrincipal principal,
            String routeChannel,
            String routingKey,
            boolean active) {
        Optional<TenantChannelRouteEntity> existing = channelRouteRepository.findByChannelTypeAndRoutingKey(routeChannel, routingKey);
        if (existing.isPresent() && !existing.get().getOrganizationId().equals(principal.getOrganizationId())) {
            throw new ApiException(
                    "Channel identifier '" + routingKey + "' is already bound to another organization.",
                    HttpStatus.CONFLICT);
        }
        TenantChannelRouteEntity route = existing.orElseGet(() -> TenantChannelRouteEntity.builder()
                .organizationId(principal.getOrganizationId())
                .tenantKey(principal.getTenantKey())
                .channelType(routeChannel)
                .routingKey(routingKey)
                .build());
        route.setTenantKey(principal.getTenantKey());
        route.setIsActive(active);
        channelRouteRepository.save(route);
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
                .externalAccountId(c.getWebhookSecretRef())
                .welcomeMessage(c.getWelcomeMessage())
                .hasEncryptedCredentials(c.getEncryptedCredentials() != null && !c.getEncryptedCredentials().isBlank())
                .credentialsHint(c.getCredentialsHint())
                .allowedDomains(c.getAllowedDomains())
                .lastTestedAtUtc(c.getLastTestedAt() != null ? c.getLastTestedAt().toString() : null)
                .lastTestStatus(c.getLastTestStatus())
                .lastTestMessage(c.getLastTestMessage())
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
