package com.supportplatform.core.modules.omnichannel.controller;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OtpConfirmDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OtpRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.PublicOrganizationChannelsDto;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.function.Function;

/**
 * Public Omnichannel Customer Entry Ingress:
 * Resolves tenantKey -> OrganizationEntity from public schema, sets TenantContextHolder,
 * executes JPA repository logic strictly inside tenant_<key>, and clears TenantContextHolder in finally.
 */
@RestController
@RequestMapping("/api/v1/public/channels/{tenantKey}")
@RequiredArgsConstructor
public class OmnichannelIngressController {

    private final OmnichannelOrchestrationService orchestrationService;

    @GetMapping("/config")
    public ResponseEntity<APIResponse<PublicOrganizationChannelsDto>> getPublicConfig(@PathVariable String tenantKey) {
        PublicOrganizationChannelsDto dto = executeInTenantContext(tenantKey, orchestrationService::getPublicChannelConfig);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Organization channels loaded.", HttpStatus.OK, dto)));
    }

    @PostMapping("/web-chat/messages")
    public ResponseEntity<APIResponse<OmnichannelReplyResponseDto>> webTextChat(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OmnichannelReplyResponseDto dto = executeInTenantContext(tenantKey,
                org -> orchestrationService.handleInboundMessage(org, ChannelType.WEB_TEXT_CHAT, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Web text message processed.", HttpStatus.OK, dto)));
    }

    @PostMapping("/web-voice/messages")
    public ResponseEntity<APIResponse<OmnichannelReplyResponseDto>> webVoiceChat(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OmnichannelReplyResponseDto dto = executeInTenantContext(tenantKey,
                org -> orchestrationService.handleInboundMessage(org, ChannelType.WEB_VOICE_CHAT, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Web voice turn processed.", HttpStatus.OK, dto)));
    }

    @PostMapping("/telephone/webhook")
    public ResponseEntity<APIResponse<OmnichannelReplyResponseDto>> telephoneWebhook(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OmnichannelReplyResponseDto dto = executeInTenantContext(tenantKey,
                org -> orchestrationService.handleInboundMessage(org, ChannelType.TELEPHONE_CALL, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Telephone call turn processed.", HttpStatus.OK, dto)));
    }

    @PostMapping("/whatsapp/webhook")
    public ResponseEntity<APIResponse<OmnichannelReplyResponseDto>> whatsappWebhook(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OmnichannelReplyResponseDto dto = executeInTenantContext(tenantKey,
                org -> orchestrationService.handleInboundMessage(org, ChannelType.WHATSAPP, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("WhatsApp message processed.", HttpStatus.OK, dto)));
    }

    @PostMapping("/email/inbound")
    public ResponseEntity<APIResponse<OmnichannelReplyResponseDto>> emailInbound(
            @PathVariable String tenantKey,
            @Valid @RequestBody InboundChannelRequestDto req) {
        OmnichannelReplyResponseDto dto = executeInTenantContext(tenantKey,
                org -> orchestrationService.handleInboundMessage(org, ChannelType.EMAIL, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Inbound email processed.", HttpStatus.OK, dto)));
    }

    @PostMapping("/verify/request-otp")
    public ResponseEntity<APIResponse<Map<String, Object>>> requestOtp(
            @PathVariable String tenantKey,
            @Valid @RequestBody OtpRequestDto req) {
        Map<String, Object> result = executeInTenantContext(tenantKey,
                org -> orchestrationService.requestStepUpOtp(org, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Step-up OTP issued.", HttpStatus.OK, result)));
    }

    @PostMapping("/verify/confirm-otp")
    public ResponseEntity<APIResponse<Map<String, Object>>> confirmOtp(
            @PathVariable String tenantKey,
            @Valid @RequestBody OtpConfirmDto req) {
        Map<String, Object> result = executeInTenantContext(tenantKey,
                org -> orchestrationService.confirmStepUpOtp(org, req));
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Customer identity verified.", HttpStatus.OK, result)));
    }

    private <T> T executeInTenantContext(String tenantKey, Function<OrganizationEntity, T> action) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        try {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            return action.apply(org);
        } finally {
            TenantContextHolder.clear();
        }
    }
}
