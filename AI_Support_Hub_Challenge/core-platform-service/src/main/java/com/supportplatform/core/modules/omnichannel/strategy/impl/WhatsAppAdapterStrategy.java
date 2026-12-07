package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class WhatsAppAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.WHATSAPP;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.WHATSAPP)
                .conversationId(raw.getConversationId())
                .senderHandle(raw.getSenderHandle().replaceAll("\\s+", ""))
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank() ? raw.getSenderName().trim() : "WhatsApp Customer")
                .normalizedText(raw.getMessage().trim())
                .preAuthenticatedSession(false)
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        return Map.of(
                "messaging_product", "whatsapp",
                "type", "text",
                "text", Map.of("body", reply.getReplyText())
        );
    }
}
