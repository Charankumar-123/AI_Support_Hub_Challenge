package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Immutable compliance audit writer for all ticket lifecycle mutations.
 */
@Service
@RequiredArgsConstructor
public class TicketAuditService {

    private final TenantAuditLogRepository auditLogRepository;

    @Transactional
    public void record(
            AuthenticatedUserPrincipal actor,
            String actionType,
            String targetResource,
            String details) {
        String actorId = actor != null && actor.getUserId() != null ? actor.getUserId().toString() : "SYSTEM";
        String actorRole = (actor != null && actor.getRoles() != null && !actor.getRoles().isEmpty())
                ? actor.getRoles().get(0)
                : "SYSTEM";
        auditLogRepository.save(TenantAuditLogEntity.builder()
                .id(UUID.randomUUID())
                .actorId(actorId)
                .actorRole(actorRole)
                .actionType(actionType)
                .targetResource(targetResource)
                .outcome("SUCCEEDED")
                .traceId(MDC.get("traceId"))
                .details(details)
                .build());
    }
}
