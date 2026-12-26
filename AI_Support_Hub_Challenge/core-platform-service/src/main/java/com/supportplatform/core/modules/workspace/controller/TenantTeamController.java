package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TeamMemberRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TenantTeamDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.UpsertTeamRequestDto;
import com.supportplatform.core.modules.workspace.service.TenantTeamService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Phase 4 Tenant-Scoped Team Management Controller:
 * /api/v1/tenant/teams CRUD, supervisor assignment, and member add/remove.
 */
@RestController
@RequestMapping("/api/v1/tenant/teams")
@RequiredArgsConstructor
public class TenantTeamController {

    private final TenantTeamService teamService;

    @GetMapping
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR') or hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<List<TenantTeamDetailDto>>> listTeams(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Support teams loaded.", HttpStatus.OK, teamService.listTeams(principal))));
    }

    @GetMapping("/{teamId}")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR') or hasAuthority('FUNC_TICKET_QUEUE_VIEW')")
    public ResponseEntity<APIResponse<TenantTeamDetailDto>> getTeamDetail(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID teamId) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Support team detail loaded.", HttpStatus.OK, teamService.getTeamDetail(principal, teamId))));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE')")
    public ResponseEntity<APIResponse<TenantTeamDetailDto>> createTeam(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @Valid @RequestBody UpsertTeamRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Response.ok(new ApiSuccess<>(
                        "Support team created.", HttpStatus.CREATED, teamService.createTeam(principal, req))));
    }

    @PutMapping("/{teamId}")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE')")
    public ResponseEntity<APIResponse<TenantTeamDetailDto>> updateTeam(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID teamId,
            @Valid @RequestBody UpsertTeamRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Support team updated.", HttpStatus.OK, teamService.updateTeam(principal, teamId, req))));
    }

    @PostMapping("/{teamId}/members")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TenantTeamDetailDto>> addMember(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID teamId,
            @Valid @RequestBody TeamMemberRequestDto req) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent added to support team.", HttpStatus.OK, teamService.addMember(principal, teamId, req))));
    }

    @DeleteMapping("/{teamId}/members/{agentId}")
    @PreAuthorize("hasAuthority('FUNC_DEPT_TEAM_MANAGE') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TenantTeamDetailDto>> removeMember(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID teamId,
            @PathVariable UUID agentId) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Agent removed from support team.", HttpStatus.OK, teamService.removeMember(principal, teamId, agentId))));
    }
}
