package com.supportplatform.core.modules.platformops.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.platformops.dto.PlatformOrganizationDtos.InvitationPreviewDto;
import com.supportplatform.core.modules.platformops.service.TenantAdminInvitationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Non-authenticated public preview endpoint for Tenant Admin invitation activation page.
 */
@RestController
@RequestMapping("/api/v1/public/invitations")
@RequiredArgsConstructor
public class PublicInvitationController {

    private final TenantAdminInvitationService invitationService;

    @GetMapping("/preview")
    public ResponseEntity<APIResponse<InvitationPreviewDto>> previewInvitation(@RequestParam String token) {
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>(
                "Invitation details loaded.",
                HttpStatus.OK,
                invitationService.previewInvitation(token))));
    }
}
