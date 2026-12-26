package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentHeartbeatRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentRosterItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TicketAssignmentHistoryDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TicketAssignmentResultDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.UpdateAgentProfileRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.UpdateAvailabilityRequest;
import com.supportplatform.core.modules.workspace.service.AgentProfileAndPresenceService;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Staff agent availability, skills, shift schedules, and multi-strategy ticket routing endpoints.
 */
@RestController
@RequiredArgsConstructor
public class AgentRoutingController {

    private final AgentProfileAndPresenceService agentService;
    private final AgentRoutingEngineService routingEngineService;

    @GetMapping("/api/v1/workspace/agents")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<List<AgentRosterItemDto>> listRoster() {
        return APIResponse.ok("Agent roster loaded.", 200, agentService.listAgentRoster());
    }

    @GetMapping("/api/v1/workspace/agents/me")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<AgentRosterItemDto> getMyAgentState(@AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        return APIResponse.ok("Agent status loaded.", 200, agentService.getAgentRosterItem(actor.getUserId()));
    }

    @PutMapping("/api/v1/workspace/agents/me/availability")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<AgentRosterItemDto> updateMyAvailability(
            @RequestBody UpdateAvailabilityRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        AgentRosterItemDto updated = agentService.updateAvailability(
                actor.getUserId(), request.getStatus(), request.getReason());
        return APIResponse.ok("Availability updated to " + updated.getAvailabilityStatus(), 200, updated);
    }

    @PostMapping("/api/v1/workspace/agents/me/heartbeat")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<AgentRosterItemDto> recordHeartbeat(
            @RequestBody(required = false) AgentHeartbeatRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        String sessionId = request != null ? request.getActiveSessionId() : null;
        Boolean online = request != null ? request.getOnline() : Boolean.TRUE;
        return APIResponse.ok("Presence recorded.", 200,
                agentService.recordHeartbeat(actor.getUserId(), sessionId, online));
    }

    @PutMapping("/api/v1/workspace/agents/{userId}/profile")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR')")
    public APIResponse<AgentRosterItemDto> updateAgentProfile(
            @PathVariable UUID userId,
            @RequestBody UpdateAgentProfileRequest request) {
        return APIResponse.ok("Agent routing profile updated.", 200,
                agentService.updateProfileAndSkills(userId, request));
    }

    @PostMapping("/api/v1/workspace/routing/tickets/{ticketId}/assign")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<TicketAssignmentResultDto> routeTicket(
            @PathVariable UUID ticketId,
            @RequestBody RouteTicketRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        return APIResponse.ok("Ticket routing executed.", 200,
                routingEngineService.assignTicket(ticketId, request, actor));
    }

    @PostMapping("/api/v1/workspace/routing/tickets/{ticketId}/claim")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<TicketAssignmentResultDto> claimTicket(
            @PathVariable UUID ticketId,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        return APIResponse.ok("Ticket claimed.", 200,
                routingEngineService.claimUnassignedTicket(ticketId, actor));
    }

    @GetMapping("/api/v1/workspace/routing/tickets/{ticketId}/assignments")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<List<TicketAssignmentHistoryDto>> listTicketAssignments(@PathVariable UUID ticketId) {
        return APIResponse.ok("Assignment history loaded.", 200,
                routingEngineService.listTicketAssignments(ticketId));
    }
}
