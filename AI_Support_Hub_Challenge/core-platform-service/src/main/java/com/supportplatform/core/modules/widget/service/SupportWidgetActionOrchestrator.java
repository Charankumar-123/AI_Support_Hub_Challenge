package com.supportplatform.core.modules.widget.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.core.modules.omnichannel.service.AiOrchestratorHttpClient.ToolCallResult;
import com.supportplatform.core.modules.widget.entity.ConversationPendingActionEntity;
import com.supportplatform.core.modules.widget.repository.ConversationPendingActionRepository;
import com.supportplatform.core.modules.widget.service.IntegrationTunnelHttpClient.RestToolResponse;
import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Production Phase 3 E-commerce Business Action Pipeline:
 * Intent Detection -> Policy/Permission & Backend Eligibility Pre-Check -> Slot Filling
 * -> Persisted Customer Confirmation -> Integration Executor -> Result Validation & Audit Trail.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SupportWidgetActionOrchestrator {

    public static final String STATUS_PENDING_CONFIRMATION = "PENDING_CUSTOMER_CONFIRMATION";
    public static final String STATUS_PENDING_SLOTS = "PENDING_SLOTS";
    public static final String STATUS_EXECUTED = "EXECUTED";
    public static final String STATUS_CANCELLED = "CANCELLED_BY_CUSTOMER";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("(?:order\\s*#?|#?ord[-_]?|#)(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PINCODE_PATTERN = Pattern.compile("\\b(\\d{6})\\b");
    private static final Set<String> CONFIRM_WORDS = Set.of(
            "yes", "y", "yeah", "yep", "yup", "confirm", "confirmed", "proceed", "go ahead",
            "do it", "yes proceed", "yes confirm", "yes please", "ok", "okay", "sure", "approve"
    );
    private static final Set<String> REJECT_WORDS = Set.of(
            "no", "n", "nope", "nah", "cancel that", "stop", "don't", "do not", "never mind",
            "nevermind", "abort", "no cancel", "decline"
    );

    private final ConversationPendingActionRepository pendingActionRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationToolCallRepository toolCallRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final IntegrationTunnelHttpClient integrationTunnelClient;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public record ActionTurnOutcome(
            String replyText,
            String detectedIntent,
            boolean actionCompleted,
            ToolCallResult primaryToolCall,
            Map<String, Object> actionPrompt
    ) {}

    public Optional<ActionTurnOutcome> tryHandleActionTurn(
            String tenantSchema,
            UUID conversationId,
            String externalCustomerId,
            String customerName,
            String customerEmail,
            String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return Optional.empty();
        }
        if (externalCustomerId == null || !externalCustomerId.matches("^\\d+$")) {
            return Optional.empty();
        }

        String message = rawMessage.trim();
        String lower = message.toLowerCase(Locale.ROOT);
        List<ToolCallResult> toolCallsToPersist = new ArrayList<>();

        try {
            // 1. Resume any active pending confirmation / slot collection in this conversation
            Optional<ConversationPendingActionEntity> activeOpt = loadActivePendingAction(conversationId);
            if (activeOpt.isPresent()) {
                ConversationPendingActionEntity active = activeOpt.get();
                if (active.getExpiresAt() != null && active.getExpiresAt().isBefore(Instant.now())) {
                    updatePendingStatus(active.getId(), STATUS_EXPIRED);
                } else if (STATUS_PENDING_CONFIRMATION.equals(active.getStatus())) {
                    if (isRejection(lower)) {
                        updatePendingStatus(active.getId(), STATUS_CANCELLED);
                        return Optional.of(new ActionTurnOutcome(
                                "Understood — I cancelled that request and made no changes to order **"
                                        + safeOrderLabel(active.getOrderNumber(), active.getOrderId()) + "**.",
                                active.getActionType(),
                                false,
                                null,
                                null));
                    }
                    if (isConfirmation(lower)) {
                        ActionTurnOutcome executed = executeConfirmedPendingAction(
                                tenantSchema, conversationId, active, toolCallsToPersist);
                        persistToolCalls(conversationId, toolCallsToPersist);
                        if (executed.actionCompleted()) {
                            markConversationActionCompleted(conversationId, active.getActionType());
                        }
                        return Optional.of(executed);
                    }
                    // If the user switched topics or asked a completely new action, let new intent run cleanly
                    if (detectExplicitNewIntent(lower).isPresent()) {
                        updatePendingStatus(active.getId(), STATUS_EXPIRED);
                    } else {
                        String reminder = "Your request to **" + humanActionLabel(active.getToolName()) + "** for order **"
                                + safeOrderLabel(active.getOrderNumber(), active.getOrderId())
                                + "** is awaiting confirmation. Reply **Yes** to proceed or **No** to cancel.";
                        return Optional.of(new ActionTurnOutcome(
                                reminder, active.getActionType(), false, null, buildActionPromptMap(active)));
                    }
                } else if (STATUS_PENDING_SLOTS.equals(active.getStatus())) {
                    if (isRejection(lower)) {
                        updatePendingStatus(active.getId(), STATUS_CANCELLED);
                        return Optional.of(new ActionTurnOutcome(
                                "Okay, I've cancelled that request. Let me know how else I can help!",
                                active.getActionType(), false, null, null));
                    }
                    Optional<ActionTurnOutcome> filled = handleSlotFollowUp(
                            tenantSchema, conversationId, externalCustomerId, customerEmail, message, active, toolCallsToPersist);
                    persistToolCalls(conversationId, toolCallsToPersist);
                    if (filled.isPresent()) {
                        if (filled.get().actionCompleted()) {
                            markConversationActionCompleted(conversationId, active.getActionType());
                        }
                        return filled;
                    }
                }
            }

            // 2. Detect new Phase 3 action intent
            Optional<String> intentOpt = detectExplicitNewIntent(lower);
            if (intentOpt.isEmpty()) {
                return Optional.empty();
            }

            String intent = intentOpt.get();
            Optional<ActionTurnOutcome> outcome = switch (intent) {
                case "CANCEL_ORDER" -> handleCancelIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                case "CREATE_RETURN" -> handleReturnIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                case "REQUEST_REFUND" -> handleRefundIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                case "UPDATE_ADDRESS" -> handleUpdateAddressIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                case "RESEND_INVOICE" -> handleResendInvoiceIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                case "CREATE_COMPLAINT" -> handleComplaintIntent(
                        tenantSchema, conversationId, externalCustomerId, customerEmail, message, toolCallsToPersist);
                default -> Optional.empty();
            };

            persistToolCalls(conversationId, toolCallsToPersist);
            if (outcome.isPresent() && outcome.get().actionCompleted()) {
                markConversationActionCompleted(conversationId, intent);
            }
            return outcome;
        } catch (Exception ex) {
            log.error("Phase 3 action orchestration error on conversationId={}", conversationId, ex);
            return Optional.empty();
        }
    }

    private Optional<String> detectExplicitNewIntent(String lower) {
        boolean mentionsOrderOrPurchase = containsAny(lower, "order", "purchase", "item", "package", "delivery", "shipment", "#ord")
                || ORDER_ID_PATTERN.matcher(lower).find();
        boolean isPolicyQuestion = lower.startsWith("what is your ") || lower.startsWith("how do returns work")
                || lower.startsWith("tell me about return policy");

        if (containsAny(lower, "cancel my order", "cancel order", "cancel the order", "want to cancel", "please cancel")
                || (lower.contains("cancel") && mentionsOrderOrPurchase && !lower.contains("cancel subscription"))) {
            return Optional.of("CANCEL_ORDER");
        }
        if (!isPolicyQuestion && (containsAny(lower, "return my order", "start a return", "create return", "request return",
                "want to return", "return this order", "return the item", "send it back", "initiate return")
                || (lower.contains("return") && ORDER_ID_PATTERN.matcher(lower).find()))) {
            return Optional.of("CREATE_RETURN");
        }
        if (containsAny(lower, "request refund", "initiate refund", "process refund", "issue refund", "get a refund",
                "want a refund", "want my money back", "refund my order", "apply for refund")) {
            return Optional.of("REQUEST_REFUND");
        }
        if (containsAny(lower, "change address", "update address", "change delivery address", "update delivery address",
                "change shipping address", "update shipping address", "wrong address", "deliver to a different address")
                || (containsAny(lower, "address", "pincode") && containsAny(lower, "change", "update", "modify", "edit"))) {
            return Optional.of("UPDATE_ADDRESS");
        }
        if (containsAny(lower, "resend invoice", "send invoice", "send me the invoice", "order invoice",
                "resend receipt", "send receipt", "get my invoice", "email invoice")) {
            return Optional.of("RESEND_INVOICE");
        }
        if (containsAny(lower, "complaint", "raise a complaint", "file a complaint", "report delivery",
                "delivery issue", "damaged item", "wrong item delivered", "missing item", "package never arrived")) {
            return Optional.of("CREATE_COMPLAINT");
        }
        return Optional.empty();
    }

    private Optional<ActionTurnOutcome> handleCancelIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        OrderResolution orderRes = resolveTargetOrder(tenantSchema, externalCustomerId, customerEmail, message, toolCalls, true);
        if (orderRes.errorReply() != null) {
            return Optional.of(new ActionTurnOutcome(orderRes.errorReply(), "CANCEL_ORDER", false, null, null));
        }
        JsonNode order = orderRes.orderNode();
        long orderId = order.path("orderId").asLong();
        String orderNumber = order.path("orderNumber").asText("ORD-" + orderId);
        String status = order.path("status").asText("ORDERED").toUpperCase(Locale.ROOT);
        double total = order.path("totalPrice").asDouble(0.0);

        if (!"ORDERED".equals(status) && !"PROCESSING".equals(status)) {
            String reason = "Order **#" + orderNumber + "** is currently **" + status
                    + "** and cannot be cancelled."
                    + ("SHIPPED".equals(status)
                            ? " Once delivered, you can request a return within 14 days."
                            : "");
            return Optional.of(new ActionTurnOutcome(reason, "CANCEL_ORDER", false, null, null));
        }

        String summary = "Cancel Order #" + orderNumber + " (₹" + String.format(Locale.ROOT, "%.2f", total) + ")";
        String promptText = "Your order **#" + orderNumber + "** (Status: **" + status + "**, Total: **₹"
                + String.format(Locale.ROOT, "%.2f", total) + "**) is eligible for cancellation. "
                + "Would you like me to proceed?";

        ConversationPendingActionEntity pending = saveNewPendingAction(
                conversationId, externalCustomerId, "cancel_order", "CANCEL_ORDER",
                orderId, orderNumber, Map.of("reason", "Customer-confirmed cancellation via Support Chat"),
                summary, "MEDIUM", STATUS_PENDING_CONFIRMATION);

        return Optional.of(new ActionTurnOutcome(
                promptText, "CANCEL_ORDER", false, null, buildActionPromptMap(pending)));
    }

    private Optional<ActionTurnOutcome> handleReturnIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        OrderResolution orderRes = resolveTargetOrder(tenantSchema, externalCustomerId, customerEmail, message, toolCalls, false);
        if (orderRes.errorReply() != null) {
            return Optional.of(new ActionTurnOutcome(orderRes.errorReply(), "CREATE_RETURN", false, null, null));
        }
        JsonNode order = orderRes.orderNode();
        long orderId = order.path("orderId").asLong();
        String orderNumber = order.path("orderNumber").asText("ORD-" + orderId);
        String status = order.path("status").asText("ORDERED").toUpperCase(Locale.ROOT);

        if ("ORDERED".equals(status) || "PROCESSING".equals(status)) {
            return Optional.of(new ActionTurnOutcome(
                    "Order **#" + orderNumber + "** hasn't shipped yet (Status: **" + status
                            + "**). Would you like to cancel it instead of starting a return?",
                    "CREATE_RETURN", false, null, null));
        }
        if ("RETURNED".equals(status) || "CANCELLED".equals(status)) {
            return Optional.of(new ActionTurnOutcome(
                    "Order **#" + orderNumber + "** is already **" + status + "**.",
                    "CREATE_RETURN", false, null, null));
        }

        RestToolResponse refundCheck = integrationTunnelClient.executeRestTool(
                tenantSchema, "check_refund_status", Map.of("orderId", String.valueOf(orderId)), Map.of(), externalCustomerId);
        if (refundCheck.isSucceeded()) {
            toolCalls.add(toToolCall(refundCheck, "LOW", "{\"orderId\":" + orderId + "}"));
            JsonNode refundNode = parseJson(refundCheck.getPayloadJson());
            boolean eligible = refundNode != null && refundNode.path("returnEligible").asBoolean(false);
            String reason = refundNode != null ? refundNode.path("returnEligibilityReason").asText("") : "";
            if (!eligible) {
                return Optional.of(new ActionTurnOutcome(
                        "Order **#" + orderNumber + "** is not eligible for return: " + reason,
                        "CREATE_RETURN", false, null, null));
            }
        }

        double total = order.path("totalPrice").asDouble(0.0);
        ConversationPendingActionEntity pending = saveNewPendingAction(
                conversationId, externalCustomerId, "create_return", "CREATE_RETURN",
                orderId, orderNumber, Map.of("reason", extractReason(message, "Customer requested return via AI Support")),
                "Start Return for Order #" + orderNumber, "MEDIUM", STATUS_PENDING_CONFIRMATION);

        String promptText = "Order **#" + orderNumber + "** (Total: **₹" + String.format(Locale.ROOT, "%.2f", total)
                + "**) is within the return window and eligible for return. Would you like me to submit the return request?";
        return Optional.of(new ActionTurnOutcome(
                promptText, "CREATE_RETURN", false, null, buildActionPromptMap(pending)));
    }

    private Optional<ActionTurnOutcome> handleRefundIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        OrderResolution orderRes = resolveTargetOrder(tenantSchema, externalCustomerId, customerEmail, message, toolCalls, false);
        if (orderRes.errorReply() != null) {
            return Optional.of(new ActionTurnOutcome(orderRes.errorReply(), "REQUEST_REFUND", false, null, null));
        }
        JsonNode order = orderRes.orderNode();
        long orderId = order.path("orderId").asLong();
        String orderNumber = order.path("orderNumber").asText("ORD-" + orderId);

        RestToolResponse refundCheck = integrationTunnelClient.executeRestTool(
                tenantSchema, "check_refund_status", Map.of("orderId", String.valueOf(orderId)), Map.of(), externalCustomerId);
        if (!refundCheck.isSucceeded()) {
            return Optional.of(new ActionTurnOutcome(
                    "I couldn't verify payment eligibility for **#" + orderNumber + "** right now.",
                    "REQUEST_REFUND", false, null, null));
        }
        toolCalls.add(toToolCall(refundCheck, "LOW", "{\"orderId\":" + orderId + "}"));
        JsonNode refundNode = parseJson(refundCheck.getPayloadJson());
        String payStatus = refundNode != null ? refundNode.path("paymentStatus").asText("PENDING") : "PENDING";
        String orderStatus = refundNode != null ? refundNode.path("orderStatus").asText("ORDERED") : "ORDERED";
        String refundStatus = refundNode != null ? refundNode.path("refundStatus").asText("NOT_REQUESTED") : "NOT_REQUESTED";

        if ("REFUND_INITIATED".equalsIgnoreCase(refundStatus)) {
            return Optional.of(new ActionTurnOutcome(
                    refundNode.path("refundMessage").asText("Refund is already initiated for #" + orderNumber + "."),
                    "REQUEST_REFUND", false, toolCalls.get(toolCalls.size() - 1), null));
        }
        if (!"SUCCESS".equalsIgnoreCase(payStatus)) {
            return Optional.of(new ActionTurnOutcome(
                    "Order **#" + orderNumber + "** has payment status **" + payStatus
                            + "**, so no completed charge exists to refund.",
                    "REQUEST_REFUND", false, toolCalls.get(toolCalls.size() - 1), null));
        }
        if ("SHIPPED".equalsIgnoreCase(orderStatus) || "ORDERED".equalsIgnoreCase(orderStatus) || "PROCESSING".equalsIgnoreCase(orderStatus)) {
            return Optional.of(new ActionTurnOutcome(
                    "Order **#" + orderNumber + "** is currently **" + orderStatus
                            + "**. " + ("SHIPPED".equalsIgnoreCase(orderStatus)
                            ? "Refunds can be requested after delivery via a return."
                            : "Please cancel the order first to initiate your automatic refund."),
                    "REQUEST_REFUND", false, null, null));
        }

        double total = order.path("totalPrice").asDouble(0.0);
        ConversationPendingActionEntity pending = saveNewPendingAction(
                conversationId, externalCustomerId, "request_refund", "REQUEST_REFUND",
                orderId, orderNumber,
                Map.of("reason", extractReason(message, "Customer requested refund via AI Support"),
                        "verificationNote", "Confirmed via verified SUPPORT_CUSTOMER session"),
                "Initiate Refund Workflow for Order #" + orderNumber + " (₹" + String.format(Locale.ROOT, "%.2f", total) + ")",
                "HIGH", STATUS_PENDING_CONFIRMATION);

        String promptText = "Order **#" + orderNumber + "** (Amount: **₹" + String.format(Locale.ROOT, "%.2f", total)
                + "**) is eligible for the refund workflow. Because refunds are verified financial actions, "
                + "please confirm (**Yes** / **Confirm**) so I can submit your verified refund request.";
        return Optional.of(new ActionTurnOutcome(
                promptText, "REQUEST_REFUND", false, null, buildActionPromptMap(pending)));
    }

    private Optional<ActionTurnOutcome> handleUpdateAddressIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        OrderResolution orderRes = resolveTargetOrder(tenantSchema, externalCustomerId, customerEmail, message, toolCalls, true);
        if (orderRes.errorReply() != null) {
            return Optional.of(new ActionTurnOutcome(orderRes.errorReply(), "UPDATE_ADDRESS", false, null, null));
        }
        JsonNode order = orderRes.orderNode();
        long orderId = order.path("orderId").asLong();
        String orderNumber = order.path("orderNumber").asText("ORD-" + orderId);
        String status = order.path("status").asText("ORDERED").toUpperCase(Locale.ROOT);

        if (!"ORDERED".equals(status) && !"PROCESSING".equals(status)) {
            return Optional.of(new ActionTurnOutcome(
                    "The delivery address for Order **#" + orderNumber + "** can no longer be changed because its status is **"
                            + status + "**.",
                    "UPDATE_ADDRESS", false, null, null));
        }

        Map<String, Object> parsedAddr = parseAddressFields(message);
        if (parsedAddr.isEmpty()) {
            saveNewPendingAction(
                    conversationId, externalCustomerId, "update_delivery_address", "UPDATE_ADDRESS",
                    orderId, orderNumber, Map.of(),
                    "Collect new delivery address for Order #" + orderNumber, "MEDIUM", STATUS_PENDING_SLOTS);
            return Optional.of(new ActionTurnOutcome(
                    "Order **#" + orderNumber + "** is **" + status
                            + "** and eligible for a delivery address update. Please reply with your new street address, city, state, and 6-digit pincode (for example: `221B Baker St, Bengaluru, Karnataka, 560001`).",
                    "UPDATE_ADDRESS", false, null, null));
        }

        String formatted = formatAddressPreview(parsedAddr);
        ConversationPendingActionEntity pending = saveNewPendingAction(
                conversationId, externalCustomerId, "update_delivery_address", "UPDATE_ADDRESS",
                orderId, orderNumber, parsedAddr,
                "Update Address for Order #" + orderNumber + " to " + formatted, "MEDIUM", STATUS_PENDING_CONFIRMATION);

        return Optional.of(new ActionTurnOutcome(
                "Order **#" + orderNumber + "** can be updated to **" + formatted
                        + "**. Would you like me to save this delivery address?",
                "UPDATE_ADDRESS", false, null, buildActionPromptMap(pending)));
    }

    private Optional<ActionTurnOutcome> handleResendInvoiceIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        OrderResolution orderRes = resolveTargetOrder(tenantSchema, externalCustomerId, customerEmail, message, toolCalls, false);
        if (orderRes.errorReply() != null) {
            return Optional.of(new ActionTurnOutcome(orderRes.errorReply(), "RESEND_INVOICE", false, null, null));
        }
        JsonNode order = orderRes.orderNode();
        long orderId = order.path("orderId").asLong();
        String idemKey = "inv:" + conversationId + ":" + orderId + ":" + (System.currentTimeMillis() / 10000L);

        RestToolResponse resp = integrationTunnelClient.executeRestTool(
                tenantSchema, "resend_invoice", Map.of("orderId", String.valueOf(orderId)),
                Map.of(), Map.of(), idemKey, externalCustomerId);
        ToolCallResult tc = toToolCall(resp, "LOW", "{\"orderId\":" + orderId + "}");
        toolCalls.add(tc);

        if (resp.isSucceeded()) {
            JsonNode data = parseJson(resp.getPayloadJson());
            String reply = data != null ? data.path("message").asText("") : "";
            return Optional.of(new ActionTurnOutcome(
                    reply.isBlank() ? "Invoice for **#ORD-" + orderId + "** has been sent to " + customerEmail + "." : reply,
                    "RESEND_INVOICE", true, tc, null));
        }
        return Optional.of(new ActionTurnOutcome(
                resp.getErrorMessage() != null ? resp.getErrorMessage() : "Could not resend invoice right now.",
                "RESEND_INVOICE", false, tc, null));
    }

    private Optional<ActionTurnOutcome> handleComplaintIntent(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, List<ToolCallResult> toolCalls) {
        Long explicitOrderId = extractOrderId(message);
        if (explicitOrderId == null) {
            RestToolResponse listResp = integrationTunnelClient.executeRestTool(
                    tenantSchema, "list_orders", Map.of(), Map.of(), externalCustomerId);
            if (listResp.isSucceeded()) {
                toolCalls.add(toToolCall(listResp, "LOW", "{\"customerId\":" + externalCustomerId + "}"));
                JsonNode arr = parseJson(listResp.getPayloadJson());
                if (arr != null && arr.isArray() && !arr.isEmpty()) {
                    explicitOrderId = arr.get(0).path("orderId").asLong();
                }
            }
        }

        String lower = message.toLowerCase(Locale.ROOT);
        String category = lower.contains("damaged") || lower.contains("broken") ? "DAMAGED_ITEM"
                : lower.contains("wrong") ? "WRONG_ITEM"
                : lower.contains("missing") ? "MISSING_ITEM"
                : "DELIVERY_DELAY";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("category", category);
        body.put("description", message);
        if (explicitOrderId != null) {
            body.put("orderId", explicitOrderId);
        }

        String toolName = explicitOrderId != null ? "create_complaint" : "create_general_complaint";
        Map<String, String> pathParams = explicitOrderId != null
                ? Map.of("orderId", String.valueOf(explicitOrderId))
                : Map.of();
        String idemKey = "cmp:" + conversationId + ":" + UUID.randomUUID();

        RestToolResponse resp = integrationTunnelClient.executeRestTool(
                tenantSchema, toolName, pathParams, Map.of(), body, idemKey, externalCustomerId);
        ToolCallResult tc = toToolCall(resp, "LOW", "{\"category\":\"" + category + "\"}");
        toolCalls.add(tc);

        if (resp.isSucceeded()) {
            JsonNode data = parseJson(resp.getPayloadJson());
            String reply = data != null ? data.path("message").asText("") : "";
            return Optional.of(new ActionTurnOutcome(
                    reply.isBlank() ? "Your complaint has been logged with our team." : reply,
                    "CREATE_COMPLAINT", true, tc, null));
        }
        return Optional.of(new ActionTurnOutcome(
                resp.getErrorMessage() != null ? resp.getErrorMessage() : "Unable to log complaint right now.",
                "CREATE_COMPLAINT", false, tc, null));
    }

    private Optional<ActionTurnOutcome> handleSlotFollowUp(
            String tenantSchema, UUID conversationId, String externalCustomerId, String customerEmail,
            String message, ConversationPendingActionEntity active, List<ToolCallResult> toolCalls) {
        if (!"update_delivery_address".equals(active.getToolName())) {
            return Optional.empty();
        }
        Map<String, Object> parsedAddr = parseAddressFields(message);
        if (parsedAddr.isEmpty()) {
            return Optional.of(new ActionTurnOutcome(
                    "Please include the street address and city (for example: `221B MG Road, Bengaluru, Karnataka, 560001`).",
                    active.getActionType(), false, null, null));
        }
        String formatted = formatAddressPreview(parsedAddr);
        ConversationPendingActionEntity updated = transactionTemplate.execute(status -> {
            active.setPayloadJson(writeJsonSafe(parsedAddr));
            active.setStatus(STATUS_PENDING_CONFIRMATION);
            active.setConfirmationPrompt("Update delivery address for #" + active.getOrderNumber() + " to " + formatted);
            active.setExpiresAt(Instant.now().plus(15, ChronoUnit.MINUTES));
            return pendingActionRepository.save(active);
        });
        return Optional.of(new ActionTurnOutcome(
                "Got it — update delivery address for Order **#" + active.getOrderNumber() + "** to **" + formatted
                        + "**. Should I confirm and save this change?",
                "UPDATE_ADDRESS", false, null, buildActionPromptMap(updated != null ? updated : active)));
    }

    private ActionTurnOutcome executeConfirmedPendingAction(
            String tenantSchema,
            UUID conversationId,
            ConversationPendingActionEntity active,
            List<ToolCallResult> toolCalls) {
        Map<String, String> pathParams = active.getOrderId() != null
                ? Map.of("orderId", String.valueOf(active.getOrderId()))
                : Map.of();
        Map<String, Object> bodyParams = parseMapSafe(active.getPayloadJson());

        RestToolResponse resp = integrationTunnelClient.executeRestTool(
                tenantSchema,
                active.getToolName(),
                pathParams,
                Map.of(),
                bodyParams,
                active.getIdempotencyKey(),
                active.getExternalCustomerId()
        );
        ToolCallResult tc = toToolCall(resp, active.getRiskLevel(), active.getPayloadJson());
        toolCalls.add(tc);

        if (resp.isSucceeded()) {
            updatePendingStatus(active.getId(), STATUS_EXECUTED);
            JsonNode data = parseJson(resp.getPayloadJson());
            String backendMsg = data != null ? data.path("message").asText("") : "";

            if ("HIGH".equalsIgnoreCase(active.getRiskLevel()) || "request_refund".equalsIgnoreCase(active.getToolName())) {
                recordSupervisorAuditEntry(conversationId, active, backendMsg);
            }

            String finalReply = !backendMsg.isBlank()
                    ? backendMsg
                    : "Completed **" + humanActionLabel(active.getToolName()) + "** for Order **#"
                            + safeOrderLabel(active.getOrderNumber(), active.getOrderId()) + "**.";
            return new ActionTurnOutcome(finalReply, active.getActionType(), true, tc, null);
        }

        updatePendingStatus(active.getId(), STATUS_FAILED);
        String errReply = resp.getErrorMessage() != null && !resp.getErrorMessage().isBlank()
                ? resp.getErrorMessage()
                : "That action could not be completed (" + humanActionLabel(active.getToolName()) + ").";
        return new ActionTurnOutcome(errReply, active.getActionType(), false, tc, null);
    }

    private void recordSupervisorAuditEntry(
            UUID conversationId, ConversationPendingActionEntity active, String summary) {
        try {
            transactionTemplate.executeWithoutResult(status -> approvalRequestRepository.save(ApprovalRequestEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conversationId)
                    .customerId(active.getCustomerId())
                    .toolName(active.getToolName())
                    .riskLevel("HIGH")
                    .actionSummary(summary != null && !summary.isBlank()
                            ? (summary.length() > 280 ? summary.substring(0, 277) + "..." : summary)
                            : active.getConfirmationPrompt())
                    .sanitizedPayload(active.getPayloadJson())
                    .status("APPROVED")
                    .decidedByName("Customer Verified Session (" + active.getExternalCustomerId() + ")")
                    .decisionReason("Confirmed by authenticated customer & validated by E-commerce backend policy")
                    .build()));
        } catch (Exception ex) {
            log.debug("Skipped optional supervisor audit mirror: {}", ex.getMessage());
        }
    }

    private record OrderResolution(JsonNode orderNode, String errorReply) {}

    private OrderResolution resolveTargetOrder(
            String tenantSchema,
            String externalCustomerId,
            String customerEmail,
            String message,
            List<ToolCallResult> toolCalls,
            boolean preferUnshipped) {
        Long explicitOrderId = extractOrderId(message);
        if (explicitOrderId != null) {
            RestToolResponse detailResp = integrationTunnelClient.executeRestTool(
                    tenantSchema, "get_order", Map.of("orderId", String.valueOf(explicitOrderId)), Map.of(), externalCustomerId);
            if (detailResp.isSucceeded()) {
                toolCalls.add(toToolCall(detailResp, "LOW", "{\"orderId\":" + explicitOrderId + "}"));
                return new OrderResolution(parseJson(detailResp.getPayloadJson()), null);
            }
            return new OrderResolution(null,
                    "I couldn't find Order **#ORD-" + explicitOrderId + "** under your account (" + customerEmail + ").");
        }

        RestToolResponse listResp = integrationTunnelClient.executeRestTool(
                tenantSchema, "list_orders", Map.of(), Map.of(), externalCustomerId);
        if (!listResp.isSucceeded()) {
            return new OrderResolution(null, "I couldn't retrieve your orders right now. Please try again in a moment.");
        }
        toolCalls.add(toToolCall(listResp, "LOW", "{\"customerId\":" + externalCustomerId + "}"));
        JsonNode orders = parseJson(listResp.getPayloadJson());
        if (orders == null || !orders.isArray() || orders.isEmpty()) {
            return new OrderResolution(null, "I checked your account (" + customerEmail + ") and couldn't find any placed orders yet.");
        }

        JsonNode selected = null;
        if (preferUnshipped) {
            for (JsonNode o : orders) {
                String st = o.path("status").asText("");
                if ("ORDERED".equalsIgnoreCase(st) || "PROCESSING".equalsIgnoreCase(st)) {
                    selected = o;
                    break;
                }
            }
        }
        if (selected == null) {
            selected = orders.get(0);
        }
        return new OrderResolution(selected, null);
    }

    private ConversationPendingActionEntity saveNewPendingAction(
            UUID conversationId,
            String externalCustomerId,
            String toolName,
            String actionType,
            Long orderId,
            String orderNumber,
            Map<String, Object> bodyParams,
            String confirmationPrompt,
            String riskLevel,
            String statusValue) {
        return transactionTemplate.execute(status -> {
            ConversationEntity conv = conversationRepository.findById(conversationId).orElse(null);
            UUID internalCustomerId = conv != null ? conv.getCustomerId() : UUID.randomUUID();

            pendingActionRepository.findTopByConversationIdAndStatusInOrderByUpdatedAtDesc(
                    conversationId, List.of(STATUS_PENDING_CONFIRMATION, STATUS_PENDING_SLOTS))
                    .ifPresent(existing -> {
                        existing.setStatus(STATUS_EXPIRED);
                        pendingActionRepository.save(existing);
                    });

            ConversationPendingActionEntity entity = ConversationPendingActionEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conversationId)
                    .customerId(internalCustomerId)
                    .externalCustomerId(externalCustomerId)
                    .toolName(toolName)
                    .actionType(actionType)
                    .orderId(orderId)
                    .orderNumber(orderNumber)
                    .payloadJson(writeJsonSafe(bodyParams))
                    .confirmationPrompt(confirmationPrompt)
                    .idempotencyKey(toolName + ":" + conversationId + ":" + orderId + ":" + UUID.randomUUID())
                    .riskLevel(riskLevel)
                    .status(statusValue)
                    .expiresAt(Instant.now().plus(15, ChronoUnit.MINUTES))
                    .build();
            return pendingActionRepository.save(entity);
        });
    }

    private Optional<ConversationPendingActionEntity> loadActivePendingAction(UUID conversationId) {
        return transactionTemplate.execute(status ->
                pendingActionRepository.findTopByConversationIdAndStatusInOrderByUpdatedAtDesc(
                        conversationId, List.of(STATUS_PENDING_CONFIRMATION, STATUS_PENDING_SLOTS)));
    }

    private void updatePendingStatus(UUID pendingId, String newStatus) {
        transactionTemplate.executeWithoutResult(status ->
                pendingActionRepository.findById(pendingId).ifPresent(entity -> {
                    entity.setStatus(newStatus);
                    pendingActionRepository.save(entity);
                }));
    }

    private void persistToolCalls(UUID conversationId, List<ToolCallResult> toolCalls) {
        if (toolCalls == null || toolCalls.isEmpty()) return;
        transactionTemplate.executeWithoutResult(status -> {
            for (ToolCallResult tc : toolCalls) {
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

    private void markConversationActionCompleted(UUID conversationId, String intent) {
        transactionTemplate.executeWithoutResult(status ->
                conversationRepository.findById(conversationId).ifPresent(conv -> {
                    conv.setDetectedIntent(intent);
                    conv.setResolutionType("ACTION_COMPLETED");
                    conv.setUpdatedAt(Instant.now());
                    conversationRepository.save(conv);
                }));
    }

    private Map<String, Object> buildActionPromptMap(ConversationPendingActionEntity action) {
        if (action == null) return null;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("actionId", action.getId().toString());
        map.put("toolName", action.getToolName());
        map.put("actionType", action.getActionType());
        map.put("orderId", action.getOrderId());
        map.put("orderNumber", action.getOrderNumber());
        map.put("summary", action.getConfirmationPrompt());
        map.put("riskLevel", action.getRiskLevel());
        map.put("requiresConfirmation", STATUS_PENDING_CONFIRMATION.equals(action.getStatus()));
        return map;
    }

    private Long extractOrderId(String message) {
        Matcher m = ORDER_ID_PATTERN.matcher(message);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {}
        }
        return null;
    }

    private Map<String, Object> parseAddressFields(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) return Map.of();
        String cleaned = rawMessage
                .replaceAll("(?i)^.*?(?:(?:address|location)(?:\\s+(?:for|of)\\s+(?:order\\s*)?#?(?:ord[-_]?)?\\d+)?\\s*(?:to|is|as|:)|deliver\\s*to|ship\\s*to)\\s*", "")
                .trim();
        if (cleaned.length() < 8 || cleaned.equalsIgnoreCase(rawMessage.trim())
                && containsAny(rawMessage.toLowerCase(Locale.ROOT), "change", "update", "modify")
                && !rawMessage.contains(",")) {
            return Map.of();
        }
        String pincode = null;
        Matcher pinM = PINCODE_PATTERN.matcher(cleaned);
        if (pinM.find()) {
            pincode = pinM.group(1);
        }
        String[] parts = cleaned.split(",");
        Map<String, Object> addr = new LinkedHashMap<>();
        if (parts.length >= 3) {
            addr.put("deliveryAddress", parts[0].trim());
            addr.put("deliveryCity", parts[1].trim());
            String tail = parts[2].replaceAll("\\b\\d{6}\\b", "").replace("-", "").trim();
            if (!tail.isBlank()) addr.put("deliveryState", tail);
            if (parts.length >= 4 && pincode == null) {
                Matcher p2 = PINCODE_PATTERN.matcher(parts[3]);
                if (p2.find()) pincode = p2.group(1);
            }
        } else if (parts.length == 2) {
            addr.put("deliveryAddress", parts[0].trim());
            addr.put("deliveryCity", parts[1].replaceAll("\\b\\d{6}\\b", "").trim());
        } else {
            addr.put("deliveryAddress", cleaned.replaceAll("\\b\\d{6}\\b", "").trim());
        }
        if (pincode != null) addr.put("deliveryPincode", pincode);
        return addr;
    }

    private String formatAddressPreview(Map<String, Object> addr) {
        List<String> parts = new ArrayList<>();
        if (addr.get("deliveryAddress") != null) parts.add(String.valueOf(addr.get("deliveryAddress")));
        if (addr.get("deliveryCity") != null && !String.valueOf(addr.get("deliveryCity")).isBlank()) {
            parts.add(String.valueOf(addr.get("deliveryCity")));
        }
        if (addr.get("deliveryState") != null && !String.valueOf(addr.get("deliveryState")).isBlank()) {
            parts.add(String.valueOf(addr.get("deliveryState")));
        }
        if (addr.get("deliveryPincode") != null) parts.add(String.valueOf(addr.get("deliveryPincode")));
        return String.join(", ", parts);
    }

    private boolean isConfirmation(String lower) {
        String norm = lower.replaceAll("[.!?,]", "").trim();
        return CONFIRM_WORDS.contains(norm)
                || norm.startsWith("yes ")
                || norm.startsWith("confirm ")
                || norm.equals("yes, proceed");
    }

    private boolean isRejection(String lower) {
        String norm = lower.replaceAll("[.!?,]", "").trim();
        return REJECT_WORDS.contains(norm) || norm.startsWith("no,") || norm.startsWith("no ");
    }

    private String extractReason(String message, String fallback) {
        return message.length() > 12 ? (message.length() > 240 ? message.substring(0, 240) : message) : fallback;
    }

    private String humanActionLabel(String toolName) {
        if (toolName == null) return "action";
        return switch (toolName) {
            case "cancel_order" -> "Cancel Order";
            case "create_return" -> "Start Return";
            case "request_refund" -> "Request Refund";
            case "update_delivery_address" -> "Update Delivery Address";
            case "resend_invoice" -> "Resend Invoice";
            case "create_complaint" -> "Log Delivery Complaint";
            default -> toolName.replace("_", " ");
        };
    }

    private String safeOrderLabel(String orderNumber, Long orderId) {
        if (orderNumber != null && !orderNumber.isBlank()) return "#" + orderNumber;
        return orderId != null ? "#ORD-" + orderId : "your order";
    }

    private ToolCallResult toToolCall(RestToolResponse resp, String riskLevel, String sanitizedInput) {
        String out = resp.isSucceeded() ? resp.getPayloadJson() : resp.getErrorMessage();
        if (out != null && out.length() > 1800) out = out.substring(0, 1797) + "...";
        return ToolCallResult.builder()
                .toolName(resp.getToolName())
                .riskLevel(riskLevel)
                .status(resp.isSucceeded() ? "SUCCEEDED" : "FAILED")
                .sanitizedInput(sanitizedInput)
                .verifiedOutput(out)
                .latencyMs(resp.getLatencyMs())
                .build();
    }

    private JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseMapSafe(String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(raw, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String writeJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj != null ? obj : Map.of());
        } catch (Exception ex) {
            return "{}";
        }
    }

    private boolean containsAny(String text, String... terms) {
        for (String t : terms) {
            if (text.contains(t)) return true;
        }
        return false;
    }
}
