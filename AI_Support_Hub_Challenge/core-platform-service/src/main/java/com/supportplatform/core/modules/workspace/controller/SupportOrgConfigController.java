package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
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
import com.supportplatform.core.modules.workspace.service.SupportOrgConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class SupportOrgConfigController {

    private final SupportOrgConfigService configService;

    @GetMapping("/config/profile")
    @PreAuthorize("hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<OrgProfileDto>> getProfile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Organization profile loaded.", HttpStatus.OK,
                configService.getOrgProfile(principal))));
    }

    @PutMapping("/config/profile")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE')")
    public ResponseEntity<APIResponse<OrgProfileDto>> updateProfile(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody UpdateOrgProfileRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Organization profile updated.", HttpStatus.OK,
                configService.updateOrgProfile(principal, req))));
    }

    @GetMapping("/config/departments")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TENANT_USER_VIEW') or hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<List<DepartmentDto>>> listDepartments(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Departments loaded.", HttpStatus.OK,
                configService.listDepartments(principal))));
    }

    @PostMapping("/config/departments")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE')")
    public ResponseEntity<APIResponse<DepartmentDto>> createDepartment(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody UpsertDepartmentRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Department created.", HttpStatus.CREATED,
                        configService.createDepartment(principal, req))));
    }

    @GetMapping("/config/teams")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<List<SupportTeamDto>>> listTeams(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Support teams loaded.", HttpStatus.OK,
                configService.listSupportTeams(principal))));
    }

    @PostMapping("/config/teams")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE')")
    public ResponseEntity<APIResponse<SupportTeamDto>> createTeam(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody CreateSupportTeamRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>("Support team created.", HttpStatus.CREATED,
                        configService.createSupportTeam(principal, req))));
    }

    @GetMapping("/config/sla-policies")
    @PreAuthorize("hasAuthority('FUNC_SLA_POLICY_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<List<SlaPolicyDto>>> listSlaPolicies(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("SLA policies loaded.", HttpStatus.OK,
                configService.listSlaPolicies(principal))));
    }

    @PutMapping("/config/sla-policies/{priority}")
    @PreAuthorize("hasAuthority('FUNC_SLA_POLICY_MANAGE')")
    public ResponseEntity<APIResponse<SlaPolicyDto>> updateSlaPolicy(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String priority,
            @Valid @RequestBody UpdateSlaPolicyRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("SLA policy updated.", HttpStatus.OK,
                configService.updateSlaPolicy(principal, priority, req))));
    }

    @GetMapping("/config/business-hours")
    @PreAuthorize("hasAuthority('FUNC_SLA_POLICY_MANAGE') or hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<List<BusinessHoursDto>>> listBusinessHours(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Business hours loaded.", HttpStatus.OK,
                configService.listBusinessHours(principal))));
    }

    @GetMapping("/channels")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE') or hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<List<ChannelConfigDto>>> listChannels(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Channel configurations loaded.", HttpStatus.OK,
                configService.listChannelConfigs(principal))));
    }

    @PutMapping("/channels/{channelType}")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE')")
    public ResponseEntity<APIResponse<ChannelConfigDto>> updateChannel(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String channelType,
            @Valid @RequestBody UpdateChannelConfigRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Channel configuration updated.", HttpStatus.OK,
                configService.updateChannelConfig(principal, channelType, req))));
    }

    @PostMapping("/channels/{channelType}/test")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE')")
    public ResponseEntity<APIResponse<ChannelTestResultDto>> testChannel(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String channelType) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Channel connectivity checked.", HttpStatus.OK,
                configService.testChannelConfig(principal, channelType))));
    }

    @PostMapping("/channels/{channelType}/rotate-secret")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE')")
    public ResponseEntity<APIResponse<ChannelConfigDto>> rotateChannelSecret(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable String channelType,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Channel credentials rotated.", HttpStatus.OK,
                configService.rotateChannelSecret(principal, channelType, body.get("apiCredential")))));
    }

    @GetMapping("/config/retention-policy")
    @PreAuthorize("hasAuthority('FUNC_ORG_OVERVIEW_VIEW') or hasAuthority('FUNC_AUDIT_LOG_VIEW')")
    public ResponseEntity<APIResponse<RetentionPolicyDto>> getRetentionPolicy(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Data retention policy loaded.", HttpStatus.OK,
                configService.getRetentionPolicy(principal))));
    }

    @PutMapping("/config/retention-policy")
    @PreAuthorize("hasAuthority('FUNC_ORG_SETTINGS_MANAGE')")
    public ResponseEntity<APIResponse<RetentionPolicyDto>> updateRetentionPolicy(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody RetentionPolicyDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Data retention policy updated.", HttpStatus.OK,
                configService.updateRetentionPolicy(principal, req))));
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAuthority('FUNC_AUDIT_LOG_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<AuditLogSummaryDto>>> listAuditLogs(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenant audit logs loaded.", HttpStatus.OK,
                configService.listAuditLogs(principal, page, size))));
    }

    @GetMapping("/audit-logs/export")
    @PreAuthorize("hasAuthority('FUNC_AUDIT_LOG_VIEW')")
    public ResponseEntity<APIResponse<List<AuditLogSummaryDto>>> exportAuditLogs(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Tenant audit log export generated.", HttpStatus.OK,
                configService.exportRecentAuditLogs(principal))));
    }
}
