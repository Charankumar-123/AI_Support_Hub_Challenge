package com.supportplatform.core.modules.workspace.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationDetailDto;
import com.supportplatform.core.modules.workspace.dto.response.ConversationWorkspaceDtos.ConversationSummaryDto;
import com.supportplatform.core.modules.workspace.service.ConversationWorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspace/conversations")
@RequiredArgsConstructor
public class ConversationWorkspaceController {

    private final ConversationWorkspaceService conversationService;

    @GetMapping
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW') or hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<PagedResponse<ConversationSummaryDto>>> listConversations(
            @RequestParam(required = false) String channelType,
            @RequestParam(required = false) String resolutionType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        var result = conversationService.listConversations(channelType, resolutionType, page, size);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversations loaded.", HttpStatus.OK, result)));
    }

    @GetMapping("/{conversationId}")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW') or hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<ConversationDetailDto>> getConversationDetail(
            @PathVariable UUID conversationId) {
        var result = conversationService.getConversationDetail(conversationId);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversation detail loaded.", HttpStatus.OK, result)));
    }

    @PostMapping("/{conversationId}/summarize")
    @PreAuthorize("hasAuthority('FUNC_TICKET_QUEUE_VIEW') or hasAuthority('FUNC_ORG_OVERVIEW_VIEW')")
    public ResponseEntity<APIResponse<ConversationDetailDto>> regenerateSummary(
            @PathVariable UUID conversationId) {
        var result = conversationService.regenerateSummary(conversationId);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Conversation summary refreshed.", HttpStatus.OK, result)));
    }
}
