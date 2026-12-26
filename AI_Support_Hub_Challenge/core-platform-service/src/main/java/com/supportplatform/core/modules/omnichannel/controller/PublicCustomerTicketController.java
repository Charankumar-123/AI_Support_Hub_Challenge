package com.supportplatform.core.modules.omnichannel.controller;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.widget.dto.SupportWidgetCustomerContext;
import com.supportplatform.core.modules.widget.service.SupportWidgetTokenService;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CommunicationPreferencesDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerCallbackRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerReplyRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerResolutionFeedbackRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.PublicTicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.PublicTicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.TicketTrackOtpRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.TicketTrackOtpVerifyRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.TicketTrackSessionResponse;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketAttachmentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.service.CustomerTicketPortalService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Flipkart-style Public Customer Track Ticket Portal API:
 * Strictly enforces unguessable expiring tracking tokens (`?track=...` / `X-Ticket-Track-Token`)
 * or OTP identity verification rather than exposing tickets by predictable ticket number alone.
 */
@RestController
@RequestMapping("/api/v1/public/channels/{tenantKey}/tickets")
@RequiredArgsConstructor
public class PublicCustomerTicketController {

    private final OmnichannelOrchestrationService orchestrationService;
    private final CustomerTicketPortalService portalService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SupportWidgetTokenService widgetTokenService;

