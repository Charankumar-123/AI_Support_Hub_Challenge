package com.supportplatform.ai.modules.orchestrator.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.global.multitenancy.TenantContextHolder;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnResponseDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.SummarizeConversationRequestDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.SummarizeConversationResponseDto;
import com.supportplatform.ai.modules.orchestrator.service.AiOrchestrationService;
import com.supportplatform.ai.modules.studio.AiStudioDtos;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Internal AI orchestration & summarization endpoints called by core-platform-service
 * and voice-streaming-service. Enforces shared-secret zero-trust auth and explicit TenantContextHolder scoping.
 */
@RestController
@RequestMapping("/api/v1/ai/internal")
@RequiredArgsConstructor
public class AiOrchestrationController {

    private final AiOrchestrationService orchestrationService;
    private final ObjectMapper objectMapper;

    @Value("${platform.security.gateway-shared-secret}")
    private String internalSharedSecret;

    @PostMapping(value = "/orchestrate-stream", produces = MediaType.APPLICATION_NDJSON_VALUE)
    public ResponseEntity<StreamingResponseBody> orchestrateTurnStream(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @RequestHeader(value = "X-Tenant-Schema") String tenantSchema,
            @Valid @RequestBody OrchestrateTurnRequestDto request) {
        verifySecret(providedSecret);
        StreamingResponseBody body = outputStream -> {
            AtomicInteger idx = new AtomicInteger(0);
            try {
                TenantContextHolder.setTenantSchema(tenantSchema);
                OrchestrateTurnResponseDto finalResult = orchestrationService.orchestrateTurnStream(
                        tenantSchema, request, sentence -> {
                            try {
                                String line = objectMapper.writeValueAsString(Map.of(
                                        "type", "sentence",
                                        "index", idx.getAndIncrement(),
                                        "text", sentence
                                )) + "\n";
                                outputStream.write(line.getBytes(StandardCharsets.UTF_8));
                                outputStream.flush();
                            } catch (Exception ignored) {
                            }
                        });
                Map<String, Object> doneFrame = new LinkedHashMap<>();
                doneFrame.put("type", "done");
                doneFrame.put("data", finalResult);
                outputStream.write((objectMapper.writeValueAsString(doneFrame) + "\n").getBytes(StandardCharsets.UTF_8));
                outputStream.flush();
            } finally {
                TenantContextHolder.clear();
            }
        };
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_NDJSON)
                .body(body);
    }

    @PostMapping("/orchestrate")
    public ResponseEntity<Map<String, Object>> orchestrateTurn(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @RequestHeader(value = "X-Tenant-Schema") String tenantSchema,
            @Valid @RequestBody OrchestrateTurnRequestDto request) {
        verifySecret(providedSecret);
        try {
            TenantContextHolder.setTenantSchema(tenantSchema);
            OrchestrateTurnResponseDto result = orchestrationService.orchestrateTurn(request);
            return ResponseEntity.ok(AiStudioDtos.ok("AI turn orchestrated.", 200, result));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/summarize")
    public ResponseEntity<Map<String, Object>> summarizeConversation(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @RequestHeader(value = "X-Tenant-Schema") String tenantSchema,
            @Valid @RequestBody SummarizeConversationRequestDto request) {
        verifySecret(providedSecret);
        try {
            TenantContextHolder.setTenantSchema(tenantSchema);
            SummarizeConversationResponseDto result = orchestrationService.summarizeConversation(request);
            return ResponseEntity.ok(AiStudioDtos.ok("Conversation summarized.", 200, result));
        } finally {
            TenantContextHolder.clear();
        }
    }

    private void verifySecret(String providedSecret) {
        if (providedSecret == null || !providedSecret.equals(internalSharedSecret)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unauthorized internal AI call.");
        }
    }
}
