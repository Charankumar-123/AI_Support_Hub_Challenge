package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentReplyRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.AgentTransferHistoryDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.ConversationOwnershipDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.PublicMessageDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.ReleaseToAiRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RequestHumanTakeoverRequest;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TakeoverQueueItemDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.TransferConversationRequest;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Live human agent takeover queue, atomic ownership transitions,
 * agent chat/voice replies, agent-to-agent transfers, and release-to-AI endpoints.
 */
@RestController
@RequestMapping("/api/v1/workspace/takeovers")
@RequiredArgsConstructor
public class ConversationTakeoverController {

    private final ConversationOwnershipService ownershipService;

    @GetMapping("/queue")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<PagedResponse<TakeoverQueueItemDto>> listTakeoverQueue(
            @RequestParam(defaultValue = "ALL") String state,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        int clampedSize = Math.min(100, Math.max(1, size));
        Page<TakeoverQueueItemDto> result = ownershipService.listTakeoverQueue(
                state, PageRequest.of(Math.max(0, page), clampedSize));
        return APIResponse.ok("Takeover queue loaded.", 200, PagedResponse.of(result, result.getContent()));
    }

    @GetMapping("/{conversationId}/ownership")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> getOwnership(@PathVariable UUID conversationId) {
        return APIResponse.ok("Ownership state loaded.", 200,
                ownershipService.getOrInitializeOwnership(conversationId));
    }

    @PostMapping("/{conversationId}/request-human")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> requestHuman(
            @PathVariable UUID conversationId,
            @RequestBody(required = false) RequestHumanTakeoverRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        String reason = request != null ? request.getReason() : "Escalated for human takeover";
        String summary = request != null ? request.getAiSummary() : null;
        return APIResponse.ok("Conversation queued for human takeover.", 200,
                ownershipService.requestHumanHandoff(conversationId, reason, summary, "GENERAL", "HIGH", actor));
    }

    @PostMapping("/{conversationId}/accept")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> acceptTakeover(
            @PathVariable UUID conversationId,
            @RequestBody(required = false) RequestHumanTakeoverRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        String note = request != null ? request.getReason() : null;
        return APIResponse.ok("Live takeover accepted. AI assistant paused.", 200,
                ownershipService.acceptTakeover(conversationId, actor, note));
    }

    @PostMapping("/{conversationId}/reply")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<PublicMessageDto> sendAgentReply(
            @PathVariable UUID conversationId,
            @RequestBody AgentReplyRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        boolean speakVoice = Boolean.TRUE.equals(request.getSpeakVoice());
        return APIResponse.ok("Agent reply delivered.", 200,
                ownershipService.sendAgentReply(conversationId, actor, request.getContent(), speakVoice));
    }

    @PostMapping("/{conversationId}/transfer")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> transferConversation(
            @PathVariable UUID conversationId,
            @RequestBody TransferConversationRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        return APIResponse.ok("Conversation transferred to specialist.", 200,
                ownershipService.transferConversation(conversationId, request.getTargetAgentId(), request.getReason(), actor));
    }

    @PostMapping("/{conversationId}/release")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> releaseToAi(
            @PathVariable UUID conversationId,
            @RequestBody(required = false) ReleaseToAiRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        String reason = request != null ? request.getReason() : null;
        return APIResponse.ok("Conversation returned to AI assistant.", 200,
                ownershipService.releaseBackToAi(conversationId, reason, actor));
    }

    @PostMapping("/{conversationId}/complete")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<ConversationOwnershipDto> completeConversation(
            @PathVariable UUID conversationId,
            @RequestBody(required = false) ReleaseToAiRequest request,
            @AuthenticationPrincipal AuthenticatedUserPrincipal actor) {
        String reason = request != null ? request.getReason() : null;
        return APIResponse.ok("Conversation marked as resolved.", 200,
                ownershipService.completeByAgent(conversationId, reason, actor));
    }

    @GetMapping("/{conversationId}/transfers")
    @PreAuthorize("hasAnyAuthority('ROLE_ORG_ADMIN','ROLE_SUPPORT_MANAGER','ROLE_SUPERVISOR','ROLE_SUPPORT_AGENT')")
    public APIResponse<List<AgentTransferHistoryDto>> listTransferHistory(@PathVariable UUID conversationId) {
        return APIResponse.ok("Transfer history loaded.", 200,
                ownershipService.listTransferHistory(conversationId));
    }
}