    @PostMapping("/track/request-otp")
    public APIResponse<Map<String, Object>> requestTrackOtp(
            @PathVariable String tenantKey,
            @RequestBody TicketTrackOtpRequest request) {
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Verification OTP issued.", 200,
                portalService.requestTrackTicketOtp(request.getTicketNumber(), request.getContactHandle())));
    }

    @PostMapping("/track/verify-otp")
    public APIResponse<TicketTrackSessionResponse> verifyTrackOtp(
            @PathVariable String tenantKey,
            @RequestBody TicketTrackOtpVerifyRequest request) {
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Ticket verified. Tracking session unlocked.", 200,
                portalService.verifyTrackTicketOtp(
                        request.getTicketNumber(), request.getContactHandle(), request.getOtpCode())));
    }

    @GetMapping
    public APIResponse<PagedResponse<PublicTicketSummaryDto>> listMyTickets(
            @PathVariable String tenantKey,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestHeader(name = "Authorization", required = false) String authHeader,
            @RequestHeader(name = "X-Support-Token", required = false) String supportTokenHeader,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (hasTrackToken(trackToken, headerToken)) {
            String effectiveToken = resolveToken(trackToken, headerToken);
            return inTenant(tenantKey, () -> APIResponse.ok(
                    "Customer tickets loaded.", 200,
                    portalService.listMyTicketsByToken(effectiveToken, page, size)));
        }
        return executeWithCustomerSupportToken(tenantKey, authHeader, supportTokenHeader, ctx ->
                APIResponse.ok("Customer tickets loaded.", 200,
                        portalService.listMyTicketsForCustomerId(ctx.customerId(), page, size)));
    }

    @GetMapping("/{ticketNumber}")
    public APIResponse<PublicTicketDetailDto> getMyTicket(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestHeader(name = "Authorization", required = false) String authHeader,
            @RequestHeader(name = "X-Support-Token", required = false) String supportTokenHeader) {
        if (hasTrackToken(trackToken, headerToken)) {
            String effectiveToken = resolveToken(trackToken, headerToken);
            return inTenant(tenantKey, () -> APIResponse.ok(
                    "Ticket details loaded.", 200,
                    portalService.getMyTicketDetailByToken(effectiveToken, ticketNumber)));
        }
        return executeWithCustomerSupportToken(tenantKey, authHeader, supportTokenHeader, ctx ->
                APIResponse.ok("Ticket details loaded.", 200,
                        portalService.getMyTicketDetailForCustomerId(ctx.customerId(), ticketNumber)));
    }

    @PostMapping("/{ticketNumber}/reply")
    public APIResponse<PublicTicketDetailDto> replyToTicket(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestBody CustomerReplyRequest request) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Reply sent to your assigned support specialist.", 200,
                portalService.submitCustomerReplyByToken(effectiveToken, ticketNumber, request.getMessage())));
    }

    @PostMapping("/{ticketNumber}/attachments")
    public APIResponse<TicketAttachmentDto> uploadAttachment(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestBody UploadAttachmentRequestDto request) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Attachment uploaded to ticket.", 201,
                portalService.uploadCustomerAttachmentByToken(effectiveToken, ticketNumber, request)));
    }

    @GetMapping("/{ticketNumber}/attachments/{attachmentId}/download")
    public ResponseEntity<byte[]> downloadAttachment(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @PathVariable UUID attachmentId,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        var file = inTenant(tenantKey, () ->
                portalService.downloadOwnedAttachmentByToken(effectiveToken, ticketNumber, attachmentId));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .contentType(MediaType.parseMediaType(file.contentType()))
                .body(file.bytes());
    }

    @PostMapping("/{ticketNumber}/callback")
    public APIResponse<PublicTicketDetailDto> requestCallback(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestBody(required = false) CustomerCallbackRequest request) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Callback request logged for specialist.", 200,
                portalService.requestCallbackByToken(effectiveToken, ticketNumber, request)));
    }

    @PostMapping("/{ticketNumber}/resolution-feedback")
    public APIResponse<PublicTicketDetailDto> submitResolutionFeedback(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestBody CustomerResolutionFeedbackRequest request) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Resolution feedback recorded.", 200,
                portalService.submitResolutionFeedbackByToken(effectiveToken, ticketNumber, request)));
    }

    @PutMapping("/{ticketNumber}/preferences")
    public APIResponse<CommunicationPreferencesDto> updateCommunicationPreferences(
            @PathVariable String tenantKey,
            @PathVariable String ticketNumber,
            @RequestParam(name = "track", required = false) String trackToken,
            @RequestHeader(name = "X-Ticket-Track-Token", required = false) String headerToken,
            @RequestBody CommunicationPreferencesDto request) {
        String effectiveToken = resolveToken(trackToken, headerToken);
        return inTenant(tenantKey, () -> APIResponse.ok(
                "Communication preferences updated.", 200,
                portalService.updatePreferencesByToken(effectiveToken, ticketNumber, request)));
    }

    private boolean hasTrackToken(String queryToken, String headerToken) {
        return (queryToken != null && !queryToken.isBlank()) || (headerToken != null && !headerToken.isBlank());
    }

    private <T> T executeWithCustomerSupportToken(
            String pathTenantKey,
            String authHeader,
            String supportTokenHeader,
            java.util.function.Function<SupportWidgetCustomerContext, T> fn) {
        if (widgetTokenService != null
                && ((authHeader != null && !authHeader.isBlank()) || (supportTokenHeader != null && !supportTokenHeader.isBlank()))) {
            return widgetTokenService.executeAuthenticated(authHeader, supportTokenHeader, null, ctx -> {
                if (!ctx.organization().getTenantKey().equalsIgnoreCase(pathTenantKey.trim())) {
                    throw new ApiException(
                            "Cross-tenant customer portal access denied.",
                            HttpStatus.FORBIDDEN);
                }
                return fn.apply(ctx);
            });
        }
        throw new ApiException(
                "Secure ticket tracking token is required. Verify via OTP or open your ticket tracking link.",
                HttpStatus.UNAUTHORIZED);
    }

    private String resolveToken(String queryToken, String headerToken) {
        if (queryToken != null && !queryToken.isBlank()) return queryToken.trim();
        if (headerToken != null && !headerToken.isBlank()) return headerToken.trim();
        throw new ApiException(
                "Secure ticket tracking token is required. Verify via OTP or open your ticket tracking link.",
                HttpStatus.UNAUTHORIZED);
    }

    private <T> T inTenant(String tenantKey, Supplier<T> action) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            return action.get();
        } finally {
            TenantContextHolder.clear();
        }
    }
}
