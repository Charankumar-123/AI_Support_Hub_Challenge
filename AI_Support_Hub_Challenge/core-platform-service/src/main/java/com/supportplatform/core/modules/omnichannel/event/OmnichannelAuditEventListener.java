package com.supportplatform.core.modules.omnichannel.event;

import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Observer Pattern Listener:
 * Uses TenantAuditLogRepository inside the active TenantContextHolder schema.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class OmnichannelAuditEventListener {

    private final TenantAuditLogRepository auditLogRepository;

    @EventListener
    public void onInboundCustomerMessage(InboundCustomerMessageEvent event) {
        try {
            auditLogRepository.save(TenantAuditLogEntity.builder()
                    .id(UUID.randomUUID())
                    .actorId(event.customerId().toString())
                    .actorRole("END_CUSTOMER")
                    .actionType("OMNICHANNEL_MESSAGE_INGESTED")
                    .targetResource("conv:" + event.conversationId())
                    .outcome("SUCCEEDED")
                    .traceId(MDC.get("traceId"))
                    .details("channel=" + event.channelType() + ", state=" + event.conversationState()
                            + (event.ticketId() != null ? ", ticketId=" + event.ticketId() : ""))
                    .build());
        } catch (Exception e) {
            log.warn("Failed to record omnichannel audit event for schema={}: {}", event.tenantSchema(), e.getMessage());
        }
    }
}
