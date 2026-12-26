package com.supportplatform.ai.modules.platformllm.service;

import com.supportplatform.ai.global.multitenancy.TenantContextHolder;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderFactory;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import com.supportplatform.ai.modules.platformllm.entity.PlatformLlmSettingsEntity;
import com.supportplatform.ai.modules.platformllm.repository.PlatformLlmSettingsRepository;
import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Single Global Active LLM Configuration Service (Hybrid Control Plane Pattern):
 *  - API keys remain strictly in environment variables (never stored in DB).
 *  - Platform Super Admin can hot-switch the single active provider & model at runtime with zero restart.
 *  - Active selection is cached in memory via AtomicReference for zero-latency voice/chat reads.
 */
@Slf4j
@Service
public class PlatformLlmSettingsService {

    private final PlatformLlmSettingsRepository repository;
    private final LlmProviderFactory providerFactory;
    private final String envDefaultProvider;
    private final String envActiveModel;
    private final AtomicReference<ActiveLlmSelection> cachedSelection;

    public record ActiveLlmSelection(
            String providerKey,
            String modelName,
            String updatedBy,
            Instant updatedAt
    ) {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProviderStatusDto {
        private String providerKey;
        private String displayName;
        private String defaultModel;
        private boolean configured;
        private boolean active;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlatformLlmSettingsResponseDto {
        private String activeProvider;
        private String activeModel;
        private String updatedBy;
        private String updatedAtUtc;
        private List<ProviderStatusDto> availableProviders;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdatePlatformLlmRequestDto {
        @NotBlank(message = "activeProvider is required")
        private String activeProvider;
        private String activeModel;
    }

    public PlatformLlmSettingsService(
            PlatformLlmSettingsRepository repository,
            LlmProviderFactory providerFactory,
            @Value("${platform.llm.default-provider:OLLAMA}") String envDefaultProvider,
            @Value("${platform.llm.active-model:}") String envActiveModel) {
        this.repository = repository;
        this.providerFactory = providerFactory;
        this.envDefaultProvider = envDefaultProvider != null ? envDefaultProvider.trim().toUpperCase() : "OLLAMA";
        this.envActiveModel = envActiveModel != null ? envActiveModel.trim() : "";

        LlmProviderStrategy initial = providerFactory.resolve(this.envDefaultProvider);
        String initialModel = !this.envActiveModel.isBlank() ? this.envActiveModel : initial.defaultModel();
        this.cachedSelection = new AtomicReference<>(
                new ActiveLlmSelection(initial.providerKey(), initialModel, "SYSTEM_ENV", Instant.now()));
    }

    @PostConstruct
    public void loadPersistedSelectionOnStartup() {
        String prev = TenantContextHolder.getTenantSchema();
        try {
            TenantContextHolder.setTenantSchema("public");
            repository.findById(PlatformLlmSettingsEntity.GLOBAL_ID).ifPresent(entity -> {
                LlmProviderStrategy resolved = providerFactory.resolve(entity.getActiveProvider());
                boolean sameProvider = resolved.providerKey().equalsIgnoreCase(entity.getActiveProvider());
                String model = sameProvider && entity.getActiveModel() != null && !entity.getActiveModel().isBlank()
                        ? entity.getActiveModel().trim()
                        : resolved.defaultModel();
                cachedSelection.set(new ActiveLlmSelection(
                        resolved.providerKey(), model, entity.getUpdatedBy(), entity.getUpdatedAt()));
                log.info("Loaded persisted global active LLM: provider={}, model={}",
                        resolved.providerKey(), model);
            });
        } catch (Exception ex) {
            log.warn("Using env default LLM selection (public.platform_llm_settings not yet loaded): {}", ex.getMessage());
        } finally {
            if (prev != null) {
                TenantContextHolder.setTenantSchema(prev);
            } else {
                TenantContextHolder.clear();
            }
        }
    }

    public ActiveLlmSelection getActiveSelection() {
        return cachedSelection.get();
    }

    public LlmProviderStrategy resolveActiveStrategy() {
        return providerFactory.resolve(cachedSelection.get().providerKey());
    }

    /**
     * Returns an alternative configured provider for automatic runtime failover
     * when the primary cloud provider encounters a transient outage or error.
     */
    public java.util.Optional<LlmProviderStrategy> resolveFailoverStrategy(String failedProviderKey) {
        return providerFactory.getAllStrategies().stream()
                .filter(s -> s.isConfigured() && !s.providerKey().equalsIgnoreCase(failedProviderKey))
                .findFirst();
    }

    public PlatformLlmSettingsResponseDto getSettingsView() {
        ActiveLlmSelection current = cachedSelection.get();
        List<ProviderStatusDto> providers = providerFactory.getAllStrategies().stream()
                .sorted(Comparator.comparing(LlmProviderStrategy::providerKey))
                .map(s -> ProviderStatusDto.builder()
                        .providerKey(s.providerKey())
                        .displayName(s.displayName())
                        .defaultModel(s.defaultModel())
                        .configured(s.isConfigured())
                        .active(s.providerKey().equalsIgnoreCase(current.providerKey()))
                        .build())
                .toList();

        return PlatformLlmSettingsResponseDto.builder()
                .activeProvider(current.providerKey())
                .activeModel(current.modelName())
                .updatedBy(current.updatedBy())
                .updatedAtUtc(current.updatedAt() != null ? current.updatedAt().toString() : Instant.now().toString())
                .availableProviders(providers)
                .build();
    }

    @Transactional
    public PlatformLlmSettingsResponseDto updateActiveLlm(UpdatePlatformLlmRequestDto req, String actorEmail) {
        String requestedKey = req.getActiveProvider().trim().toUpperCase();
        LlmProviderStrategy target = providerFactory.findExact(requestedKey)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Unsupported LLM provider: " + requestedKey));

        if (!target.isConfigured()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provider '" + target.displayName() + "' is not configured. Set its API key in environment variables before activating.");
        }

        String effectiveModel = (req.getActiveModel() != null && !req.getActiveModel().isBlank())
                ? req.getActiveModel().trim()
                : target.defaultModel();
        Instant now = Instant.now();
        String updatedBy = (actorEmail != null && !actorEmail.isBlank()) ? actorEmail : "PLATFORM_ADMIN";

        PlatformLlmSettingsEntity saved = repository.save(PlatformLlmSettingsEntity.builder()
                .id(PlatformLlmSettingsEntity.GLOBAL_ID)
                .activeProvider(target.providerKey())
                .activeModel(effectiveModel)
                .updatedBy(updatedBy)
                .updatedAt(now)
                .build());

        cachedSelection.set(new ActiveLlmSelection(
                saved.getActiveProvider(), saved.getActiveModel(), saved.getUpdatedBy(), saved.getUpdatedAt()));
        log.info("Switched global active LLM to provider={}, model={} by {}",
                saved.getActiveProvider(), saved.getActiveModel(), updatedBy);

        return getSettingsView();
    }
}
