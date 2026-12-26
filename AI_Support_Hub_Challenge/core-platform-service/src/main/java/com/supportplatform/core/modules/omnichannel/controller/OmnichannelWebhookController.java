package com.supportplatform.core.modules.omnichannel.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.entity.OmnichannelWebhookEventEntity;
import com.supportplatform.core.modules.omnichannel.repository.ChannelMessageDeliveryRepository;
import com.supportplatform.core.modules.omnichannel.repository.OmnichannelWebhookEventRepository;
import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.omnichannel.service.OmnichannelOrchestrationService;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.TicketAttachmentService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Production Webhook Endpoints for WhatsApp (Twilio & Meta Cloud API) and Email (SendGrid/Mailgun/SES/Postmark).
 * Supports HMAC signature verification, duplicate-event deduplication, delivery status tracking,
 * email In-Reply-To / ticket number threading, multipart/media attachments, and auto-acknowledgements.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/public/webhooks/{tenantKey}")
@RequiredArgsConstructor
public class OmnichannelWebhookController {

    private static final Pattern TICKET_REF_PATTERN = Pattern.compile("\\b(?:TKT|TCK)-\\d{3,10}\\b", Pattern.CASE_INSENSITIVE);
    private static final long MAX_ATTACHMENT_BYTES = 10L * 1024L * 1024L;

    private final OmnichannelOrchestrationService orchestrationService;
    private final TicketAttachmentService attachmentService;
    private final TicketRepository ticketRepository;

    @Autowired(required = false)
    private ChannelOutboundDispatcherService outboundDispatcher;

    @Autowired(required = false)
    private OmnichannelWebhookEventRepository webhookEventRepository;

    @Autowired(required = false)
    private ChannelMessageDeliveryRepository deliveryRepository;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    @Value("${platform.channels.whatsapp.meta.verify-token:edesk-whatsapp-verify-2026}")
    private String metaVerifyToken;

    @Value("${platform.channels.webhook-shared-secret:}")
    private String configuredWebhookSecret;

