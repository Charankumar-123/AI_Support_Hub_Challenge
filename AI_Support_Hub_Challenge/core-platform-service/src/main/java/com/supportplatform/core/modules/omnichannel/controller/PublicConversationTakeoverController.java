package com.supportplatform.core.modules.omnichannel.controller;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.ConversationOwnershipDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.PublicConversationPollDto;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RequestHumanTakeoverRequest;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Customer-facing live polling & human-handoff endpoints scoped strictly by verified customer handle.
 */
@RestController
@RequestMapping("/api/v1/public/channels/{tenantKey}/conversations")
@RequiredArgsConstructor
public class PublicConversationTakeoverController {

    private final OmnichannelOrchestrationService orchestrationService;
    private final ConversationOwnershipService ownershipService;

    @GetMapping("/{conversationId}/messages")
    public APIResponse<PublicConversationPollDto> pollConversationMessages(
            @PathVariable String tenantKey,
            @PathVariable UUID conversationId,
            @RequestParam("handle") String customerHandle) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            return APIResponse.ok("Messages loaded.", 200,
                    ownershipService.pollPublicConversation(conversationId, customerHandle));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/{conversationId}/request-human")
    public APIResponse<ConversationOwnershipDto> requestHumanAgent(
            @PathVariable String tenantKey,
            @PathVariable UUID conversationId,
            @RequestParam("handle") String customerHandle,
            @RequestBody(required = false) RequestHumanTakeoverRequest request) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            String reason = request != null && request.getReason() != null
                    ? request.getReason()
                    : "Customer clicked Speak to Human Agent";
            return APIResponse.ok("Human specialist requested.", 200,
                    ownershipService.requestHumanByCustomerHandle(conversationId, customerHandle, reason));
        } finally {
            TenantContextHolder.clear();
        }
    }
}
