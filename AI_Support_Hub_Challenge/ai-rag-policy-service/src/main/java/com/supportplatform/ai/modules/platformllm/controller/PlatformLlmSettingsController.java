package com.supportplatform.ai.modules.platformllm.controller;

import com.supportplatform.ai.global.security.TenantJwtPrincipal;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService;
import com.supportplatform.ai.modules.platformllm.service.PlatformLlmSettingsService.UpdatePlatformLlmRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Platform Control Plane endpoints for viewing and hot-switching the single global active LLM provider.
 */
@RestController
@RequestMapping("/api/v1/platform/ai/llm-settings")
@RequiredArgsConstructor
public class PlatformLlmSettingsController {

    private final PlatformLlmSettingsService llmSettingsService;

    @GetMapping
    @PreAuthorize("hasRole('PLATFORM_SUPER_ADMIN') or hasAuthority('FUNC_SYSTEM_HEALTH_VIEW')")
    public ResponseEntity<Map<String, Object>> getLlmSettings() {
        return ResponseEntity.ok(AiStudioDtos.ok(
                "Platform active LLM settings loaded.", 200, llmSettingsService.getSettingsView()));
    }

    @PutMapping
    @PreAuthorize("hasRole('PLATFORM_SUPER_ADMIN')")
    public ResponseEntity<Map<String, Object>> updateLlmSettings(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @Valid @RequestBody UpdatePlatformLlmRequestDto req) {
        String actor = principal != null ? principal.getEmail() : "PLATFORM_SUPER_ADMIN";
        return ResponseEntity.ok(AiStudioDtos.ok(
                "Platform active LLM updated.", 200, llmSettingsService.updateActiveLlm(req, actor)));
    }
}