    @GetMapping("/whatsapp")
    public ResponseEntity<String> verifyMetaWhatsAppWebhook(
            @PathVariable String tenantKey,
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String verifyToken,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        if ("subscribe".equals(mode) && metaVerifyToken.equals(verifyToken) && challenge != null) {
            return ResponseEntity.ok(challenge);
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
    }

    /**
     * Twilio WhatsApp Form-UrlEncoded Webhook (inbound messages, attachments, and delivery status callbacks).
     */
    @PostMapping(value = "/whatsapp", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> handleTwilioWhatsAppWebhook(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestParam MultiValueMap<String, String> form) {
        if (!isWebhookAuthorized(webhookSecret)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("<Response />");
        }
        String messageSid = firstNonBlank(form.getFirst("MessageSid"), form.getFirst("SmsSid"));
        String messageStatus = firstNonBlank(form.getFirst("MessageStatus"), form.getFirst("SmsStatus"));
        String from = form.getFirst("From");
        String profileName = form.getFirst("ProfileName");
        String body = form.getFirst("Body");
        String mediaUrl = form.getFirst("MediaUrl0");
        String mediaType = form.getFirst("MediaContentType0");

        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            // Twilio status callback (sent/delivered/read/failed) with no customer body
            if (messageStatus != null && (body == null || body.isBlank()) && (mediaUrl == null || mediaUrl.isBlank())) {
                updateDeliveryStatus(messageSid, messageStatus, form.getFirst("ErrorMessage"));
                return ResponseEntity.ok("<Response />");
            }
            if (isDuplicateWebhookEvent("WHATSAPP", messageSid)) {
                return ResponseEntity.ok("<Response />");
            }
            recordWebhookEvent("WHATSAPP", messageSid, from + ": " + truncate(body, 120));

            String normalizedText = (body != null ? body.trim() : "")
                    + (mediaUrl != null && !mediaUrl.isBlank() ? "\n[WhatsApp Attachment (" + mediaType + "): " + mediaUrl + "]" : "");

            OmnichannelReplyResponseDto reply = orchestrationService.handleInboundMessage(
                    org,
                    ChannelType.WHATSAPP,
                    InboundChannelRequestDto.builder()
                            .senderHandle(from != null ? from : "+0000000000")
                            .senderName(profileName != null ? profileName : "WhatsApp Customer")
                            .message(normalizedText.isBlank() ? "Sent WhatsApp attachment" : normalizedText)
                            .build());
            String safeMsg = escapeXml(reply.getReplyText() != null ? reply.getReplyText() : "Message received.");
            return ResponseEntity.ok("<Response><Message>" + safeMsg + "</Message></Response>");
        } finally {
            TenantContextHolder.clear();
        }
    }

    /**
     * Meta WhatsApp Cloud API / Generic JSON WhatsApp Webhook with raw-body X-Hub-Signature-256 verification.
     */
    @PostMapping(value = "/whatsapp", consumes = MediaType.APPLICATION_JSON_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> receiveJsonWhatsAppWebhook(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String metaSignature,
            @RequestBody String rawBody) {
        if (!isWebhookAuthorized(webhookSecret)) {
            throw new ApiException("Invalid webhook secret.", HttpStatus.FORBIDDEN);
        }
        if (outboundDispatcher != null && !outboundDispatcher.verifyMetaSignature(rawBody, metaSignature)) {
            throw new ApiException("Invalid Meta webhook signature.", HttpStatus.FORBIDDEN);
        }
        WhatsAppJsonWebhookPayload payload = parseWhatsAppJson(rawBody);
        return processWhatsAppJsonPayload(tenantKey, payload);
    }

    /**
     * Programmatic entry point used by internal callers & unit tests.
     */
    public APIResponse<OmnichannelReplyResponseDto> handleJsonWhatsAppWebhook(
            String tenantKey,
            String webhookSecret,
            WhatsAppJsonWebhookPayload payload) {
        if (!isWebhookAuthorized(webhookSecret)) {
            throw new ApiException("Invalid webhook secret.", HttpStatus.FORBIDDEN);
        }
        return processWhatsAppJsonPayload(tenantKey, payload);
    }

    private APIResponse<OmnichannelReplyResponseDto> processWhatsAppJsonPayload(
            String tenantKey, WhatsAppJsonWebhookPayload payload) {
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        if (payload.isStatusOnlyNotification()) {
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            try {
                for (Map<String, Object> st : payload.extractStatusUpdates()) {
                    String statusId = st.get("id") != null ? String.valueOf(st.get("id")) : null;
                    String statusVal = st.get("status") != null ? String.valueOf(st.get("status")) : null;
                    String errMsg = payload.extractStatusError(st);
                    updateDeliveryStatus(statusId, statusVal, errMsg);
                }
            } finally {
                TenantContextHolder.clear();
            }
            return APIResponse.ok("WhatsApp status callback processed.", 200, null);
        }

        String handle = payload.resolveFrom();
        String name = payload.resolveName();
        String text = payload.resolveMessage();
        String externalEventId = payload.resolveMessageId();

        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        OmnichannelReplyResponseDto reply;
        try {
            if (isDuplicateWebhookEvent("WHATSAPP", externalEventId)) {
                return APIResponse.ok("Duplicate WhatsApp webhook event ignored.", 200, null);
            }
            recordWebhookEvent("WHATSAPP", externalEventId, handle + ": " + truncate(text, 120));

            List<InboundAttachmentItem> attachments = new ArrayList<>();
            if (payload.getAttachments() != null) {
                attachments.addAll(payload.getAttachments());
            }
            String mediaId = payload.resolveMediaId();
            if (mediaId != null && outboundDispatcher != null) {
                var downloaded = outboundDispatcher.downloadMetaWhatsAppMedia(mediaId);
                if (downloaded != null) {
                    InboundAttachmentItem mediaItem = new InboundAttachmentItem();
                    mediaItem.setFileName(downloaded.fileName());
                    mediaItem.setContentType(downloaded.contentType());
                    mediaItem.setDataBase64(downloaded.dataBase64());
                    attachments.add(mediaItem);
                }
            }

            reply = orchestrationService.handleInboundMessage(
                    org,
                    ChannelType.WHATSAPP,
                    InboundChannelRequestDto.builder()
                            .senderHandle(handle)
                            .senderName(name)
                            .message(text)
                            .build());
            attachBase64Attachments(reply.getTicketId(), attachments);
        } finally {
            TenantContextHolder.clear();
        }

        if (outboundDispatcher != null && reply.getReplyText() != null && !reply.getReplyText().isBlank()
                && !"+0000000000".equals(handle)) {
            String waBody = reply.getTicketNumber() != null
                    ? "[" + reply.getTicketNumber() + "] " + reply.getReplyText()
                    : reply.getReplyText();
            var dispatchRes = outboundDispatcher.sendWhatsApp(handle, waBody);
            TenantContextHolder.setTenantSchema(org.getTenantSchema());
            try {
                outboundDispatcher.recordDelivery(
                        reply.getConversationId(),
                        reply.getTicketId(),
                        reply.getCustomerId(),
                        "WHATSAPP",
                        outboundDispatcher.resolveWhatsAppProviderName(),
                        handle,
                        null,
                        dispatchRes,
                        Instant.now());
            } finally {
                TenantContextHolder.clear();
            }
        }
        return APIResponse.ok("WhatsApp message processed.", 200, reply);
    }

    /**
     * Inbound Email Webhook (JSON: Postmark / Resend / Cloudmailin / Custom Parse).
     */
    @PostMapping(value = "/email", consumes = MediaType.APPLICATION_JSON_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> handleInboundEmailWebhook(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestBody EmailInboundWebhookPayload payload) {
        if (!isWebhookAuthorized(webhookSecret)) {
            throw new ApiException("Invalid webhook secret.", HttpStatus.FORBIDDEN);
        }
        String body = payload.getText() != null && !payload.getText().isBlank()
                ? payload.getText() : payload.getHtmlFallback();
        return processInboundEmail(
                tenantKey,
                payload.getFrom(),
                payload.getFromName(),
                payload.getSubject(),
                body,
                payload.getMessageId(),
                firstNonBlank(payload.getInReplyTo(), payload.getReferences()),
                payload.getAttachments());
    }

    /**
     * Inbound Email Webhook (SendGrid Inbound Parse multipart/form-data with uploaded file attachments).
     */
    @PostMapping(value = "/email", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> handleInboundMultipartEmailWebhook(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            MultipartHttpServletRequest request) {
        if (!isWebhookAuthorized(webhookSecret)) {
            throw new ApiException("Invalid webhook secret.", HttpStatus.FORBIDDEN);
        }
        String rawFrom = firstNonBlank(request.getParameter("from"), request.getParameter("From"), request.getParameter("sender"));
        String subject = firstNonBlank(request.getParameter("subject"), request.getParameter("Subject"));
        String body = firstNonBlank(
                request.getParameter("stripped-text"),
                request.getParameter("text"),
                request.getParameter("body-plain"),
                stripHtml(firstNonBlank(request.getParameter("html"), request.getParameter("body-html"))));
        String messageId = firstNonBlank(request.getParameter("Message-Id"), request.getParameter("message-id"));
        String inReplyTo = firstNonBlank(
                request.getParameter("In-Reply-To"),
                request.getParameter("in-reply-to"),
                request.getParameter("References"),
                extractHeaderFromRawHeaders(request.getParameter("headers"), "In-Reply-To"));

        List<InboundAttachmentItem> extractedFiles = extractMultipartAttachments(request.getMultiFileMap());
        String parsedEmail = extractEmailAddress(rawFrom);
        String parsedName = extractDisplayName(rawFrom, parsedEmail);
        return processInboundEmail(tenantKey, parsedEmail, parsedName, subject, body, messageId, inReplyTo, extractedFiles);
    }

    /**
     * Inbound Email Webhook (Mailgun / SendGrid x-www-form-urlencoded).
     */
    @PostMapping(value = "/email", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public APIResponse<OmnichannelReplyResponseDto> handleInboundFormEmailWebhook(
            @PathVariable String tenantKey,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret,
            @RequestParam MultiValueMap<String, String> form) {
        if (!isWebhookAuthorized(webhookSecret)) {
            throw new ApiException("Invalid webhook secret.", HttpStatus.FORBIDDEN);
        }
        String rawFrom = firstNonBlank(form.getFirst("from"), form.getFirst("From"), form.getFirst("sender"));
        String subject = firstNonBlank(form.getFirst("subject"), form.getFirst("Subject"));
        String body = firstNonBlank(
                form.getFirst("stripped-text"),
                form.getFirst("text"),
                form.getFirst("body-plain"),
                stripHtml(firstNonBlank(form.getFirst("html"), form.getFirst("body-html"))));
        String messageId = firstNonBlank(form.getFirst("Message-Id"), form.getFirst("message-id"));
        String inReplyTo = firstNonBlank(
                form.getFirst("In-Reply-To"),
                form.getFirst("in-reply-to"),
                form.getFirst("References"));
        String parsedEmail = extractEmailAddress(rawFrom);
        String parsedName = extractDisplayName(rawFrom, parsedEmail);
        return processInboundEmail(tenantKey, parsedEmail, parsedName, subject, body, messageId, inReplyTo, List.of());
    }

    private APIResponse<OmnichannelReplyResponseDto> processInboundEmail(
            String tenantKey,
            String rawFrom,
            String fromName,
            String subject,
            String bodyText,
            String messageId,
            String inReplyTo,
            List<InboundAttachmentItem> attachments) {
        String emailAddress = extractEmailAddress(rawFrom);
        String displayName = (fromName != null && !fromName.isBlank()) ? fromName.trim() : extractDisplayName(rawFrom, emailAddress);
        OrganizationEntity org = orchestrationService.resolveActiveOrg(tenantKey);
        TenantContextHolder.setTenantSchema(org.getTenantSchema());
        try {
            if (isDuplicateWebhookEvent("EMAIL", messageId)) {
                return APIResponse.ok("Duplicate inbound email event ignored.", 200, null);
            }
            recordWebhookEvent("EMAIL", messageId, emailAddress + ": " + truncate(subject, 120));

            UUID matchedConversationId = resolveExistingEmailThreadConversationId(subject, inReplyTo);

            OmnichannelReplyResponseDto reply = orchestrationService.handleInboundMessage(
                    org,
                    ChannelType.EMAIL,
                    InboundChannelRequestDto.builder()
                            .conversationId(matchedConversationId)
                            .senderHandle(emailAddress)
                            .senderName(displayName)
                            .subject(subject)
                            .message(bodyText != null && !bodyText.isBlank() ? bodyText : "Inbound email attachment received")
                            .build());
            if (messageId != null && !messageId.isBlank() && reply.getTicketId() != null) {
                ticketRepository.findById(reply.getTicketId()).ifPresent(t -> {
                    if (t.getExternalThreadId() == null) {
                        t.setExternalThreadId(messageId.trim());
                        ticketRepository.save(t);
                    }
                });
            }
            attachBase64Attachments(reply.getTicketId(), attachments);
            return APIResponse.ok("Inbound email processed.", 200, reply);
        } finally {
            TenantContextHolder.clear();
        }
    }

    private UUID resolveExistingEmailThreadConversationId(String subject, String inReplyTo) {
        if (inReplyTo != null && !inReplyTo.isBlank()) {
            for (String token : inReplyTo.trim().split("\\s+")) {
                Optional<TicketEntity> byThread = ticketRepository.findByExternalThreadIdIgnoreCase(token.trim());
                if (byThread.isPresent() && byThread.get().getConversationId() != null) {
                    return byThread.get().getConversationId();
                }
            }
        }
        if (subject != null && !subject.isBlank()) {
            Matcher matcher = TICKET_REF_PATTERN.matcher(subject);
            if (matcher.find()) {
                String ticketNumber = matcher.group().toUpperCase();
                Optional<TicketEntity> byNum = ticketRepository.findByTicketNumberIgnoreCase(ticketNumber);
                if (byNum.isPresent() && byNum.get().getConversationId() != null) {
                    return byNum.get().getConversationId();
                }
            }
        }
        return null;
    }

    private void updateDeliveryStatus(String providerMessageId, String rawStatus, String errorMessage) {
        if (deliveryRepository == null || providerMessageId == null || providerMessageId.isBlank()
                || rawStatus == null || rawStatus.isBlank()) {
            return;
        }
        String normalizedStatus = rawStatus.trim().toUpperCase();
        deliveryRepository.findFirstByProviderMessageIdOrderByCreatedAtDesc(providerMessageId.trim())
                .ifPresent(entry -> {
                    entry.setDeliveryStatus(normalizedStatus);
                    if (errorMessage != null && !errorMessage.isBlank()) {
                        entry.setErrorMessage(truncate(errorMessage, 480));
                    }
                    deliveryRepository.save(entry);
                });
    }

    private boolean isDuplicateWebhookEvent(String channelType, String externalEventId) {
        if (webhookEventRepository == null || externalEventId == null || externalEventId.isBlank()) {
            return false;
        }
        return webhookEventRepository.existsByChannelTypeAndExternalEventId(channelType, externalEventId.trim());
    }

    private void recordWebhookEvent(String channelType, String externalEventId, String summary) {
        if (webhookEventRepository == null || externalEventId == null || externalEventId.isBlank()) {
            return;
        }
        try {
            webhookEventRepository.save(OmnichannelWebhookEventEntity.builder()
                    .id(UUID.randomUUID())
                    .channelType(channelType)
                    .externalEventId(externalEventId.trim())
                    .payloadSummary(truncate(summary, 480))
                    .build());
        } catch (Exception ex) {
            log.debug("Webhook event already persisted for {}: {}", externalEventId, ex.getMessage());
        }
    }

    private List<InboundAttachmentItem> extractMultipartAttachments(MultiValueMap<String, MultipartFile> filesMap) {
        if (filesMap == null || filesMap.isEmpty()) {
            return List.of();
        }
        List<InboundAttachmentItem> out = new ArrayList<>();
        for (List<MultipartFile> group : filesMap.values()) {
            for (MultipartFile file : group) {
                if (file == null || file.isEmpty() || file.getSize() > MAX_ATTACHMENT_BYTES) {
                    continue;
                }
                try {
                    InboundAttachmentItem item = new InboundAttachmentItem();
                    item.setFileName(file.getOriginalFilename() != null ? file.getOriginalFilename() : "email-attachment");
                    item.setContentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream");
                    item.setDataBase64(Base64.getEncoder().encodeToString(file.getBytes()));
                    out.add(item);
                } catch (Exception ex) {
                    log.warn("Skipped multipart email attachment: {}", ex.getMessage());
                }
            }
        }
        return out;
    }

    private WhatsAppJsonWebhookPayload parseWhatsAppJson(String rawBody) {
        try {
            ObjectMapper mapper = objectMapper != null ? objectMapper : new ObjectMapper();
            return mapper.readValue(rawBody, WhatsAppJsonWebhookPayload.class);
        } catch (Exception ex) {
            throw new ApiException("Invalid JSON payload in WhatsApp webhook.", HttpStatus.BAD_REQUEST);
        }
    }

    private String extractHeaderFromRawHeaders(String rawHeaders, String targetHeader) {
        if (rawHeaders == null || rawHeaders.isBlank()) {
            return null;
        }
        for (String line : rawHeaders.split("\\r?\\n")) {
            if (line.toLowerCase().startsWith(targetHeader.toLowerCase() + ":")) {
                return line.substring(targetHeader.length() + 1).trim();
            }
        }
        return null;
    }

    private String extractEmailAddress(String rawFrom) {
        if (rawFrom == null || rawFrom.isBlank()) {
            return "unknown@customer.local";
        }
        int lt = rawFrom.indexOf('<');
        int gt = rawFrom.indexOf('>', lt + 1);
        if (lt >= 0 && gt > lt) {
            return rawFrom.substring(lt + 1, gt).trim().toLowerCase();
        }
        return rawFrom.trim().toLowerCase();
    }

    private String extractDisplayName(String rawFrom, String fallbackEmail) {
        if (rawFrom != null) {
            int lt = rawFrom.indexOf('<');
            if (lt > 0) {
                String name = rawFrom.substring(0, lt).replace("\"", "").trim();
                if (!name.isBlank()) {
                    return name;
                }
            }
        }
        return fallbackEmail;
    }

    private String firstNonBlank(String... values) {
        if (values == null) return null;
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return null;
    }

    private String stripHtml(String html) {
        return html != null ? html.replaceAll("<[^>]+>", " ").trim() : null;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    private void attachBase64Attachments(UUID ticketId, List<InboundAttachmentItem> items) {
        if (ticketId == null || items == null || items.isEmpty()) {
            return;
        }
        for (InboundAttachmentItem item : items) {
            if (item.getDataBase64() == null || item.getDataBase64().isBlank()) continue;
            try {
                attachmentService.uploadAttachment(
                        null,
                        ticketId,
                        UploadAttachmentRequestDto.builder()
                                .fileName(item.getFileName() != null ? item.getFileName() : "attachment")
                                .contentType(item.getContentType() != null ? item.getContentType() : "application/octet-stream")
                                .dataBase64(item.getDataBase64())
                                .build());
            } catch (Exception ex) {
                log.warn("Skipped invalid webhook attachment {}: {}", item.getFileName(), ex.getMessage());
            }
        }
    }

    private boolean isWebhookAuthorized(String secret) {
        if (configuredWebhookSecret == null || configuredWebhookSecret.isBlank()) {
            return true;
        }
        if (secret == null || secret.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8),
                configuredWebhookSecret.getBytes(StandardCharsets.UTF_8));
    }

    private String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Data
    public static class InboundAttachmentItem {
        private String fileName;
        private String contentType;
        private String dataBase64;
    }

    @Data
    public static class EmailInboundWebhookPayload {
        private String to;
        private String from;
        private String fromName;
        private String subject;
        private String text;
        private String html;
        private String messageId;
        private String inReplyTo;
        private String references;
        private List<InboundAttachmentItem> attachments;

        public String getHtmlFallback() {
            return html != null ? html.replaceAll("<[^>]+>", " ").trim() : "Email attachment received";
        }
    }

    @Data
    public static class WhatsAppJsonWebhookPayload {
        private String messageId;
        private String from;
        private String senderName;
        private String message;
        private List<Map<String, Object>> entry;
        private List<InboundAttachmentItem> attachments;

        @SuppressWarnings("unchecked")
        public boolean isStatusOnlyNotification() {
            if ((from != null && !from.isBlank()) || (message != null && !message.isBlank())) {
                return false;
            }
            if (entry == null || entry.isEmpty()) {
                return false;
            }
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var msgs = (List<Map<String, Object>>) value.get("messages");
                return msgs == null || msgs.isEmpty();
            } catch (Exception e) {
                return false;
            }
        }

        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> extractStatusUpdates() {
            if (entry == null || entry.isEmpty()) return List.of();
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var statuses = (List<Map<String, Object>>) value.get("statuses");
                return statuses != null ? statuses : List.of();
            } catch (Exception e) {
                return List.of();
            }
        }

        @SuppressWarnings("unchecked")
        public String extractStatusError(Map<String, Object> statusObj) {
            if (statusObj == null) return null;
            try {
                var errors = (List<Map<String, Object>>) statusObj.get("errors");
                if (errors != null && !errors.isEmpty()) {
                    Object title = errors.get(0).get("title");
                    Object msg = errors.get(0).get("message");
                    return title != null ? String.valueOf(title) : (msg != null ? String.valueOf(msg) : null);
                }
            } catch (Exception ignored) {
            }
            return null;
        }

        @SuppressWarnings("unchecked")
        public String resolveMessageId() {
            if (messageId != null && !messageId.isBlank()) return messageId;
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var msgs = (List<Map<String, Object>>) value.get("messages");
                Object id = msgs.get(0).get("id");
                return id != null ? String.valueOf(id) : null;
            } catch (Exception e) {
                return null;
            }
        }

        @SuppressWarnings("unchecked")
        public String resolveMediaId() {
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var msgs = (List<Map<String, Object>>) value.get("messages");
                var m = msgs.get(0);
                for (String key : List.of("image", "document", "audio", "video")) {
                    if (m.get(key) instanceof Map<?, ?> mediaMap && mediaMap.get("id") != null) {
                        return String.valueOf(mediaMap.get("id"));
                    }
                }
            } catch (Exception ignored) {
            }
            return null;
        }

        @SuppressWarnings("unchecked")
        public String resolveFrom() {
            if (from != null && !from.isBlank()) return from;
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var msgs = (List<Map<String, Object>>) value.get("messages");
                return String.valueOf(msgs.get(0).get("from"));
            } catch (Exception e) {
                return "+0000000000";
            }
        }

        @SuppressWarnings("unchecked")
        public String resolveName() {
            if (senderName != null && !senderName.isBlank()) return senderName;
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var contacts = (List<Map<String, Object>>) value.get("contacts");
                var profile = (Map<String, Object>) contacts.get(0).get("profile");
                return String.valueOf(profile.get("name"));
            } catch (Exception e) {
                return "WhatsApp Customer";
            }
        }

        @SuppressWarnings("unchecked")
        public String resolveMessage() {
            if (message != null && !message.isBlank()) return message;
            try {
                var value = (Map<String, Object>) ((List<Map<String, Object>>) entry.get(0).get("changes")).get(0).get("value");
                var msgs = (List<Map<String, Object>>) value.get("messages");
                var m = msgs.get(0);
                if (m.containsKey("text")) {
                    return String.valueOf(((Map<String, Object>) m.get("text")).get("body"));
                }
                return "Sent WhatsApp " + m.getOrDefault("type", "media") + " message";
            } catch (Exception e) {
                return "WhatsApp support inquiry";
            }
        }
    }
}
