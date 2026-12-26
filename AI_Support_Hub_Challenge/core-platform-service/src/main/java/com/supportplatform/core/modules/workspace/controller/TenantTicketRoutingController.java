package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TicketAssignmentResultDto;
import com.supportplatform.core.modules.workspace.dto.TenantTeamDtos.TenantTeamDetailDto;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService;
import com.supportplatform.core.modules.workspace.service.TenantTeamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 5 Tenant Ticket Assignment, Reassignment & Queue Management Controller:
 * POST /api/v1/tenant/tickets/{id}/assign, /claim, /reassign and GET /api/v1/tenant/queues.
 */
@RestController
@RequestMapping("/api/v1/tenant")
@RequiredArgsConstructor
public class TenantTicketRoutingController {

    private final AgentRoutingEngineService routingEngineService;
    private final TenantTeamService teamService;
    private final TicketRepository ticketRepository;

    @PostMapping("/tickets/{id}/assign")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<TicketAssignmentResultDto>> assignTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id,
            @RequestBody(required = false) RouteTicketRequest request) {
        RouteTicketRequest req = request != null ? request : new RouteTicketRequest();
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Ticket routed and assigned.", HttpStatus.OK, routingEngineService.assignTicket(id, req, principal))));
    }

    @PostMapping("/tickets/{id}/claim")
    @PreAuthorize("hasAuthority('FUNC_TICKET_WORK_ASSIGNED')")
    public ResponseEntity<APIResponse<TicketAssignmentResultDto>> claimTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Ticket claimed atomically.", HttpStatus.OK, routingEngineService.claimUnassignedTicket(id, principal))));
    }

    @PostMapping("/tickets/{id}/reassign")
    @PreAuthorize("hasAuthority('FUNC_TEAM_QUEUE_MONITOR') or hasAuthority('FUNC_TICKET_REASSIGN')")
    public ResponseEntity<APIResponse<TicketAssignmentResultDto>> reassignTicket(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
            @PathVariable UUID id,
            @RequestBody RouteTicketRequest request) {
        if (request.getMethod() == null || request.getMethod().isBlank()) {
            request.setMethod("REASSIGNMENT");
        }
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Ticket reassigned.", HttpStatus.OK, routingEngineService.assignTicket(id, request, principal))));
    }

    @GetMapping("/queues")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW') or hasAuthority('FUNC_TEAM_QUEUE_MONITOR')")
    public ResponseEntity<APIResponse<Map<String, Object>>> getQueueSnapshot(
            @AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
        List<TenantTeamDetailDto> teams = teamService.listTeams(principal);
        List<TicketEntity> openTickets = ticketRepository.findTop100ByStatusNotInOrderByCreatedAtAsc(
                List.of("RESOLVED", "CLOSED"));
        List<Map<String, Object>> unassigned = openTickets.stream()
                .filter(t -> t.getAssignedAgentId() == null)
                .map(t -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", t.getId());
                    m.put("ticketNumber", t.getTicketNumber());
                    m.put("subject", t.getSubject());
                    m.put("priority", t.getPriority());
                    m.put("categoryCode", t.getCategoryCode());
                    m.put("supportTeamId", t.getSupportTeamId());
                    m.put("status", t.getStatus());
                    m.put("queuedAtUtc", t.getQueuedAt() != null ? t.getQueuedAt().toString() : null);
                    m.put("createdAtUtc", t.getCreatedAt() != null ? t.getCreatedAt().toString() : null);
                    return m;
                })
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("teams", teams);
        payload.put("totalOpenTickets", openTickets.size());
        payload.put("unassignedCount", unassigned.size());
        payload.put("unassignedTickets", unassigned);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Tenant support queues loaded.", HttpStatus.OK, payload)));
    }
}
