package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class EmailAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.EMAIL;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        String subject = raw.getSubject() != null && !raw.getSubject().isBlank()
                ? raw.getSubject().trim() : "Customer Email Support Request";
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.EMAIL)
                .conversationId(raw.getConversationId())
                .senderHandle(raw.getSenderHandle().trim().toLowerCase())
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank() ? raw.getSenderName().trim() : raw.getSenderHandle().trim())
                .subject(subject)
                .normalizedText(raw.getMessage().trim())
                .preAuthenticatedSession(false)
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        return Map.of(
                "deliveryMode", "EMAIL_THREAD_REPLY",
                "subject", reply.getTicketNumber() != null ? "Re: [" + reply.getTicketNumber() + "] Support Update" : "Re: Support Update",
                "bodyText", reply.getReplyText()
        );
    }
}
