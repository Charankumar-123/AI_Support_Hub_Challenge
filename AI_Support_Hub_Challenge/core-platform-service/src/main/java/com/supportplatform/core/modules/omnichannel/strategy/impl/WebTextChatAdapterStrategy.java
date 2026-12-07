package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class WebTextChatAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.WEB_TEXT_CHAT;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.WEB_TEXT_CHAT)
                .conversationId(raw.getConversationId())
                .senderHandle(raw.getSenderHandle().trim().toLowerCase())
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank() ? raw.getSenderName().trim() : "Web Visitor")
                .normalizedText(raw.getMessage().trim())
                .preAuthenticatedSession(raw.getHostSessionToken() != null && !raw.getHostSessionToken().isBlank())
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        return Map.of(
                "widgetFormat", "TEXT_BUBBLE",
                "markdown", reply.getReplyText(),
                "conversationState", reply.getConversationState()
        );
    }
}
