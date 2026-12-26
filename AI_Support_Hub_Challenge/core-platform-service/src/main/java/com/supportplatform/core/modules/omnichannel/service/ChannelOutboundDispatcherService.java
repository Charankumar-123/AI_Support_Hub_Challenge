package com.supportplatform.core.modules.omnichannel.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.modules.omnichannel.entity.ChannelMessageDeliveryEntity;
import com.supportplatform.core.modules.omnichannel.repository.ChannelMessageDeliveryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Production Outbound Email (SSL SMTP with In-Reply-To/References threading, Brevo, Resend, SendGrid)
 * and WhatsApp (Meta Cloud API with 24h CSW template fallback, signature verification, media download, & Twilio)
 * dispatcher with bounded retry and delivery status ledger persistence.
 */
@Slf4j
@Service
public class ChannelOutboundDispatcherService {

    private static final int MAX_ATTEMPTS = 2;
    private static final long MAX_MEDIA_BYTES = 10L * 1024L * 1024L;
    private static final Set<String> ALLOWED_WHATSAPP_MEDIA_MIME = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp",
            "application/pdf", "text/plain",
            "audio/ogg", "audio/mpeg", "audio/mp4", "audio/amr",
            "video/mp4"
    );

    public record DispatchResult(String deliveryStatus, String providerReference) {}

    public record DownloadedMedia(String fileName, String contentType, String dataBase64) {}

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();

    @Autowired(required = false)
    private ChannelMessageDeliveryRepository deliveryRepository;

    @Value("${platform.channels.email.provider:SANDBOX}")
    private String emailProvider;

    @Value("${platform.channels.email.api-key:}")
    private String emailApiKey;

    @Value("${platform.channels.email.from-address:support@localhost}")
    private String emailFromAddress;

    @Value("${platform.channels.email.smtp.host:smtp.gmail.com}")
    private String smtpHost;

    @Value("${platform.channels.email.smtp.port:465}")
    private int smtpPort;

    @Value("${platform.channels.email.smtp.username:}")
    private String smtpUsername;

    @Value("${platform.channels.email.smtp.password:}")
    private String smtpPassword;

    @Value("${platform.channels.whatsapp.provider:SANDBOX}")
    private String whatsappProvider;

    @Value("${platform.channels.whatsapp.twilio.account-sid:}")
    private String twilioAccountSid;

    @Value("${platform.channels.whatsapp.twilio.auth-token:}")
    private String twilioAuthToken;

    @Value("${platform.channels.whatsapp.twilio.from-number:}")
    private String twilioWhatsappFrom;

    @Value("${platform.channels.whatsapp.meta.access-token:}")
    private String metaAccessToken;

    @Value("${platform.channels.whatsapp.meta.phone-number-id:}")
    private String metaPhoneNumberId;

    @Value("${platform.channels.whatsapp.meta.app-secret:}")
    private String metaAppSecret;

    @Value("${platform.channels.whatsapp.meta.default-template-name:support_ticket_update}")
    private String metaDefaultTemplateName;

    @Value("${platform.channels.whatsapp.meta.default-template-lang:en_US}")
    private String metaDefaultTemplateLang;

    public ChannelOutboundDispatcherService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public DispatchResult sendEmail(String toEmail, String subject, String bodyText) {
        return sendEmail(toEmail, subject, bodyText, null);
    }

    public DispatchResult sendEmail(String toEmail, String subject, String bodyText, String inReplyToMessageId) {
        if (toEmail == null || !toEmail.contains("@")) {
            return new DispatchResult("FAILED", "invalid_email");
        }
        String cleanTo = sanitizeHeader(toEmail);
        String cleanSubject = sanitizeHeader(subject != null ? subject : "Support Update");
        String safeBody = bodyText != null ? bodyText : "";
        String cleanReplyTo = inReplyToMessageId != null && !inReplyToMessageId.isBlank()
                ? sanitizeHeader(inReplyToMessageId) : null;
        String cleanFrom = (emailFromAddress != null && emailFromAddress.contains("@"))
                ? sanitizeHeader(emailFromAddress)
                : (smtpUsername != null && smtpUsername.contains("@") ? sanitizeHeader(smtpUsername) : "support@localhost");

        if ("SMTP".equalsIgnoreCase(emailProvider)
                && smtpHost != null && !smtpHost.isBlank()
                && smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank()) {
            return executeWithRetry(() -> sendViaSslSmtp(cleanFrom, cleanTo, cleanSubject, safeBody, cleanReplyTo));
        }

        if (emailApiKey == null || emailApiKey.isBlank()) {
            return new DispatchResult("QUEUED_SANDBOX", "email_unconfigured");
        }

        return executeWithRetry(() -> sendViaHttpEmailProvider(cleanFrom, cleanTo, cleanSubject, safeBody, cleanReplyTo));
    }

    private DispatchResult sendViaHttpEmailProvider(
            String cleanFrom, String cleanTo, String cleanSubject, String safeBody, String cleanReplyTo) {
        try {
            if ("BREVO".equalsIgnoreCase(emailProvider)) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("sender", Map.of("email", cleanFrom));
                body.put("to", List.of(Map.of("email", cleanTo)));
                body.put("subject", cleanSubject);
                body.put("textContent", safeBody);
                if (cleanReplyTo != null) {
                    body.put("headers", Map.of("In-Reply-To", cleanReplyTo, "References", cleanReplyTo));
                }
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.brevo.com/v3/smtp/email"))
                        .timeout(Duration.ofSeconds(6))
                        .header("api-key", emailApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    String ref = extractJsonField(resp.body(), "messageId", "brevo_" + System.currentTimeMillis());
                    return new DispatchResult("DISPATCHED", ref);
                }
                log.warn("Brevo API returned HTTP {}: {}", resp.statusCode(), resp.body());
                return new DispatchResult("FAILED", "brevo_http_" + resp.statusCode());
            }

            if ("RESEND".equalsIgnoreCase(emailProvider)) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("from", cleanFrom);
                body.put("to", List.of(cleanTo));
                body.put("subject", cleanSubject);
                body.put("text", safeBody);
                if (cleanReplyTo != null) {
                    body.put("headers", Map.of("In-Reply-To", cleanReplyTo, "References", cleanReplyTo));
                }
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.resend.com/emails"))
                        .timeout(Duration.ofSeconds(6))
                        .header("Authorization", "Bearer " + emailApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    String ref = extractJsonField(resp.body(), "id", "resend_" + System.currentTimeMillis());
                    return new DispatchResult("DISPATCHED", ref);
                }
                log.warn("Resend API returned HTTP {}: {}", resp.statusCode(), resp.body());
                return new DispatchResult("FAILED", "resend_http_" + resp.statusCode());
            }

            if ("SENDGRID".equalsIgnoreCase(emailProvider)) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("personalizations", List.of(Map.of("to", List.of(Map.of("email", cleanTo)))));
                body.put("from", Map.of("email", cleanFrom));
                body.put("subject", cleanSubject);
                body.put("content", List.of(Map.of("type", "text/plain", "value", safeBody)));
                if (cleanReplyTo != null) {
                    body.put("headers", Map.of("In-Reply-To", cleanReplyTo, "References", cleanReplyTo));
                }
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.sendgrid.com/v3/mail/send"))
                        .timeout(Duration.ofSeconds(6))
                        .header("Authorization", "Bearer " + emailApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    String sgId = resp.headers().firstValue("X-Message-Id").orElse("sendgrid_" + System.currentTimeMillis());
                    return new DispatchResult("DISPATCHED", sgId);
                }
                log.warn("SendGrid API returned HTTP {}: {}", resp.statusCode(), resp.body());
                return new DispatchResult("FAILED", "sendgrid_http_" + resp.statusCode());
            }
            return new DispatchResult("QUEUED_SANDBOX", "email_sandbox");
        } catch (Exception ex) {
            log.warn("Email dispatch failed for recipient={}: {}", cleanTo, ex.getMessage());
            return new DispatchResult("FAILED", "email_error");
        }
    }

    private DispatchResult sendViaSslSmtp(
            String from, String to, String subject, String body, String inReplyToMessageId) {
        try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket(smtpHost.trim(), smtpPort)) {
            socket.setSoTimeout(8000);
            socket.startHandshake();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
                expectSmtpCode(reader, 220);
                writeSmtpLine(writer, "EHLO localhost");
                expectSmtpCode(reader, 250);
                writeSmtpLine(writer, "AUTH LOGIN");
                expectSmtpCode(reader, 334);
                writeSmtpLine(writer, Base64.getEncoder().encodeToString(smtpUsername.trim().getBytes(StandardCharsets.UTF_8)));
                expectSmtpCode(reader, 334);
                writeSmtpLine(writer, Base64.getEncoder().encodeToString(smtpPassword.getBytes(StandardCharsets.UTF_8)));
                expectSmtpCode(reader, 235);
                writeSmtpLine(writer, "MAIL FROM:<" + from + ">");
                expectSmtpCode(reader, 250);
                writeSmtpLine(writer, "RCPT TO:<" + to + ">");
                expectSmtpCode(reader, 250);
                writeSmtpLine(writer, "DATA");
                expectSmtpCode(reader, 354);

                String domainPart = from.contains("@") ? from.substring(from.indexOf('@') + 1) : "localhost";
                String generatedMessageId = "<" + UUID.randomUUID() + "@" + domainPart + ">";
                String encodedSubject = "=?UTF-8?B?"
                        + Base64.getEncoder().encodeToString(subject.getBytes(StandardCharsets.UTF_8)) + "?=";
                String escapedBody = body.replace("\r\n", "\n").replace("\r", "\n")
                        .replaceAll("(?m)^\\.", "..")
                        .replace("\n", "\r\n");

                writer.write("From: <" + from + ">\r\n");
                writer.write("To: <" + to + ">\r\n");
                writer.write("Subject: " + encodedSubject + "\r\n");
                writer.write("Message-ID: " + generatedMessageId + "\r\n");
                if (inReplyToMessageId != null && !inReplyToMessageId.isBlank()) {
                    writer.write("In-Reply-To: " + inReplyToMessageId + "\r\n");
                    writer.write("References: " + inReplyToMessageId + "\r\n");
                }
                writer.write("MIME-Version: 1.0\r\n");
                writer.write("Content-Type: text/plain; charset=UTF-8\r\n\r\n");
                writer.write(escapedBody);
                writer.write("\r\n.\r\n");
                writer.flush();
                expectSmtpCode(reader, 250);

                writeSmtpLine(writer, "QUIT");
                return new DispatchResult("DISPATCHED", generatedMessageId);
            }
        } catch (Exception ex) {
            log.warn("SMTP email dispatch failed for recipient={}: {}", to, ex.getMessage());
            boolean permanentRejection = ex.getMessage() != null && (ex.getMessage().contains("534")
                    || ex.getMessage().contains("535")
                    || ex.getMessage().contains("550"));
            return new DispatchResult("FAILED", permanentRejection ? "smtp_rejected" : "smtp_error");
        }
    }

    public DispatchResult sendWhatsApp(String toPhone, String messageBody) {
        if (toPhone == null || toPhone.isBlank()) {
            return new DispatchResult("FAILED", "invalid_phone");
        }
        String normalizedPhone = toPhone.trim().replaceFirst("(?i)^whatsapp:", "");
        if ("META".equalsIgnoreCase(whatsappProvider)
                && metaAccessToken != null && !metaAccessToken.isBlank()
                && metaPhoneNumberId != null && !metaPhoneNumberId.isBlank()) {
            return executeWithRetry(() -> sendViaMetaCloudApi(normalizedPhone, messageBody));
        }
        if (twilioAccountSid != null && !twilioAccountSid.isBlank()
                && twilioAuthToken != null && !twilioAuthToken.isBlank()
                && twilioWhatsappFrom != null && !twilioWhatsappFrom.isBlank()) {
            return executeWithRetry(() -> sendViaTwilioWhatsApp(normalizedPhone, messageBody));
        }
        return new DispatchResult("QUEUED_SANDBOX", "whatsapp_unconfigured");
    }

    /**
     * WhatsApp 24-hour Customer Service Window policy enforcement:
     * - Within 24h of last customer inbound message -> free-form session text
     * - Outside 24h window -> approved Meta Cloud API template message
     * Persists delivery ledger row when repository is available.
     */
    public DispatchResult sendWhatsAppWithWindowPolicy(
            UUID conversationId,
            UUID ticketId,
            UUID customerId,
            String toPhone,
            String messageBody,
            Instant lastCustomerInboundAt) {
        boolean insideWindow = lastCustomerInboundAt != null
                && Duration.between(lastCustomerInboundAt, Instant.now()).toHours() < 24;

        String usedTemplate = null;
        DispatchResult result;
        if (insideWindow) {
            result = sendWhatsApp(toPhone, messageBody);
        } else {
            usedTemplate = metaDefaultTemplateName != null && !metaDefaultTemplateName.isBlank()
                    ? metaDefaultTemplateName : "support_ticket_update";
            String paramText = messageBody != null && messageBody.length() > 480
                    ? messageBody.substring(0, 477) + "..." : (messageBody != null ? messageBody : "Ticket updated");
            result = sendWhatsAppTemplate(toPhone, usedTemplate, metaDefaultTemplateLang, List.of(paramText));
        }

        recordDelivery(
                conversationId,
                ticketId,
                customerId,
                "WHATSAPP",
                resolveWhatsAppProviderName(),
                toPhone,
                usedTemplate,
                result,
                lastCustomerInboundAt);
        return result;
    }

    public DispatchResult sendWhatsAppTemplate(
            String toPhone, String templateName, String languageCode, List<String> bodyParams) {
        if (toPhone == null || toPhone.isBlank()) {
            return new DispatchResult("FAILED", "invalid_phone");
        }
        String normalizedPhone = toPhone.trim().replaceFirst("(?i)^whatsapp:", "");
        String safeTemplate = (templateName != null && !templateName.isBlank()) ? templateName.trim() : "support_ticket_update";
        String safeLang = (languageCode != null && !languageCode.isBlank()) ? languageCode.trim() : "en_US";

        if ("META".equalsIgnoreCase(whatsappProvider)
                && metaAccessToken != null && !metaAccessToken.isBlank()
                && metaPhoneNumberId != null && !metaPhoneNumberId.isBlank()) {
            return executeWithRetry(() -> sendMetaTemplateMessage(normalizedPhone, safeTemplate, safeLang, bodyParams));
        }
        if (twilioAccountSid != null && !twilioAccountSid.isBlank()
                && twilioAuthToken != null && !twilioAuthToken.isBlank()
                && twilioWhatsappFrom != null && !twilioWhatsappFrom.isBlank()) {
            String summaryBody = (bodyParams != null && !bodyParams.isEmpty())
                    ? "[" + safeTemplate + "] " + String.join(" | ", bodyParams)
                    : "[" + safeTemplate + "] Support update available.";
            return executeWithRetry(() -> sendViaTwilioWhatsApp(normalizedPhone, summaryBody));
        }
        return new DispatchResult("QUEUED_SANDBOX", "template:" + safeTemplate);
    }

    public void recordDelivery(
            UUID conversationId,
            UUID ticketId,
            UUID customerId,
            String channelType,
            String providerName,
            String recipientHandle,
            String templateName,
            DispatchResult result,
            Instant lastCustomerInboundAt) {
        if (deliveryRepository == null || result == null) {
            return;
        }
        try {
            deliveryRepository.save(ChannelMessageDeliveryEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conversationId)
                    .ticketId(ticketId)
                    .customerId(customerId)
                    .channelType(channelType)
                    .providerName(providerName != null ? providerName : "SANDBOX")
                    .providerMessageId(result.providerReference())
                    .recipientHandle(recipientHandle != null ? recipientHandle : "unknown")
                    .templateName(templateName)
                    .deliveryStatus("DISPATCHED".equals(result.deliveryStatus()) ? "SENT" : result.deliveryStatus())
                    .errorMessage("FAILED".equals(result.deliveryStatus()) ? result.providerReference() : null)
                    .lastCustomerInboundAt(lastCustomerInboundAt)
                    .build());
        } catch (Exception ex) {
            log.warn("Could not persist channel delivery ledger record: {}", ex.getMessage());
        }
    }

    public boolean verifyMetaSignature(String rawBody, String signatureHeader) {
        if (metaAppSecret == null || metaAppSecret.isBlank()) {
            return true;
        }
        if (rawBody == null || signatureHeader == null || !signatureHeader.startsWith("sha256=")) {
            return false;
        }
        try {
            Mac hmac = Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(metaAppSecret.trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = hmac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8));
            String expected = "sha256=" + HexFormat.of().formatHex(digest);
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            log.warn("Meta signature validation failed: {}", ex.getMessage());
            return false;
        }
    }

    public DownloadedMedia downloadMetaWhatsAppMedia(String mediaId) {
        if (mediaId == null || mediaId.isBlank()
                || metaAccessToken == null || metaAccessToken.isBlank()) {
            return null;
        }
        try {
            HttpRequest metaReq = HttpRequest.newBuilder()
                    .uri(URI.create("https://graph.facebook.com/v20.0/" + mediaId.trim()))
                    .timeout(Duration.ofSeconds(6))
                    .header("Authorization", "Bearer " + metaAccessToken.trim())
                    .GET()
                    .build();
            HttpResponse<String> metaResp = httpClient.send(metaReq, HttpResponse.BodyHandlers.ofString());
            if (metaResp.statusCode() < 200 || metaResp.statusCode() >= 300) {
                log.warn("Meta media lookup failed ({}): {}", metaResp.statusCode(), metaResp.body());
                return null;
            }
            JsonNode root = objectMapper.readTree(metaResp.body());
            String url = root.path("url").asText(null);
            String mimeType = root.path("mime_type").asText("application/octet-stream").toLowerCase();
            long fileSize = root.path("file_size").asLong(0L);
            if (url == null || url.isBlank()) {
                return null;
            }
            if (fileSize > MAX_MEDIA_BYTES || (!ALLOWED_WHATSAPP_MEDIA_MIME.contains(mimeType) && !mimeType.startsWith("image/"))) {
                log.warn("Rejected unsafe WhatsApp media: id={}, mime={}, size={}", mediaId, mimeType, fileSize);
                return null;
            }

            HttpRequest dlReq = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + metaAccessToken.trim())
                    .GET()
                    .build();
            HttpResponse<byte[]> dlResp = httpClient.send(dlReq, HttpResponse.BodyHandlers.ofByteArray());
            if (dlResp.statusCode() < 200 || dlResp.statusCode() >= 300 || dlResp.body() == null
                    || dlResp.body().length > MAX_MEDIA_BYTES) {
                return null;
            }
            String ext = mimeType.contains("/") ? "." + mimeType.substring(mimeType.indexOf('/') + 1).replace("jpeg", "jpg") : "";
            String base64 = Base64.getEncoder().encodeToString(dlResp.body());
            return new DownloadedMedia("wa_" + mediaId + ext, mimeType, base64);
        } catch (Exception ex) {
            log.warn("Meta WhatsApp media download failed for mediaId={}: {}", mediaId, ex.getMessage());
            return null;
        }
    }

    public String resolveEmailProviderName() {
        return emailProvider != null ? emailProvider.toUpperCase() : "SANDBOX";
    }

    public String resolveWhatsAppProviderName() {
        if ("META".equalsIgnoreCase(whatsappProvider) && metaAccessToken != null && !metaAccessToken.isBlank()) {
            return "META";
        }
        if (twilioAccountSid != null && !twilioAccountSid.isBlank()) {
            return "TWILIO";
        }
        return "SANDBOX";
    }

    private DispatchResult sendViaTwilioWhatsApp(String toPhone, String body) {
        try {
            String fromVal = twilioWhatsappFrom.startsWith("whatsapp:")
                    ? twilioWhatsappFrom : "whatsapp:" + twilioWhatsappFrom;
            String toVal = toPhone.startsWith("whatsapp:") ? toPhone : "whatsapp:" + toPhone;
            String form = "From=" + URLEncoder.encode(fromVal, StandardCharsets.UTF_8)
                    + "&To=" + URLEncoder.encode(toVal, StandardCharsets.UTF_8)
                    + "&Body=" + URLEncoder.encode(body, StandardCharsets.UTF_8);
            String basicAuth = Base64.getEncoder().encodeToString(
                    (twilioAccountSid + ":" + twilioAuthToken).getBytes(StandardCharsets.UTF_8));
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + twilioAccountSid + "/Messages.json"))
                    .timeout(Duration.ofSeconds(6))
                    .header("Authorization", "Basic " + basicAuth)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                String sid = extractJsonField(resp.body(), "sid", "twilio_wa_" + System.currentTimeMillis());
                return new DispatchResult("DISPATCHED", sid);
            }
            log.warn("Twilio WhatsApp API returned HTTP {}: {}", resp.statusCode(), resp.body());
            return new DispatchResult("FAILED", "twilio_http_" + resp.statusCode());
        } catch (Exception ex) {
            log.warn("Twilio WhatsApp dispatch failed: {}", ex.getMessage());
            return new DispatchResult("FAILED", "twilio_error");
        }
    }

    private DispatchResult sendViaMetaCloudApi(String toPhone, String body) {
        try {
            String digitsOnly = toPhone.replaceAll("[^0-9]", "");
            String payload = objectMapper.writeValueAsString(Map.of(
                    "messaging_product", "whatsapp",
                    "to", digitsOnly,
                    "type", "text",
                    "text", Map.of("body", body)));
            return postMetaGraphMessage(payload);
        } catch (Exception ex) {
            log.warn("Meta WhatsApp Cloud dispatch failed: {}", ex.getMessage());
            return new DispatchResult("FAILED", "meta_error");
        }
    }

    private DispatchResult sendMetaTemplateMessage(
            String toPhone, String templateName, String languageCode, List<String> bodyParams) {
        try {
            String digitsOnly = toPhone.replaceAll("[^0-9]", "");
            List<Map<String, String>> parameters = (bodyParams == null ? List.<String>of() : bodyParams).stream()
                    .map(p -> Map.of("type", "text", "text", p))
                    .toList();
            Map<String, Object> template = new LinkedHashMap<>();
            template.put("name", templateName);
            template.put("language", Map.of("code", languageCode));
            if (!parameters.isEmpty()) {
                template.put("components", List.of(Map.of("type", "body", "parameters", parameters)));
            }
            String payload = objectMapper.writeValueAsString(Map.of(
                    "messaging_product", "whatsapp",
                    "to", digitsOnly,
                    "type", "template",
                    "template", template));
            return postMetaGraphMessage(payload);
        } catch (Exception ex) {
            log.warn("Meta WhatsApp Cloud template dispatch failed: {}", ex.getMessage());
            return new DispatchResult("FAILED", "meta_template_error");
        }
    }

    private DispatchResult postMetaGraphMessage(String payload) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("https://graph.facebook.com/v20.0/" + metaPhoneNumberId + "/messages"))
                .timeout(Duration.ofSeconds(6))
                .header("Authorization", "Bearer " + metaAccessToken)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
            String wamid = extractMetaWamid(resp.body());
            return new DispatchResult("DISPATCHED", wamid);
        }
        log.warn("Meta WhatsApp Cloud API returned HTTP {}: {}", resp.statusCode(), resp.body());
        return new DispatchResult("FAILED", "meta_http_" + resp.statusCode());
    }

    private DispatchResult executeWithRetry(java.util.function.Supplier<DispatchResult> attemptFn) {
        DispatchResult last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            last = attemptFn.get();
            if (last != null && !"FAILED".equals(last.deliveryStatus())) {
                return last;
            }
            String ref = last != null ? last.providerReference() : "";
            boolean transientErr = ref.endsWith("_error") || ref.contains("_http_5") || ref.contains("_http_429");
            if (!transientErr || attempt == MAX_ATTEMPTS) {
                return last;
            }
            try {
                Thread.sleep(250L * attempt);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return last;
            }
        }
        return last;
    }

    private String extractMetaWamid(String responseBody) {
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode msgs = root.path("messages");
            if (msgs.isArray() && !msgs.isEmpty()) {
                String id = msgs.get(0).path("id").asText(null);
                if (id != null && !id.isBlank()) {
                    return id;
                }
            }
        } catch (Exception ignored) {
        }
        return "meta_wa_" + System.currentTimeMillis();
    }

    private String extractJsonField(String json, String field, String fallback) {
        try {
            JsonNode node = objectMapper.readTree(json);
            String val = node.path(field).asText(null);
            if (val != null && !val.isBlank()) {
                return val;
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private void writeSmtpLine(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.write("\r\n");
        writer.flush();
    }

    private void expectSmtpCode(BufferedReader reader, int expectedCode) throws IOException {
        String prefix = String.valueOf(expectedCode);
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.length() >= 3 && !line.startsWith(prefix)) {
                throw new IOException("Unexpected SMTP response: " + line);
            }
            if (line.length() < 4 || line.charAt(3) == ' ') {
                return;
            }
        }
        throw new IOException("SMTP connection closed prematurely");
    }

    private String sanitizeHeader(String value) {
        return value.replace("\r", "").replace("\n", "").trim();
    }
}
