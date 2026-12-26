package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.TeamMemberEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TeamMemberRepository extends JpaRepository<TeamMemberEntity, UUID> {
    List<TeamMemberEntity> findByTeamId(UUID teamId);
    List<TeamMemberEntity> findByTeamIdIn(Collection<UUID> teamIds);
    List<TeamMemberEntity> findByAgentId(UUID agentId);
    Optional<TeamMemberEntity> findByTeamIdAndAgentId(UUID teamId, UUID agentId);
    void deleteByTeamIdAndAgentId(UUID teamId, UUID agentId);
    long countByTeamId(UUID teamId);
}
