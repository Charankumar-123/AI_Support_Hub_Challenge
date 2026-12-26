package com.supportplatform.core.modules.widget.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient.ToolCallResult;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetMessageDto;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient.RestToolResponse;
import com.supportplatform.core.modules.widget.service.SupportWidgetActionOrchestrator.ActionTurnOutcome;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationOwnershipService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates asynchronous AI responses for customer web chat widget turns,
 * executing verified Phase 2 E-commerce REST tools via integration-tunnel-service
 * and publishing real-time typing indicators and message frames over STOMP WebSocket.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SupportWidgetAiService {

    private static final String AI_SENDER_NAME = "Chatmerce AI";
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("(?:order\\s*#?|#?ord[-_]?|#)(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PRODUCT_ID_PATTERN = Pattern.compile("(?:product\\s*#?|item\\s*#?)(\\d+)", Pattern.CASE_INSENSITIVE);

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final ConversationToolCallRepository toolCallRepository;
    private final ConversationOwnershipService ownershipService;
    private final IntegrationTunnelHttpClient integrationTunnelClient;
    private final AiOrchestratorHttpClient aiOrchestratorHttpClient;
    private final SimpMessagingTemplate messagingTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private SupportWidgetActionOrchestrator actionOrchestrator;

    @Autowired(required = false)
    private TicketRepository ticketRepository;

    @Autowired(required = false)
    private TicketManagementService ticketManagementService;

    public void setActionOrchestrator(SupportWidgetActionOrchestrator actionOrchestrator) {
        this.actionOrchestrator = actionOrchestrator;
    }

    private record LiveEcommerceContext(
            ToolCallResult primaryToolCall,
            List<ToolCallResult> recordedToolCalls,
            String verifiedContextSummary,
            String deterministicReply
    ) {}

    @Async
    public void generateAndPublishAiReply(
            String tenantSchema,
            UUID conversationId,
            String externalCustomerId,
            String customerName,
            String customerEmail,
            String customerMessage,
            List<String> attachmentFilenames) {
        try {
            TenantContextHolder.setTenantSchema(tenantSchema);

            Boolean aiAllowed = transactionTemplate.execute(
                    status -> ownershipService.isAiResponseAllowed(conversationId));
            if (!Boolean.TRUE.equals(aiAllowed)) {
                return;
            }

            publishTypingState(conversationId, true);

            List<Map<String, String>> history = transactionTemplate.execute(status ->
                    messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                            .map(m -> Map.of(
                                    "role", "CUSTOMER".equalsIgnoreCase(m.getSenderType()) ? "user" : "assistant",
                                    "content", m.getContent()))
                            .toList());

            Optional<ActionTurnOutcome> actionOutcomeOpt = (actionOrchestrator != null)
                    ? actionOrchestrator.tryHandleActionTurn(
                            tenantSchema, conversationId, externalCustomerId, customerName, customerEmail, customerMessage)
                    : Optional.empty();

            final String replyText;
            final Map<String, Object> actionPromptMeta;

            if (actionOutcomeOpt.isPresent()) {
                ActionTurnOutcome actionOutcome = actionOutcomeOpt.get();
                replyText = actionOutcome.replyText();
                actionPromptMeta = actionOutcome.actionPrompt();
                if (actionOutcome.primaryToolCall() != null && actionOutcome.actionCompleted()) {
                    aiOrchestratorHttpClient.orchestrateTurn(
                            tenantSchema,
                            conversationId,
                            buildPromptMessage(customerMessage, attachmentFilenames),
                            customerName,
                            "WEB_TEXT_CHAT",
                            true,
                            history != null ? history : List.of(),
                            actionOutcome.primaryToolCall(),
                            actionOutcome.replyText()
                    );
                }
            } else {
                LiveEcommerceContext liveContext = resolveLiveEcommerceContext(
                        tenantSchema, externalCustomerId, customerName, customerEmail, customerMessage);

                if (!liveContext.recordedToolCalls().isEmpty()) {
                    transactionTemplate.executeWithoutResult(status -> {
                        for (ToolCallResult tc : liveContext.recordedToolCalls()) {
                            toolCallRepository.save(ConversationToolCallEntity.builder()
                                    .id(UUID.randomUUID())
                                    .conversationId(conversationId)
                                    .toolName(tc.getToolName())
                                    .riskLevel(tc.getRiskLevel())
                                    .status(tc.getStatus())
                                    .sanitizedInput(tc.getSanitizedInput())
                                    .verifiedOutput(tc.getVerifiedOutput())
                                    .latencyMs(tc.getLatencyMs())
                                    .build());
                        }
                    });
                }

                String promptMessage = buildPromptMessage(customerMessage, attachmentFilenames);
                Optional<AiOrchestratorHttpClient.AiTurnResult> aiTurnOpt = aiOrchestratorHttpClient.orchestrateTurn(
                        tenantSchema,
                        conversationId,
                        promptMessage,
                        customerName,
                        "WEB_TEXT_CHAT",
                        true,
                        history != null ? history : List.of(),
                        liveContext.primaryToolCall(),
                        liveContext.verifiedContextSummary()
                );

                boolean explicitHumanReq = isExplicitHumanRequest(customerMessage);
                boolean aiEscalated = aiTurnOpt.isPresent() && aiTurnOpt.get().isRequiresHumanInvolvement();
                boolean shouldTriggerHumanHandoff = explicitHumanReq || (aiEscalated && liveContext.recordedToolCalls().isEmpty());

                if (explicitHumanReq && (aiTurnOpt.isEmpty() || aiTurnOpt.get().getReplyText() == null || aiTurnOpt.get().getReplyText().isBlank())) {
                    replyText = "Certainly " + extractFirstName(customerName)
                            + ", I'm connecting you with a human support specialist right now. They have our conversation context and will reply here shortly.";
                } else {
                    replyText = aiTurnOpt
                            .map(AiOrchestratorHttpClient.AiTurnResult::getReplyText)
                            .filter(s -> s != null && !s.isBlank())
                            .orElseGet(() -> liveContext.deterministicReply() != null
                                    ? liveContext.deterministicReply()
                                    : buildDeterministicFallbackReply(
                                            customerName, customerMessage, attachmentFilenames));
                }
                actionPromptMeta = null;

                List<Map<String, Object>> sourcesList = extractSourcesAsMaps(aiTurnOpt);
                Double confScore = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getConfidenceScore).orElse(null);
                String serializedMeta = null;
                if ((sourcesList != null && !sourcesList.isEmpty()) || confScore != null) {
                    try {
                        Map<String, Object> metaMap = new HashMap<>();
                        if (sourcesList != null && !sourcesList.isEmpty()) {
                            metaMap.put("sources", sourcesList);
                        }
                        if (confScore != null) {
                            metaMap.put("confidenceScore", confScore);
                        }
                        serializedMeta = objectMapper.writeValueAsString(metaMap);
                    } catch (Exception ignored) {}
                }
                final String finalMetaJson = serializedMeta;
                final boolean triggerHandoffNow = shouldTriggerHumanHandoff;
                final List<Map<String, Object>> finalSourcesList = sourcesList;
                final Double finalConfScore = confScore;

                WidgetMessageDto savedDto = transactionTemplate.execute(status -> {
                    if (!ownershipService.isAiResponseAllowed(conversationId)) {
                        return null;
                    }
                    ConversationMessageEntity saved = messageRepository.save(ConversationMessageEntity.builder()
                            .id(UUID.randomUUID())
                            .conversationId(conversationId)
                            .senderType("AI")
                            .senderName(AI_SENDER_NAME)
                            .channelType("WEB_TEXT_CHAT")
                            .content(replyText)
                            .metadataJson(finalMetaJson)
                            .build());

                    var convOpt = conversationRepository.findById(conversationId);
                    convOpt.ifPresent(conv -> {
                        conv.setLastMessagePreview(truncatePreview(replyText));
                        conv.setUpdatedAt(Instant.now());
                        conversationRepository.save(conv);
                    });

                    if (triggerHandoffNow) {
                        convOpt.ifPresent(conv -> {
                            ensureLinkedTicketForHandoff(conv, customerMessage);
                            ownershipService.requestHumanHandoff(
                                    conversationId,
                                    explicitHumanReq ? "Customer requested human specialist" : "AI escalated issue to human specialist",
                                    null,
                                    "GENERAL",
                                    "HIGH",
                                    null);
                        });
                    }

                    return WidgetMessageDto.builder()
                            .id(saved.getId())
                            .conversationId(saved.getConversationId())
                            .senderType(saved.getSenderType())
                            .senderName(saved.getSenderName())
                            .content(saved.getContent())
                            .attachments(List.of())
                            .actionPrompt(actionPromptMeta)
                            .sources(finalSourcesList)
                            .confidenceScore(finalConfScore)
                            .createdAt(saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : Instant.now().toString())
                            .build();
                });

                if (savedDto != null) {
                    Map<String, Object> event = new HashMap<>();
                    event.put("type", "MESSAGE");
                    event.put("message", savedDto);
                    messagingTemplate.convertAndSend("/topic/support/conversations/" + conversationId, event);
                }
                return;
            }

            String serializedMeta = null;
            if (actionPromptMeta != null) {
                try {
                    serializedMeta = objectMapper.writeValueAsString(Map.of("actionPrompt", actionPromptMeta));
                } catch (Exception ignored) {}
            }
            final String finalMetaJson = serializedMeta;

            WidgetMessageDto savedDto = transactionTemplate.execute(status -> {
                if (!ownershipService.isAiResponseAllowed(conversationId)) {
                    return null;
                }
                ConversationMessageEntity saved = messageRepository.save(ConversationMessageEntity.builder()
                        .id(UUID.randomUUID())
                        .conversationId(conversationId)
                        .senderType("AI")
                        .senderName(AI_SENDER_NAME)
                        .channelType("WEB_TEXT_CHAT")
                        .content(replyText)
                        .metadataJson(finalMetaJson)
                        .build());

                conversationRepository.findById(conversationId).ifPresent(conv -> {
                    conv.setLastMessagePreview(truncatePreview(replyText));
                    conv.setUpdatedAt(Instant.now());
                    conversationRepository.save(conv);
                });

                return WidgetMessageDto.builder()
                        .id(saved.getId())
                        .conversationId(saved.getConversationId())
                        .senderType(saved.getSenderType())
                        .senderName(saved.getSenderName())
                        .content(saved.getContent())
                        .attachments(List.of())
                        .actionPrompt(actionPromptMeta)
                        .createdAt(saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : Instant.now().toString())
                        .build();
            });

            if (savedDto != null) {
                Map<String, Object> event = new HashMap<>();
                event.put("type", "MESSAGE");
                event.put("message", savedDto);
                messagingTemplate.convertAndSend("/topic/support/conversations/" + conversationId, event);
            }
        } catch (Exception ex) {
            log.error("Failed to generate widget AI reply for conversationId={}", conversationId, ex);
        } finally {
            publishTypingState(conversationId, false);
            TenantContextHolder.clear();
        }
    }

    private LiveEcommerceContext resolveLiveEcommerceContext(
            String tenantSchema,
            String externalCustomerId,
            String customerName,
            String customerEmail,
            String rawMessage) {
        String message = rawMessage != null ? rawMessage.trim() : "";
        String lower = message.toLowerCase(Locale.ROOT);
        List<ToolCallResult> recorded = new ArrayList<>();

        if (externalCustomerId == null || !externalCustomerId.matches("^\\d+$")) {
            return new LiveEcommerceContext(null, recorded, "", null);
        }

        Matcher productMatcher = PRODUCT_ID_PATTERN.matcher(message);
        if (productMatcher.find() || containsAny(lower, "in stock", "stock", "availability", "available", "product", "price of")) {
            if (productMatcher.find(0)) {
                String productId = productMatcher.group(1);
                String toolName = containsAny(lower, "availability", "available", "in stock", "stock")
                        ? "check_availability"
                        : "get_product";
                RestToolResponse resp = integrationTunnelClient.executeRestTool(
                        tenantSchema, toolName, Map.of("productId", productId), Map.of(), externalCustomerId);
                if (!resp.isSucceeded() && "check_availability".equals(toolName)) {
                    resp = integrationTunnelClient.executeRestTool(
                            tenantSchema, "get_product", Map.of("productId", productId), Map.of(), externalCustomerId);
                }
                if (resp.isSucceeded()) {
                    ToolCallResult tc = toToolCallResult(resp, "{\"productId\":" + productId + "}");
                    recorded.add(tc);
                    String summary = formatProductSummary(resp.getPayloadJson());
                    return new LiveEcommerceContext(tc, recorded, summary, summary);
                }
            } else {
                RestToolResponse resp = integrationTunnelClient.executeRestTool(
                        tenantSchema, "search_products", Map.of(), Map.of("q", extractSearchKeyword(message)), externalCustomerId);
                if (resp.isSucceeded()) {
                    ToolCallResult tc = toToolCallResult(resp, "{\"query\":\"" + escapeJson(message) + "\"}");
                    recorded.add(tc);
                    String summary = formatProductListSummary(resp.getPayloadJson());
                    if (!summary.isBlank()) {
                        return new LiveEcommerceContext(tc, recorded, summary, summary);
                    }
                }
            }
        }

        boolean asksRefundOrReturn = containsAny(lower, "refund", "return", "eligible", "eligibility", "money back", "cancel");
        boolean asksOrderOrTracking = containsAny(lower, "order", "track", "tracking", "delivery", "ship", "where is", "package", "status", "payment", "paid", "item", "bought");
        boolean asksProfile = containsAny(lower, "my profile", "my account", "my email", "my phone", "who am i");

        if (asksProfile && !asksOrderOrTracking && !asksRefundOrReturn) {
            RestToolResponse profileResp = integrationTunnelClient.executeRestTool(
                    tenantSchema, "get_customer_profile", Map.of(), Map.of(), externalCustomerId);
            if (profileResp.isSucceeded()) {
                ToolCallResult tc = toToolCallResult(profileResp, "{}");
                recorded.add(tc);
                String summary = formatCustomerProfileSummary(profileResp.getPayloadJson());
                return new LiveEcommerceContext(tc, recorded, summary, summary);
            }
        }

        if (!asksOrderOrTracking && !asksRefundOrReturn) {
            return new LiveEcommerceContext(null, recorded, "", null);
        }

        String explicitOrderId = null;
        Matcher orderMatcher = ORDER_ID_PATTERN.matcher(message);
        if (orderMatcher.find()) {
            explicitOrderId = orderMatcher.group(1);
        }

        String targetOrderId = explicitOrderId;
        StringBuilder contextBuilder = new StringBuilder();
        JsonNode ordersListNode = null;

        if (targetOrderId == null) {
            RestToolResponse listResp = integrationTunnelClient.executeRestTool(
                    tenantSchema, "list_orders", Map.of(), Map.of(), externalCustomerId);
            if (listResp.isSucceeded()) {
                ToolCallResult tc = toToolCallResult(listResp, "{\"customerId\":" + externalCustomerId + "}");
                recorded.add(tc);
                ordersListNode = parseJsonSafe(listResp.getPayloadJson());
                if (ordersListNode != null && ordersListNode.isArray() && !ordersListNode.isEmpty()) {
                    targetOrderId = pickRelevantOrderId(ordersListNode, lower);
                    contextBuilder.append("Recent Orders Count: ").append(ordersListNode.size()).append("\n");
                } else {
                    String emptyMsg = "I checked your account (" + customerEmail + ") and couldn't find any placed orders yet.";
                    return new LiveEcommerceContext(tc, recorded, emptyMsg, emptyMsg);
                }
            }
        }

        if (targetOrderId == null) {
            return new LiveEcommerceContext(null, recorded, "", null);
        }

        RestToolResponse orderDetailResp = integrationTunnelClient.executeRestTool(
                tenantSchema, "get_order", Map.of("orderId", targetOrderId), Map.of(), externalCustomerId);
        if (orderDetailResp.isSucceeded()) {
            recorded.add(toToolCallResult(orderDetailResp, "{\"orderId\":" + targetOrderId + "}"));
        } else if (explicitOrderId != null) {
            String notFound = "I couldn't find Order #ORD-" + explicitOrderId + " under your account (" + customerEmail + ").";
            return new LiveEcommerceContext(null, recorded, notFound, notFound);
        }

        RestToolResponse trackingResp = integrationTunnelClient.executeRestTool(
                tenantSchema, "get_order_tracking", Map.of("orderId", targetOrderId), Map.of(), externalCustomerId);
        if (trackingResp.isSucceeded()) {
            recorded.add(toToolCallResult(trackingResp, "{\"orderId\":" + targetOrderId + "}"));
        }

        RestToolResponse refundResp = null;
        if (asksRefundOrReturn) {
            refundResp = integrationTunnelClient.executeRestTool(
                    tenantSchema, "check_refund_status", Map.of("orderId", targetOrderId), Map.of(), externalCustomerId);
            if (refundResp.isSucceeded()) {
                recorded.add(toToolCallResult(refundResp, "{\"orderId\":" + targetOrderId + "}"));
            }
        }

        String formattedSummary = buildOrderSupportReply(
                customerName,
                ordersListNode,
                orderDetailResp.isSucceeded() ? parseJsonSafe(orderDetailResp.getPayloadJson()) : null,
                trackingResp.isSucceeded() ? parseJsonSafe(trackingResp.getPayloadJson()) : null,
                refundResp != null && refundResp.isSucceeded() ? parseJsonSafe(refundResp.getPayloadJson()) : null,
                asksRefundOrReturn
        );
        contextBuilder.append(formattedSummary);

        ToolCallResult primary = recorded.isEmpty() ? null : recorded.get(recorded.size() - 1);
        return new LiveEcommerceContext(primary, recorded, contextBuilder.toString(), formattedSummary);
    }

    private String pickRelevantOrderId(JsonNode ordersArray, String lowerMessage) {
        if (lowerMessage.contains("where") || lowerMessage.contains("track") || lowerMessage.contains("ship") || lowerMessage.contains("deliver")) {
            for (JsonNode o : ordersArray) {
                String st = o.path("status").asText("");
                if ("SHIPPED".equalsIgnoreCase(st) || "PROCESSING".equalsIgnoreCase(st) || "ORDERED".equalsIgnoreCase(st)) {
                    return String.valueOf(o.path("orderId").asLong());
                }
            }
        }
        return String.valueOf(ordersArray.get(0).path("orderId").asLong());
    }

    private String buildOrderSupportReply(
            String customerName,
            JsonNode ordersList,
            JsonNode orderDetail,
            JsonNode tracking,
            JsonNode refund,
            boolean asksRefundOrReturn) {
        StringBuilder sb = new StringBuilder();
        if (refund != null) {
            String orderNumber = refund.path("orderNumber").asText("ORD-" + refund.path("orderId").asText());
            sb.append("Here is the return & refund status for **#").append(orderNumber).append("**:\n")
              .append("• **Order Status**: ").append(refund.path("orderStatus").asText()).append("\n")
              .append("• **Payment Status**: ").append(refund.path("paymentStatus").asText())
              .append(" (Method: ").append(refund.path("paymentMethod").asText()).append(")\n")
              .append("• **Return Eligibility**: ").append(refund.path("returnEligible").asBoolean() ? "Eligible" : "Not eligible")
              .append(" — ").append(refund.path("returnEligibilityReason").asText()).append("\n")
              .append("• **Refund Status**: ").append(refund.path("refundStatus").asText())
              .append(" — ").append(refund.path("refundMessage").asText());
            return sb.toString();
        }

        if (orderDetail != null) {
            String orderNumber = orderDetail.path("orderNumber").asText("ORD-" + orderDetail.path("orderId").asText());
            String status = orderDetail.path("status").asText("ORDERED");
            String trackStatus = tracking != null
                    ? tracking.path("trackingStatus").asText(status)
                    : orderDetail.path("tracking").path("trackingStatus").asText(status);
            String carrier = tracking != null
                    ? tracking.path("carrier").asText("ModernStore Express")
                    : orderDetail.path("tracking").path("carrier").asText("ModernStore Express");
            String trackingNum = tracking != null
                    ? tracking.path("trackingNumber").asText("")
                    : orderDetail.path("tracking").path("trackingNumber").asText("");
            String eta = tracking != null
                    ? tracking.path("estimatedDeliveryDate").asText("")
                    : orderDetail.path("tracking").path("estimatedDeliveryDate").asText("");

            sb.append("Your order **#").append(orderNumber).append("** is currently **").append(trackStatus).append("**.\n");
            if (!trackingNum.isBlank()) {
                sb.append("• **Tracking #**: ").append(trackingNum).append(" via ").append(carrier).append("\n");
            } else {
                sb.append("• **Carrier**: ").append(carrier).append("\n");
            }
            if (!eta.isBlank() && !"null".equalsIgnoreCase(eta)) {
                sb.append("• **Estimated Delivery**: ").append(eta).append("\n");
            }
            sb.append("• **Total**: ₹").append(String.format(Locale.ROOT, "%.2f", orderDetail.path("totalPrice").asDouble(0.0)))
              .append(" (**Payment**: ").append(orderDetail.path("paymentStatus").asText("PENDING")).append(")\n");

            JsonNode items = orderDetail.path("items");
            if (items.isArray() && !items.isEmpty()) {
                sb.append("• **Items**: ");
                for (int i = 0; i < Math.min(items.size(), 4); i++) {
                    JsonNode item = items.get(i);
                    if (i > 0) sb.append(", ");
                    sb.append(item.path("productName").asText("Item")).append(" x").append(item.path("quantity").asLong(1));
                }
                sb.append("\n");
            }
            if (ordersList != null && ordersList.size() > 1) {
                sb.append("\nYou have ").append(ordersList.size()).append(" total orders on your account. Ask about any specific order number for more details.");
            }
            return sb.toString().trim();
        }

        if (tracking != null) {
            return "Order **#" + tracking.path("orderNumber").asText() + "** is **" + tracking.path("trackingStatus").asText()
                    + "** via " + tracking.path("carrier").asText("ModernStore Express")
                    + (tracking.path("estimatedDeliveryDate").asText("").isBlank() ? "."
                    : ". Estimated delivery: " + tracking.path("estimatedDeliveryDate").asText() + ".");
        }
        return "I retrieved your order details. Let me know if you'd like to escalate to a support ticket.";
    }

    private String formatCustomerProfileSummary(String json) {
        JsonNode p = parseJsonSafe(json);
        if (p == null) return "";
        return "Verified Account Profile:\n• **Name**: " + p.path("name").asText()
                + "\n• **Email**: " + p.path("email").asText()
                + "\n• **Role**: " + p.path("role").asText("CUSTOMER");
    }

    private String formatProductSummary(String json) {
        JsonNode p = parseJsonSafe(json);
        if (p == null) return "";
        boolean inStock = p.path("inStock").asBoolean(false);
        return "**" + p.path("name").asText() + "** (Category: " + p.path("category").asText("General") + ")\n"
                + "• **Price**: ₹" + String.format(Locale.ROOT, "%.2f", p.path("price").asDouble(0.0)) + "\n"
                + "• **Availability**: " + (inStock ? "In Stock (" + p.path("availableQuantity").asInt() + " available)" : "Out of Stock");
    }

    private String formatProductListSummary(String json) {
        JsonNode arr = parseJsonSafe(json);
        if (arr == null || !arr.isArray() || arr.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("Here are matching products in our catalog:\n");
        for (int i = 0; i < Math.min(arr.size(), 4); i++) {
            JsonNode p = arr.get(i);
            sb.append("• **").append(p.path("name").asText()).append("** — ₹")
              .append(String.format(Locale.ROOT, "%.2f", p.path("price").asDouble(0.0)))
              .append(" (").append(p.path("inStock").asBoolean() ? "In Stock: " + p.path("availableQuantity").asInt() : "Out of Stock").append(")\n");
        }
        return sb.toString().trim();
    }

    private ToolCallResult toToolCallResult(RestToolResponse resp, String sanitizedInput) {
        return ToolCallResult.builder()
                .toolName(resp.getToolName())
                .riskLevel("LOW")
                .status(resp.isSucceeded() ? "SUCCEEDED" : "FAILED")
                .sanitizedInput(sanitizedInput)
                .verifiedOutput(truncatePayload(resp.getPayloadJson()))
                .latencyMs(resp.getLatencyMs())
                .build();
    }

    private JsonNode parseJsonSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    private String extractSearchKeyword(String message) {
        String cleaned = message.replaceAll("(?i)\\b(is|are|the|in|stock|available|availability|price|of|tell|me|about|product|check)\\b", " ")
                .replaceAll("\\s+", " ").trim();
        return cleaned.length() > 40 ? cleaned.substring(0, 40) : cleaned;
    }

    private void publishTypingState(UUID conversationId, boolean isTyping) {
        Map<String, Object> typingEvent = new HashMap<>();
        typingEvent.put("type", "TYPING");
        typingEvent.put("conversationId", conversationId);
        typingEvent.put("senderType", "AI");
        typingEvent.put("senderName", AI_SENDER_NAME);
        typingEvent.put("isTyping", isTyping);
        typingEvent.put("timestamp", Instant.now().toString());
        messagingTemplate.convertAndSend("/topic/support/conversations/" + conversationId + "/typing", typingEvent);
    }

    private String buildPromptMessage(String customerMessage, List<String> attachmentFilenames) {
        StringBuilder sb = new StringBuilder();
        sb.append(customerMessage != null && !customerMessage.isBlank() ? customerMessage.trim() : "Customer uploaded attachment(s).");
        if (attachmentFilenames != null && !attachmentFilenames.isEmpty()) {
            sb.append("\n[Customer attached files: ").append(String.join(", ", attachmentFilenames)).append("]");
        }
        return sb.toString();
    }

    private String buildDeterministicFallbackReply(
            String customerName,
            String rawMessage,
            List<String> attachmentFilenames) {
        String firstName = (customerName != null && !customerName.isBlank())
                ? customerName.trim().split("\\s+")[0]
                : "there";
        String lower = rawMessage != null ? rawMessage.toLowerCase(Locale.ROOT) : "";
        String attachmentNote = (attachmentFilenames != null && !attachmentFilenames.isEmpty())
                ? "I received your attachment (" + String.join(", ", attachmentFilenames) + "). "
                : "";

        if ((rawMessage == null || rawMessage.isBlank()) && !attachmentNote.isEmpty()) {
            return attachmentNote + "Could you share a brief note about what you need help with? "
                    + "You can also click **+ Create Ticket** above to send it straight to our support team.";
        }
        if (containsAny(lower, "return", "refund", "cancel", "replace", "damaged", "wrong")) {
            return attachmentNote + "Here is how returns and refunds work:\n"
                    + "• **Return window**: Eligible items can be returned within 14 days of delivery.\n"
                    + "• **Refund timeline**: Approved refunds settle back to your original payment method in 3–5 business days.\n"
                    + "• **Need escalation?** Attach a photo with the paperclip icon and click **+ Create Ticket** above.";
        }
        if (containsAny(lower, "hi", "hello", "hey")) {
            return "Hello " + firstName + "! How can I assist you with your orders, delivery tracking, returns, or product inquiries today?";
        }
        return attachmentNote + "Thanks for reaching out, " + firstName + "! "
                + "Ask me about your orders, delivery tracking, returns, or click **+ Create Ticket** above to escalate to a human specialist.";
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private boolean isExplicitHumanRequest(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        return containsAny(lower,
                "talk to a human", "talk to human", "speak to a human", "speak to human",
                "human agent", "live agent", "real person", "talk to agent",
                "speak to an agent", "transfer to agent", "connect me to a human",
                "representative", "customer care executive", "supervisor");
    }

    private void ensureLinkedTicketForHandoff(
            com.supportplatform.core.modules.workspace.entity.ConversationEntity conv,
            String reasonMessage) {
        if (ticketRepository == null || ticketManagementService == null || conv.getCustomerId() == null) {
            return;
        }
        try {
            List<TicketEntity> existing = ticketRepository.findByConversationIdInOrderByCreatedAtDesc(List.of(conv.getId()));
            if (existing != null && !existing.isEmpty()) {
                return;
            }
            String subject = (conv.getTitle() != null && !conv.getTitle().isBlank() && !"New Support Chat".equals(conv.getTitle()))
                    ? conv.getTitle()
                    : "Customer Requested Human Specialist";
            ticketManagementService.createInteractionTicket(
                    conv.getCustomerId(), conv.getId(), "WEB_TEXT_CHAT", "HIGH", "OPEN", subject, "GENERAL");
        } catch (Exception ex) {
            log.debug("Optional auto-ticket creation on handoff skipped: {}", ex.getMessage());
        }
    }

    private List<Map<String, Object>> extractSourcesAsMaps(Optional<AiOrchestratorHttpClient.AiTurnResult> aiTurnOpt) {
        if (aiTurnOpt.isEmpty() || aiTurnOpt.get().getSourcesUsed() == null
                || aiTurnOpt.get().getSourcesUsed().isEmpty()) {
            return null;
        }
        Map<String, Map<String, Object>> dedup = new java.util.LinkedHashMap<>();
        for (AiOrchestratorHttpClient.RagSourceItem s : aiTurnOpt.get().getSourcesUsed()) {
            if (s.getTitle() == null || s.getTitle().isBlank()) continue;
            String key = s.getTitle().trim() + "::v" + (s.getVersionNumber() != null ? s.getVersionNumber() : 1);
            dedup.computeIfAbsent(key, k -> {
                Map<String, Object> m = new java.util.LinkedHashMap<>();
                if (s.getDocumentId() != null) m.put("documentId", s.getDocumentId());
                m.put("title", s.getTitle());
                m.put("sourceType", s.getSourceType() != null ? s.getSourceType() : "KNOWLEDGE_BASE");
                m.put("versionNumber", s.getVersionNumber() != null ? s.getVersionNumber() : 1);
                if (s.getSectionHeading() != null && !s.getSectionHeading().isBlank()) {
                    m.put("sectionHeading", s.getSectionHeading());
                }
                m.put("score", s.getScore());
                return m;
            });
        }
        return dedup.isEmpty() ? null : new ArrayList<>(dedup.values());
    }

    private String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "there";
        return fullName.trim().split("\\s+")[0];
    }

    private String truncatePayload(String payload) {
        if (payload == null) return "{}";
        return payload.length() > 1800 ? payload.substring(0, 1797) + "..." : payload;
    }

    private String truncatePreview(String text) {
        if (text == null) return "";
        String cleaned = text.replaceAll("\\s+", " ").trim();
        return cleaned.length() > 140 ? cleaned.substring(0, 137) + "..." : cleaned;
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
