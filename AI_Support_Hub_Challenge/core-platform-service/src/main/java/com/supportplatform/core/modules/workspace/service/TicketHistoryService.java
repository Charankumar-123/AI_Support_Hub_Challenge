package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketActivityDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketStatusHistoryDto;
import com.supportplatform.core.modules.workspace.entity.TicketActivityEntity;
import com.supportplatform.core.modules.workspace.entity.TicketStatusHistoryEntity;
import com.supportplatform.core.modules.workspace.repository.TicketActivityRepository;
import com.supportplatform.core.modules.workspace.repository.TicketStatusHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Records and queries immutable ticket activity events and status transition timelines.
 */
@Service
@RequiredArgsConstructor
public class TicketHistoryService {

    private final TicketActivityRepository activityRepository;
    private final TicketStatusHistoryRepository statusHistoryRepository;

    @Transactional
    public void recordActivity(
            UUID ticketId,
            String activityType,
            AuthenticatedUserPrincipal actor,
            String description,
            String metadataJson) {
        String actorId = actor != null && actor.getUserId() != null ? actor.getUserId().toString() : "SYSTEM";
        String actorName = actor != null && actor.getFullName() != null ? actor.getFullName() : "E-Desk System";
        String actorRole = (actor != null && actor.getRoles() != null && !actor.getRoles().isEmpty())
                ? actor.getRoles().get(0)
                : "SYSTEM";

        activityRepository.save(TicketActivityEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .activityType(activityType)
                .actorId(actorId)
                .actorName(actorName)
                .actorRole(actorRole)
                .description(description)
                .metadataJson(metadataJson)
                .build());
    }

    @Transactional
    public void recordStatusTransition(
            UUID ticketId,
            String fromStatus,
            String toStatus,
            AuthenticatedUserPrincipal actor,
            String reason) {
        String changedById = actor != null && actor.getUserId() != null ? actor.getUserId().toString() : "SYSTEM";
        String changedByName = actor != null && actor.getFullName() != null ? actor.getFullName() : "E-Desk System";

        statusHistoryRepository.save(TicketStatusHistoryEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .fromStatus(fromStatus)
                .toStatus(toStatus)
                .changedById(changedById)
                .changedByName(changedByName)
                .reason(reason)
                .build());
    }

    @Transactional(readOnly = true)
    public List<TicketActivityDto> listActivities(UUID ticketId) {
        return activityRepository.findByTicketIdOrderByCreatedAtAsc(ticketId).stream()
                .map(a -> TicketActivityDto.builder()
                        .id(a.getId())
                        .activityType(a.getActivityType())
                        .actorName(a.getActorName())
                        .actorRole(a.getActorRole())
                        .description(a.getDescription())
                        .createdAtUtc(a.getCreatedAt() != null ? a.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TicketStatusHistoryDto> listStatusHistory(UUID ticketId) {
        return statusHistoryRepository.findByTicketIdOrderByCreatedAtAsc(ticketId).stream()
                .map(s -> TicketStatusHistoryDto.builder()
                        .id(s.getId())
                        .fromStatus(s.getFromStatus())
                        .toStatus(s.getToStatus())
                        .changedByName(s.getChangedByName())
                        .reason(s.getReason())
                        .createdAtUtc(s.getCreatedAt() != null ? s.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }
}
