package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.ChannelConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChannelConfigRepository extends JpaRepository<ChannelConfigEntity, String> {
    List<ChannelConfigEntity> findAllByOrderByChannelTypeAsc();
    List<ChannelConfigEntity> findByIsEnabledTrueOrderByChannelTypeAsc();
}
