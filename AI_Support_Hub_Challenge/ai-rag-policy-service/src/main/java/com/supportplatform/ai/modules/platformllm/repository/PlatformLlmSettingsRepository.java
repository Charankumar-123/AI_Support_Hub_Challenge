package com.supportplatform.ai.modules.platformllm.repository;

import com.supportplatform.ai.modules.platformllm.entity.PlatformLlmSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformLlmSettingsRepository extends JpaRepository<PlatformLlmSettingsEntity, String> {
}
