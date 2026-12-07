package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class TelephoneCallAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.TELEPHONE_CALL;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        String text = raw.getMessage().trim();
        if (raw.getDtmfDigits() != null && !raw.getDtmfDigits().isBlank()) {
            text = text + " [DTMF:" + raw.getDtmfDigits().trim() + "]";
        }
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.TELEPHONE_CALL)
                .conversationId(raw.getConversationId())
                .senderHandle(raw.getSenderHandle().replaceAll("\\s+", ""))
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank() ? raw.getSenderName().trim() : "Phone Caller")
                .normalizedText(text)
                .preAuthenticatedSession(false)
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        String prompt = reply.getVoiceTtsPrompt() != null ? reply.getVoiceTtsPrompt() : reply.getReplyText();
        return Map.of(
                "protocol", "SIP_TWIML",
                "say", prompt,
                "gatherDtmf", "AWAITING_VERIFICATION".equals(reply.getConversationState()),
                "warmTransferReady", "HUMAN_TAKEOVER".equals(reply.getConversationState())
        );
    }
}
