package com.supportplatform.core.modules.omnichannel.strategy.impl;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class WebVoiceChatAdapterStrategy implements ChannelAdapterStrategy {

    @Override
    public ChannelType getChannelType() {
        return ChannelType.WEB_VOICE_CHAT;
    }

    @Override
    public NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto raw) {
        return NormalizedInboundMessage.builder()
                .tenantKey(tenantKey)
                .channelType(ChannelType.WEB_VOICE_CHAT)
                .conversationId(raw.getConversationId())
                .senderHandle(raw.getSenderHandle().trim().toLowerCase())
                .senderName(raw.getSenderName() != null && !raw.getSenderName().isBlank() ? raw.getSenderName().trim() : "Web Voice Caller")
                .normalizedText(raw.getMessage().trim())
                .preAuthenticatedSession(raw.getHostSessionToken() != null && !raw.getHostSessionToken().isBlank())
                .build();
    }

    @Override
    public Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto reply) {
        return Map.of(
                "widgetFormat", "WEBRTC_VOICE_TTS",
                "ttsText", reply.getVoiceTtsPrompt() != null ? reply.getVoiceTtsPrompt() : reply.getReplyText(),
                "bargeInEnabled", true
        );
    }
}
