package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TicketAccessTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface TicketAccessTokenRepository extends JpaRepository<TicketAccessTokenEntity, UUID> {
    Optional<TicketAccessTokenEntity> findByTokenHashAndRevokedFalse(String tokenHash);
}
