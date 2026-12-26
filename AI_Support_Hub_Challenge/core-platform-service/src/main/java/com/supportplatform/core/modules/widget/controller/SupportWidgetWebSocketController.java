package com.supportplatform.core.modules.widget.controller;

import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.TypingPayload;
import com.supportplatform.core.modules.widget.service.SupportWidgetConversationService;
import com.supportplatform.core.modules.widget.service.SupportWidgetTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * STOMP WebSocket controller for real-time customer typing indicator updates.
 */
@Controller
@RequiredArgsConstructor
public class SupportWidgetWebSocketController {

    private final SupportWidgetTokenService tokenService;
    private final SupportWidgetConversationService conversationService;
    private final SimpMessagingTemplate messagingTemplate;

    @MessageMapping("/support/typing")
    public void handleTyping(TypingPayload payload) {
        if (payload == null || payload.getConversationId() == null || payload.getToken() == null) {
            return;
        }
        try {
            tokenService.executeAuthenticated(null, payload.getToken(), null, ctx -> {
                conversationService.requireOwnedConversation(ctx.customerId(), payload.getConversationId());
                Map<String, Object> event = new HashMap<>();
                event.put("type", "TYPING");
                event.put("conversationId", payload.getConversationId());
                event.put("senderType", "CUSTOMER");
                event.put("senderName", ctx.name());
                event.put("isTyping", payload.isTyping());
                event.put("timestamp", Instant.now().toString());
                messagingTemplate.convertAndSend(
                        "/topic/support/conversations/" + payload.getConversationId() + "/typing",
                        event);
                return null;
            });
        } catch (Exception ignored) {
            // Ignore unauthenticated or unauthorized typing frames
        }
    }
}
