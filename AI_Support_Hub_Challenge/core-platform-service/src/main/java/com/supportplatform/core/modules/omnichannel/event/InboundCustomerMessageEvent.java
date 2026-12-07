package com.supportplatform.core.modules.omnichannel.event;

import com.supportplatform.core.modules.omnichannel.ChannelType;

import java.time.Instant;
import java.util.UUID;

/**
 * Observer Pattern Domain Event emitted whenever a customer message is ingested
 * across any omnichannel entry mode.
 */
public record InboundCustomerMessageEvent(
        String tenantSchema,
        ChannelType channelType,
        UUID conversationId,
        UUID customerId,
        UUID ticketId,
        String conversationState,
        Instant occurredAtUtc
) {
}
