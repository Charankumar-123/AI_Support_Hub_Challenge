package com.supportplatform.core.modules.iam.repository;

import com.supportplatform.core.modules.iam.entity.RefreshTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now WHERE r.tokenFamilyId = :familyId AND r.revokedAt IS NULL")
    int revokeEntireFamily(@Param("familyId") UUID familyId, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now WHERE r.userId = :userId AND r.userScope = :scope AND r.revokedAt IS NULL")
    int revokeAllForUser(@Param("userId") UUID userId, @Param("scope") String scope, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE RefreshTokenEntity r SET r.revokedAt = :now WHERE r.organizationId = :orgId AND r.revokedAt IS NULL")
    int revokeAllForOrganization(@Param("orgId") UUID orgId, @Param("now") Instant now);
}
