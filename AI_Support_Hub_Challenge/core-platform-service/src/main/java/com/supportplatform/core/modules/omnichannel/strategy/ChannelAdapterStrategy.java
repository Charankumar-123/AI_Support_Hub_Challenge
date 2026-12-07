package com.supportplatform.core.modules.omnichannel.strategy;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;

import java.util.Map;

/**
 * Strategy Pattern for Omnichannel Customer Entry Adapters (OCP-compliant).
 * Each channel (Web Text, Web Voice, Telephone, WhatsApp, Email) implements
 * its own inbound normalization and outbound formatting without coupling to core orchestration.
 */
public interface ChannelAdapterStrategy {

    ChannelType getChannelType();

    NormalizedInboundMessage normalizeInbound(String tenantKey, InboundChannelRequestDto rawRequest);

    Map<String, Object> formatOutboundPayload(OmnichannelReplyResponseDto canonicalReply);
}
