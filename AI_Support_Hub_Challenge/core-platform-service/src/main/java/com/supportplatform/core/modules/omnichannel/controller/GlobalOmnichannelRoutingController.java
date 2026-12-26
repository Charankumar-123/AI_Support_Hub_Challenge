package com.supportplatform.core.modules.omnichannel.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.controller.OmnichannelWebhookController.EmailInboundWebhookPayload;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.tenant.entity.TenantChannelRouteEntity;
import com.supportplatform.core.modules.tenant.repository.TenantChannelRouteRepository;
import com.supportplatform.core.modules.tenant.service.TenantPhoneRoutingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Global tenant-agnostic webhook ingress resolving the owning organization strictly from
 * dialed WhatsApp E.164 number, Meta phone_number_id, or support email recipient address.
 */
@RestController
@RequestMapping("/api/v1/public/webhooks")
@RequiredArgsConstructor
@Slf4j
public class GlobalOmnichannelRoutingController {

    private final TenantPhoneRoutingService phoneRoutingService;
    private final TenantChannelRouteRepository channelRouteRepository;
    private final OmnichannelWebhookController webhookController;
    private final ObjectMapper objectMapper;

    @PostMapping(value = "/whatsapp", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> routeGlobalTwilioWhatsApp(
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestParam MultiValueMap<String, String> form) {
        String toNumber = form.getFirst("To");
        if (toNumber == null || toNumber.isBlank()) {
            throw new ApiException("Missing 'To' WhatsApp business number for tenant routing.", HttpStatus.BAD_REQUEST);
        }
        Map<String, Object> resolved = phoneRoutingService.resolveTenantByPhone(toNumber);
        String tenantKey = String.valueOf(resolved.get("tenantKey"));
        log.info("Resolved global Twilio WhatsApp webhook To={} -> tenantKey={}", toNumber, tenantKey);
        return webhookController.handleTwilioWhatsAppWebhook(tenantKey, webhookSecret, form);
    }

    @PostMapping(value = "/whatsapp", consumes = MediaType.APPLICATION_JSON_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> routeGlobalMetaWhatsApp(
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String hubSignature,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestBody String rawBody) {
        String phoneNumberId = extractMetaPhoneNumberId(rawBody);
        if (phoneNumberId == null) {
            throw new ApiException("Missing Meta metadata.phone_number_id for tenant routing.", HttpStatus.BAD_REQUEST);
        }
        TenantChannelRouteEntity route = channelRouteRepository
                .findByChannelTypeAndRoutingKeyAndIsActiveTrue("WHATSAPP_PHONE_ID", phoneNumberId)
                .orElseThrow(() -> new ApiException("No active organization configured for WhatsApp phone_number_id " + phoneNumberId, HttpStatus.NOT_FOUND));
        log.info("Resolved global Meta WhatsApp phone_number_id={} -> tenantKey={}", phoneNumberId, route.getTenantKey());
        return webhookController.receiveJsonWhatsAppWebhook(route.getTenantKey(), webhookSecret, hubSignature, rawBody);
    }

    @PostMapping(value = "/email", consumes = MediaType.APPLICATION_JSON_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> routeGlobalInboundEmail(
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestBody EmailInboundWebhookPayload payload) {
        String recipient = payload.getTo();
        if (recipient == null || recipient.isBlank()) {
            throw new ApiException("Recipient ('to') support email address is required for tenant routing.", HttpStatus.BAD_REQUEST);
        }
        String cleanEmail = extractEmailAddress(recipient);
        TenantChannelRouteEntity route = channelRouteRepository
                .findByChannelTypeAndRoutingKeyAndIsActiveTrue("EMAIL", cleanEmail)
                .orElseThrow(() -> new ApiException("No active organization configured for support email " + cleanEmail, HttpStatus.NOT_FOUND));
        log.info("Resolved global inbound email To={} -> tenantKey={}", cleanEmail, route.getTenantKey());
        return webhookController.handleInboundEmailWebhook(route.getTenantKey(), webhookSecret, payload);
    }

    @SuppressWarnings("unchecked")
    private String extractMetaPhoneNumberId(String rawBody) {
        try {
            Map<String, Object> payload = objectMapper.readValue(rawBody, Map.class);
            Object entryObj = payload.get("entry");
            if (!(entryObj instanceof List<?> entries) || entries.isEmpty()) return null;
            Object first = entries.get(0);
            if (!(first instanceof Map<?, ?> entryMap)) return null;
            Object changesObj = entryMap.get("changes");
            if (!(changesObj instanceof List<?> changes) || changes.isEmpty()) return null;
            Object changeFirst = changes.get(0);
            if (!(changeFirst instanceof Map<?, ?> changeMap)) return null;
            Object valueObj = changeMap.get("value");
            if (!(valueObj instanceof Map<?, ?> valueMap)) return null;
            Object metadataObj = valueMap.get("metadata");
            if (metadataObj instanceof Map<?, ?> metadataMap && metadataMap.get("phone_number_id") != null) {
                return String.valueOf(metadataMap.get("phone_number_id")).trim();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String extractEmailAddress(String raw) {
        int lt = raw.indexOf('<');
        int gt = raw.indexOf('>');
        if (lt >= 0 && gt > lt) {
            return raw.substring(lt + 1, gt).trim().toLowerCase(Locale.ROOT);
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
