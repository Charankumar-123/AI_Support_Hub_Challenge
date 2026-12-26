package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class MobileSdkAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.MOBILE_SDK;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        String cleanHandle = raw.getSenderHandle() != null ? raw.getSenderHandle().trim() : "mobile-guest";
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.MOBILE_SDK)
                .conversationId(raw.getConversationId())
                .senderHandle(cleanHandle)
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank()
                        ? raw.getSenderName().trim() : "Mobile App User")
                .normalizedText(raw.getMessage().trim())
                .subject(raw.getSubject())
                .preAuthenticatedSession(raw.getHostSessionToken() != null && !raw.getHostSessionToken().isBlank())
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sdkChannel", "MOBILE_IN_APP");
        out.put("conversationId", reply.getConversationId() != null ? reply.getConversationId().toString() : "");
        out.put("ownershipState", reply.getOwnershipState() != null ? reply.getOwnershipState() : "AI_ACTIVE");
        out.put("ticketNumber", reply.getTicketNumber());
        out.put("text", reply.getReplyText() != null ? reply.getReplyText() : "");
        return out;
    }
}
